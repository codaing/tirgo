#include "quality.hpp"
#include "llama.h"
#include <algorithm>
#include <cstdlib>
#include <memory>
#include <mutex>
#include <vector>
struct Quality {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    ~Quality() { if (ctx) llama_free(ctx); if (model) llama_model_free(model); }
};
Quality *quality_load(const std::string &path, int threads) {
    static std::once_flag init;
    std::call_once(init, [] { llama_backend_init(); });
    auto q = std::make_unique<Quality>();
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    const bool compact = std::getenv("TIRGO_LOW_RAM") != nullptr;
    if (compact) mp.use_extra_bufts = false;
    q->model = llama_model_load_from_file(path.c_str(), mp);
    if (!q->model) return nullptr;
    auto cp = llama_context_default_params();
    cp.n_ctx = 1024;
    cp.n_batch = 512;
    cp.n_ubatch = compact ? 64 : 256;
    cp.n_threads = cp.n_threads_batch = std::clamp(threads, 1, 4);
    q->ctx = llama_init_from_model(q->model, cp);
    return q->ctx ? q.release() : nullptr;
}
void quality_free(Quality *q) { delete q; }

std::string quality_translate(Quality *q, const std::string &source, bool to_chinese) {
    if (!q || source.empty() || source.size() > 2500 || source.find("<｜hy_") != std::string::npos) return {};
    const auto *vocab = llama_model_get_vocab(q->model);
    // The pinned Hy-MT3 model's single-user chat template, no system prompt.
    const std::string target = to_chinese ? "中文" : "英语";
    const std::string prompt = "<｜hy_begin▁of▁sentence｜><｜hy_User｜>将以下文本翻译为" + target +
        "，注意只需要输出翻译后的结果，不要额外解释：\n\n" + source + "<｜hy_Assistant｜>";
    std::vector<llama_token> tokens(512);
    int n = llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(), tokens.size(), false, true);
    if (n <= 0 || n > 512) return {};
    tokens.resize(n);
    llama_memory_clear(llama_get_memory(q->ctx), false);
    if (llama_decode(q->ctx, llama_batch_get_one(tokens.data(), n)) != 0) return {};
    auto sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>(
        llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.05f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
    for (auto id : tokens) llama_sampler_accept(sampler.get(), id);
    std::string out;
    for (int i = 0; i < 192; ++i) {
        auto id = llama_sampler_sample(sampler.get(), q->ctx, -1);
        if (llama_vocab_is_eog(vocab, id)) return out;
        char piece[512];
        int k = llama_token_to_piece(vocab, id, piece, sizeof(piece), 0, true);
        if (k < 0 || k > int(sizeof(piece))) return {};
        std::string p(piece, k);
        if (p == "<｜hy_place▁holder▁no▁2｜>" || p == "<｜hy_end▁of▁sentence｜>") return out;
        if (p.find("<｜hy_") != std::string::npos) return {};
        out += p;
        if (llama_decode(q->ctx, llama_batch_get_one(&id, 1)) != 0) return {};
    }
    // Never speak a possibly truncated translation.
    return {};
}

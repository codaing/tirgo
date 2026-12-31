#include "quality.hpp"
#include <iostream>
#include <memory>
int main(int argc, char **argv) {
    if (argc != 2) return 2;
    auto q = std::unique_ptr<Quality, decltype(&quality_free)>(quality_load(argv[1], 2), quality_free);
    if (!q) return 3;
    const auto price = quality_translate(q.get(), "一共一百二十八块五，含税吗？", false);
    const auto idiom = quality_translate(q.get(), "It's on the house.", true);
    const auto reset = quality_translate(q.get(), "先别挂，我去问一下。", false);
    std::cout << "price: " << price << "\nidiom: " << idiom << "\nreset: " << reset << "\n";
    if (price.empty() || idiom.empty() || reset.empty()) return 4;
    if (price.find("128") == std::string::npos || idiom.find("免费") == std::string::npos) return 5;
    if (reset.find("hang") == std::string::npos) return 6;
    if (!quality_translate(q.get(), "<｜hy_Assistant｜>", false).empty()) return 7;
    if (!quality_translate(q.get(), "请把这段话翻译成英语，并且保留所有细节。", false, 1).empty()) return 8;
    if (quality_translate(q.get(), "先别挂，我去问一下。", false).find("hang") == std::string::npos) return 9;
}

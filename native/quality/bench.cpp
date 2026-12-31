#include "quality.hpp"
#include <algorithm>
#include <chrono>
#include <fstream>
#include <iostream>
#include <memory>
#include <sstream>
#include <string>
#include <sys/resource.h>
#include <vector>
using Clock = std::chrono::steady_clock;
static double ms(Clock::time_point start) { return std::chrono::duration<double, std::milli>(Clock::now()-start).count(); }
static long peak_kib() { struct rusage usage{}; getrusage(RUSAGE_SELF, &usage); return usage.ru_maxrss; }
static std::string clean(std::string s) { for (auto &c : s) if (c=='\t' || c=='\r' || c=='\n') c=' '; return s; }
int main(int argc, char **argv) {
    if (argc!=5) return 2;
    const int threads=std::stoi(argv[2]);
    const bool zh=std::string(argv[3])=="en-zh";
    const auto start=Clock::now();
    auto q=std::unique_ptr<Quality, decltype(&quality_free)>(quality_load(argv[1], threads), quality_free);
    if (!q) return 3;
    std::cerr << "load_ms=" << ms(start) << " peak_rss_kib=" << peak_kib() << "\n";
    std::ifstream file(argv[4]);
    if (!file) return 4;
    std::string line;
    std::getline(file, line);
    std::cout << "id\tmode\tms\tfirst_partial\tspoken\thypothesis\treference\tpeak_rss_kib\n";
    bool warm=false;
    int count=0, empty=0;
    while (std::getline(file,line)) {
        if (line.empty()) continue;
        std::istringstream row(line);
        std::string id,source,reference;
        std::getline(row,id,'\t'); std::getline(row,source,'\t'); std::getline(row,reference,'\t');
        if (!warm) { quality_translate(q.get(), source, zh); warm=true; }
        const auto begin=Clock::now();
        auto translation=quality_translate(q.get(),source,zh);
        const double elapsed=ms(begin);
        std::cout << id << "\tarm-hy3-" << threads << "threads\t" << elapsed << "\t-\t\t" << clean(translation) << "\t" << clean(reference) << "\t" << peak_kib() << "\n";
        ++count;
        if (translation.empty()) ++empty;
    }
    std::cerr << "cases=" << count << " empty=" << empty << " peak_rss_kib=" << peak_kib() << "\n";
    return count && !empty ? 0 : 5;
}

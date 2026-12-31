#pragma once
#include <string>
struct Quality;
Quality *quality_load(const std::string &path, int threads);
std::string quality_translate(Quality *q, const std::string &source, bool to_chinese);
void quality_free(Quality *q);

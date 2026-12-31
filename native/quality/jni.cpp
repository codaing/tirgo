#include "quality.hpp"
#include <jni.h>
#include <cstdint>
#include <string>
static std::string input(JNIEnv *env, jbyteArray b) {
    if (!b) return {};
    auto n = env->GetArrayLength(b);
    std::string s(n, '\0');
    env->GetByteArrayRegion(b, 0, n, reinterpret_cast<jbyte *>(s.data()));
    return s;
}
extern "C" JNIEXPORT jlong JNICALL Java_app_tirgo_engine_QualityNative_load(JNIEnv *env, jobject, jbyteArray path, jint threads) {
    try { return reinterpret_cast<jlong>(quality_load(input(env, path), threads)); }
    catch (...) { return 0; }
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_app_tirgo_engine_QualityNative_translate(JNIEnv *env, jobject, jlong handle, jbyteArray text, jboolean zh, jint budget_ms) {
    std::string out;
    try { out = quality_translate(reinterpret_cast<Quality *>(handle), input(env, text), zh != 0, budget_ms); } catch (...) {}
    auto result = env->NewByteArray(out.size());
    if (result && !out.empty()) env->SetByteArrayRegion(result, 0, out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}
extern "C" JNIEXPORT void JNICALL Java_app_tirgo_engine_QualityNative_free(JNIEnv *, jobject, jlong handle) {
    quality_free(reinterpret_cast<Quality *>(handle));
}

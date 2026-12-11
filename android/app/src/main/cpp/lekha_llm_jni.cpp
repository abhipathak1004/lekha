// The bridge between Kotlin (app.lekha.LlamaEngine) and the engine.
#include <jni.h>

#include <memory>
#include <string>

#include "engine.h"

namespace {

std::string last_error;

std::string to_string(JNIEnv *env, jbyteArray bytes) {
    const jsize length = env->GetArrayLength(bytes);
    std::string text(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte *>(text.data()));
    return text;
}

lekha::Engine *engine(jlong handle) { return reinterpret_cast<lekha::Engine *>(handle); }

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_lekha_LlamaEngine_nativeLoad(JNIEnv *env, jclass, jstring path, jint threads,
                                                              jint context) {
    const char *chars = env->GetStringUTFChars(path, nullptr);
    auto created = std::make_unique<lekha::Engine>();
    last_error = created->load(chars, threads, context);
    env->ReleaseStringUTFChars(path, chars);
    return last_error.empty() ? reinterpret_cast<jlong>(created.release()) : 0;
}

JNIEXPORT jbyteArray JNICALL Java_app_lekha_LlamaEngine_nativeGenerate(JNIEnv *env, jclass, jlong handle,
                                                                        jbyteArray prompt, jint max_new) {
    std::string out;
    last_error = engine(handle)->generate(to_string(env, prompt), max_new, out);
    if (!last_error.empty()) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(out.size()));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

JNIEXPORT jint JNICALL Java_app_lekha_LlamaEngine_nativeTokens(JNIEnv *env, jclass, jlong handle, jbyteArray text) {
    return engine(handle)->tokens_in(to_string(env, text));
}

JNIEXPORT void JNICALL Java_app_lekha_LlamaEngine_nativeCancel(JNIEnv *, jclass, jlong handle) {
    engine(handle)->cancel();
}

JNIEXPORT void JNICALL Java_app_lekha_LlamaEngine_nativeFree(JNIEnv *, jclass, jlong handle) { delete engine(handle); }

JNIEXPORT jstring JNICALL Java_app_lekha_LlamaEngine_nativeError(JNIEnv *env, jclass) {
    return env->NewStringUTF(last_error.c_str());
}

}  // extern "C"

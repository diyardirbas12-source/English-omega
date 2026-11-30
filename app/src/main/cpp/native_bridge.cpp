#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <limits>
#include <vector>

#include "llama.h"
#include "whisper.h"

#define LOG_TAG "EnglishOmegaNative"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
struct LlamaHandle {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    uint32_t contextSize = 0;
    uint32_t batchSize = 0;
    std::mutex mutex;
    ~LlamaHandle() {
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};
struct WhisperHandle {
    whisper_context * context = nullptr;
    std::mutex mutex;
    ~WhisperHandle() { if (context) whisper_free(context); }
};
std::string toUtf8(JNIEnv * env, jstring value) {
    if (!value) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
jstring toJava(JNIEnv * env, const std::string & value) {
    return env->NewStringUTF(value.c_str());
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_engineInfo(JNIEnv * env, jobject) {
    const char * llamaInfo = llama_print_system_info();
    const char * whisperInfo = whisper_print_system_info();
    std::string info = "llama.cpp: ";
    info += llamaInfo ? llamaInfo : "unavailable";
    info += "\\nwhisper.cpp: ";
    info += whisperInfo ? whisperInfo : "unavailable";
    return toJava(env, info);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaLoadModel(
    JNIEnv * env, jobject, jstring path, jint contextSize) {
    const std::string modelPath = toUtf8(env, path);
    if (modelPath.empty()) return 0;
    llama_backend_init();
    auto handle = std::make_unique<LlamaHandle>();
    auto modelParams = llama_model_default_params();
    handle->model = llama_model_load_from_file(modelPath.c_str(), modelParams);
    if (!handle->model) { LOGE("Failed to load GGUF model"); return 0; }
    auto contextParams = llama_context_default_params();
    contextParams.n_ctx = static_cast<uint32_t>(std::clamp(contextSize, 256, 8192));
    contextParams.n_batch = std::min<uint32_t>(contextParams.n_batch, 2048);
    contextParams.n_ubatch = std::min(contextParams.n_ubatch, contextParams.n_batch);
    contextParams.n_threads = std::max(2, static_cast<int>(std::thread::hardware_concurrency()) - 1);
    handle->context = llama_init_from_model(handle->model, contextParams);
    if (!handle->context) { LOGE("Failed to create llama context"); return 0; }
    handle->vocab = llama_model_get_vocab(handle->model);
    handle->contextSize = contextParams.n_ctx;
    handle->batchSize = contextParams.n_batch;
    return reinterpret_cast<jlong>(handle.release());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaGenerate(
    JNIEnv * env, jobject, jlong rawHandle, jstring prompt, jint maxTokens) {
    auto * handle = reinterpret_cast<LlamaHandle *>(rawHandle);
    if (!handle || !handle->context || !handle->vocab) return toJava(env, "ERROR: llama model is not loaded.");
    const std::string input = toUtf8(env, prompt);
    if (input.empty()) return toJava(env, "");
    std::lock_guard<std::mutex> lock(handle->mutex);
    llama_memory_clear(llama_get_memory(handle->context), true);
    std::vector<llama_token> tokens(std::max<size_t>(input.size() + 16, 64));
    int32_t tokenCount = llama_tokenize(handle->vocab, input.c_str(),
        static_cast<int32_t>(input.size()), tokens.data(),
        static_cast<int32_t>(tokens.size()), true, false);
    if (tokenCount < 0) {
        tokens.resize(static_cast<size_t>(-tokenCount));
        tokenCount = llama_tokenize(handle->vocab, input.c_str(),
            static_cast<int32_t>(input.size()), tokens.data(),
            static_cast<int32_t>(tokens.size()), true, false);
    }
    if (tokenCount <= 0 || tokenCount > static_cast<int32_t>(tokens.size()))
        return toJava(env, "ERROR: prompt tokenization failed.");
    tokens.resize(tokenCount);
    if (static_cast<uint32_t>(tokenCount) >= handle->contextSize ||
        static_cast<uint32_t>(tokenCount) > handle->batchSize) {
        return toJava(env, "ERROR: prompt exceeds the configured context or batch size.");
    }
    llama_batch batch = llama_batch_init(static_cast<int32_t>(handle->batchSize), 0, 1);
    if (!batch.token) { llama_batch_free(batch); return toJava(env, "ERROR: could not allocate token batch."); }
    for (int i = 0; i < tokenCount; ++i) {
        batch.token[i] = tokens[i];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i == tokenCount - 1);
    }
    batch.n_tokens = tokenCount;
    if (llama_decode(handle->context, batch) != 0) {
        llama_batch_free(batch);
        return toJava(env, "ERROR: llama prompt evaluation failed.");
    }
    auto samplerParams = llama_sampler_chain_default_params();
    llama_sampler * sampler = llama_sampler_chain_init(samplerParams);
    if (!sampler) { llama_batch_free(batch); return toJava(env, "ERROR: could not initialize sampler."); }
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    std::string output;
    std::string generationError;
    const int limit = std::clamp(static_cast<int>(maxTokens), 1, 1024);
    for (int i = 0; i < limit && static_cast<uint32_t>(tokenCount + i) < handle->contextSize; ++i) {
        const llama_token token = llama_sampler_sample(sampler, handle->context, -1);
        if (token < 0) {
            generationError = "ERROR: llama sampler returned an invalid token.";
            break;
        }
        if (llama_vocab_is_eog(handle->vocab, token)) break;

        char piece[256];
        int n = llama_token_to_piece(handle->vocab, token, piece, sizeof(piece), 0, true);
        if (n < 0) {
            std::vector<char> largerPiece(static_cast<size_t>(-n));
            n = llama_token_to_piece(handle->vocab, token, largerPiece.data(),
                static_cast<int32_t>(largerPiece.size()), 0, true);
            if (n > 0) output.append(largerPiece.data(), static_cast<size_t>(n));
        } else if (n > 0) {
            output.append(piece, static_cast<size_t>(n));
        }

        batch.token[0] = token;
        batch.pos[0] = tokenCount + i;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = true;
        batch.n_tokens = 1;
        if (llama_decode(handle->context, batch) != 0) {
            generationError = "ERROR: llama decode failed while generating the response.";
            break;
        }
    }
    llama_sampler_free(sampler);
    llama_batch_free(batch);
    return toJava(env, generationError.empty() ? output : generationError);
}

extern "C" JNIEXPORT void JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaRelease(JNIEnv *, jobject, jlong rawHandle) {
    delete reinterpret_cast<LlamaHandle *>(rawHandle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperLoadModel(
    JNIEnv * env, jobject, jstring path) {
    const std::string modelPath = toUtf8(env, path);
    if (modelPath.empty()) return 0;
    auto handle = std::make_unique<WhisperHandle>();
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    handle->context = whisper_init_from_file_with_params(modelPath.c_str(), params);
    if (!handle->context) { LOGE("Failed to load Whisper model"); return 0; }
    return reinterpret_cast<jlong>(handle.release());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperTranscribe(
    JNIEnv * env, jobject, jlong rawHandle, jshortArray pcm, jint sampleRate) {
    auto * handle = reinterpret_cast<WhisperHandle *>(rawHandle);
    if (!handle || !handle->context || !pcm) return toJava(env, "ERROR: Whisper model is not loaded.");
    if (sampleRate != 16000) return toJava(env, "ERROR: audio must be mono 16 kHz PCM.");
    const jsize count = env->GetArrayLength(pcm);
    if (count <= 0 || count > 16000 * 60 * 10) return toJava(env, "ERROR: audio length is invalid (maximum 10 minutes).");
    std::vector<jshort> samples(static_cast<size_t>(count));
    env->GetShortArrayRegion(pcm, 0, count, samples.data());
    if (env->ExceptionCheck()) return toJava(env, "ERROR: could not read audio samples.");
    std::vector<float> audio(samples.size());
    std::transform(samples.begin(), samples.end(), audio.begin(),
        [](jshort sample) { return static_cast<float>(sample) / 32768.0f; });
    std::lock_guard<std::mutex> lock(handle->mutex);
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = std::max(1, static_cast<int>(std::thread::hardware_concurrency()) - 1);
    params.language = "en";
    params.detect_language = false;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.translate = false;
    if (whisper_full(handle->context, params, audio.data(), static_cast<int>(audio.size())) != 0)
        return toJava(env, "ERROR: Whisper transcription failed.");
    std::string result;
    const int segments = whisper_full_n_segments(handle->context);
    for (int i = 0; i < segments; ++i) {
        const char * text = whisper_full_get_segment_text(handle->context, i);
        if (text) result += text;
    }
    return toJava(env, result);
}

extern "C" JNIEXPORT void JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperRelease(JNIEnv *, jobject, jlong rawHandle) {
    delete reinterpret_cast<WhisperHandle *>(rawHandle);
}

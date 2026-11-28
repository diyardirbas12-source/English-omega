#include <jni.h>
#include <string>
#include <android/log.h>

#define LOG_TAG "EnglishOmegaNative"

extern "C" JNIEXPORT jlong JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaLoadModel(
    JNIEnv*, jobject, jstring, jint) {
    __android_log_print(ANDROID_LOG_ERROR, LOG_TAG,
        "llama.cpp backend is not linked in this build");
    return 0;
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaGenerate(
    JNIEnv* env, jobject, jlong, jstring, jint) {
    return env->NewStringUTF("");
}
extern "C" JNIEXPORT void JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_llamaRelease(JNIEnv*, jobject, jlong) {}

extern "C" JNIEXPORT jlong JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperLoadModel(
    JNIEnv*, jobject, jstring) {
    __android_log_print(ANDROID_LOG_ERROR, LOG_TAG,
        "whisper.cpp backend is not linked in this build");
    return 0;
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperTranscribe(
    JNIEnv* env, jobject, jlong, jshortArray, jint) {
    return env->NewStringUTF("");
}
extern "C" JNIEXPORT void JNICALL
Java_com_englishomega_app_nativeai_NativeEngines_whisperRelease(JNIEnv*, jobject, jlong) {}

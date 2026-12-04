#include <jni.h>
#include <cstdint>
#include "OboeAudioEngine.h"

using surroundlink::OboeAudioEngine;

extern "C" {

JNIEXPORT jlong JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeCreate(JNIEnv*, jclass) {
    return reinterpret_cast<jlong>(new OboeAudioEngine());
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    delete engine;
}

JNIEXPORT jboolean JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeStart(
        JNIEnv*, jclass, jlong handle, jint sourceRate, jint preferredDeviceId,
        jboolean exclusiveRequested, jint burstCountTarget) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (!engine) return JNI_FALSE;
    return engine->start(sourceRate, preferredDeviceId, exclusiveRequested == JNI_TRUE, burstCountTarget)
            ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeStop(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (engine) engine->stop();
}

JNIEXPORT jint JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeWritePcm16Bytes(
        JNIEnv* env, jclass, jlong handle, jbyteArray data, jint byteLength) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (!engine || !data || byteLength <= 1) return 0;
    const jint sampleCount = byteLength / 2;
    jbyte* raw = env->GetByteArrayElements(data, nullptr);
    if (!raw) return 0;
    const int32_t written = engine->writePcm16(reinterpret_cast<const int16_t*>(raw), sampleCount);
    env->ReleaseByteArrayElements(data, raw, JNI_ABORT);
    return written;
}

JNIEXPORT jint JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeWritePcm16Shorts(
        JNIEnv* env, jclass, jlong handle, jshortArray data, jint sampleCount) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (!engine || !data || sampleCount <= 0) return 0;
    jshort* raw = env->GetShortArrayElements(data, nullptr);
    if (!raw) return 0;
    const int32_t written = engine->writePcm16(reinterpret_cast<const int16_t*>(raw), sampleCount);
    env->ReleaseShortArrayElements(data, raw, JNI_ABORT);
    return written;
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeSetTargets(
        JNIEnv*, jclass, jlong handle, jint targetMs, jint maxMs) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (engine) engine->setTargets(targetMs, maxMs);
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeSetRateAndGain(
        JNIEnv*, jclass, jlong handle, jdouble ratio, jfloat gain) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (engine) engine->setPlaybackRateAndGain(ratio, gain);
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeRequestReanchor(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (engine) engine->requestReanchor();
}

JNIEXPORT jdouble JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetHardwareLatencyMs(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return engine ? engine->getHardwareLatencyMs() : 0.0;
}

JNIEXPORT jdouble JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetOccupancyMs(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return engine ? engine->getRingOccupancyMs() : 0.0;
}

JNIEXPORT jint JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetBufferSizeMs(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (!engine) return 0;
    return static_cast<jint>(engine->getBufferSizeInFrames() * 1000 / std::max(8000, engine->getDeviceRate()));
}

JNIEXPORT jint JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetUnderruns(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return engine ? engine->getUnderruns() : 0;
}

JNIEXPORT jlong JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetOverflows(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return engine ? static_cast<jlong>(engine->getOverflows()) : 0L;
}

JNIEXPORT jlong JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetConcealed(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return engine ? static_cast<jlong>(engine->getConcealedCallbacks()) : 0L;
}

JNIEXPORT jboolean JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeIsPrebuffering(JNIEnv*, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    return (engine && engine->isPrebuffering()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_online_shardul_surroundlink_audio_OboeAudioBackend_nativeGetSummary(JNIEnv* env, jclass, jlong handle) {
    auto* engine = reinterpret_cast<OboeAudioEngine*>(handle);
    if (!engine) return env->NewStringUTF("Oboe unavailable");
    return env->NewStringUTF(engine->getSummary().c_str());
}

} // extern "C"

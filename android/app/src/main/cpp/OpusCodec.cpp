#include <jni.h>
#include <opus.h>
#include <algorithm>
#include <cstdint>
#include <cstring>

struct OpusDecoderHandle {
    OpusDecoder* dec{nullptr};
    int32_t sampleRate{48000};
    int32_t channels{1};
};

extern "C" {

JNIEXPORT jlong JNICALL
Java_online_shardul_surroundlink_audio_OpusCodec_nativeCreateDecoder(JNIEnv*, jclass, jint sampleRate, jint channels) {
    int err = OPUS_OK;
    OpusDecoder* dec = opus_decoder_create(sampleRate, channels, &err);
    if (!dec || err != OPUS_OK) {
        if (dec) opus_decoder_destroy(dec);
        return 0L;
    }
    auto* h = new OpusDecoderHandle();
    h->dec = dec;
    h->sampleRate = sampleRate;
    h->channels = channels;
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT void JNICALL
Java_online_shardul_surroundlink_audio_OpusCodec_nativeDestroyDecoder(JNIEnv*, jclass, jlong ptr) {
    auto* h = reinterpret_cast<OpusDecoderHandle*>(ptr);
    if (!h) return;
    if (h->dec) opus_decoder_destroy(h->dec);
    delete h;
}

JNIEXPORT jint JNICALL
Java_online_shardul_surroundlink_audio_OpusCodec_nativeDecode(
        JNIEnv* env, jclass, jlong ptr, jbyteArray packet, jint packetLen,
        jshortArray pcmOut, jint frameSizeSamples, jboolean decodeFec) {
    auto* h = reinterpret_cast<OpusDecoderHandle*>(ptr);
    if (!h || !h->dec || !pcmOut || frameSizeSamples <= 0) return -1;

    const unsigned char* inPtr = nullptr;
    jbyte* rawIn = nullptr;
    if (packet && packetLen > 0) {
        rawIn = env->GetByteArrayElements(packet, nullptr);
        inPtr = reinterpret_cast<const unsigned char*>(rawIn);
    }

    jshort* outPtr = env->GetShortArrayElements(pcmOut, nullptr);
    if (!outPtr) {
        if (rawIn) env->ReleaseByteArrayElements(packet, rawIn, JNI_ABORT);
        return -1;
    }

    const int decoded = opus_decode(
            h->dec,
            inPtr,
            inPtr ? packetLen : 0,
            reinterpret_cast<opus_int16*>(outPtr),
            frameSizeSamples,
            decodeFec == JNI_TRUE ? 1 : 0);

    env->ReleaseShortArrayElements(pcmOut, outPtr, decoded > 0 ? 0 : JNI_ABORT);
    if (rawIn) env->ReleaseByteArrayElements(packet, rawIn, JNI_ABORT);
    return decoded;
}

JNIEXPORT jstring JNICALL
Java_online_shardul_surroundlink_audio_OpusCodec_nativeGetVersion(JNIEnv* env, jclass) {
    return env->NewStringUTF(opus_get_version_string());
}

} // extern "C"

#include "OboeAudioEngine.h"

#include <android/log.h>
#include <algorithm>
#include <cstdio>

#define LOG_TAG "SurroundLinkOboe"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace surroundlink {

OboeAudioEngine::OboeAudioEngine() : ring_(96000) {}

OboeAudioEngine::~OboeAudioEngine() {
    stop();
}

bool OboeAudioEngine::openStreamLocked() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setAudioApi(oboe::AudioApi::AAudio)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(exclusiveRequested_ ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::I16)
           ->setChannelCount(oboe::ChannelCount::Mono)
           ->setSampleRate(sourceRate_)
           ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
           ->setUsage(oboe::Usage::Media)
           ->setContentType(oboe::ContentType::Movie)
           ->setDataCallback(this)
           ->setErrorCallback(this);

    if (preferredDeviceId_ > 0) {
        builder.setDeviceId(preferredDeviceId_);
    }

    oboe::Result res = builder.openStream(stream_);
    if (res != oboe::Result::OK && exclusiveRequested_) {
        LOGW("Exclusive stream open failed (%s), falling back to Shared", oboe::convertToText(res));
        builder.setSharingMode(oboe::SharingMode::Shared);
        res = builder.openStream(stream_);
    }
    if (res != oboe::Result::OK && preferredDeviceId_ > 0) {
        LOGW("Preferred device %d open failed (%s), trying default device", preferredDeviceId_, oboe::convertToText(res));
        builder.setDeviceId(oboe::kUnspecified);
        res = builder.openStream(stream_);
    }
    if (res != oboe::Result::OK || !stream_) {
        LOGW("Oboe openStream failed: %s", oboe::convertToText(res));
        stream_.reset();
        return false;
    }

    deviceRate_ = std::max(8000, stream_->getSampleRate());
    channels_ = std::max(1, stream_->getChannelCount());
    framesPerBurst_ = std::max(64, stream_->getFramesPerBurst());

    const int32_t cap = stream_->getBufferCapacityInFrames();
    const int32_t desiredFrames = std::max(framesPerBurst_, framesPerBurst_ * std::max(1, burstCountTarget_));
    const int32_t clampedFrames = cap > 0 ? std::min(cap, desiredFrames) : desiredFrames;
    stream_->setBufferSizeInFrames(clampedFrames);
    bufferSizeFrames_ = stream_->getBufferSizeInFrames();

    grantedApi_ = stream_->getAudioApi() == oboe::AudioApi::AAudio ? "AAudio" : "OpenSLES";
    switch (stream_->getPerformanceMode()) {
        case oboe::PerformanceMode::LowLatency: grantedPerf_ = "LowLatency"; break;
        case oboe::PerformanceMode::PowerSaving: grantedPerf_ = "PowerSaving"; break;
        default: grantedPerf_ = "None"; break;
    }
    grantedSharing_ = stream_->getSharingMode() == oboe::SharingMode::Exclusive ? "Exclusive" : "Shared";
    mmapUsed_ = (stream_->getAudioApi() == oboe::AudioApi::AAudio &&
                 stream_->getSharingMode() == oboe::SharingMode::Exclusive);

    const double baseRatio = static_cast<double>(sourceRate_) / static_cast<double>(deviceRate_);
    ring_.setPlaybackRateAndGain(baseRatio * controllerRatio_.load(std::memory_order_relaxed),
                                gain_.load(std::memory_order_relaxed));

    const auto latRes = stream_->calculateLatencyMillis();
    if (latRes) {
        cachedLatencyMs_.store(latRes.value(), std::memory_order_relaxed);
    } else {
        cachedLatencyMs_.store(bufferSizeFrames_ * 1000.0 / deviceRate_, std::memory_order_relaxed);
    }

    LOGI("Opened Oboe stream: %s | %s | %s | rate=%d burst=%d buf=%d lat=%.2fms",
         grantedApi_.c_str(), grantedPerf_.c_str(), grantedSharing_.c_str(),
         deviceRate_, framesPerBurst_, bufferSizeFrames_, cachedLatencyMs_.load());

    res = stream_->requestStart();
    if (res != oboe::Result::OK) {
        LOGW("Oboe requestStart failed: %s", oboe::convertToText(res));
        stream_->close();
        stream_.reset();
        return false;
    }
    return true;
}

bool OboeAudioEngine::start(int32_t sourceRate, int32_t preferredDeviceId, bool exclusiveRequested, int32_t burstCountTarget) {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    sourceRate_ = std::max(8000, sourceRate);
    preferredDeviceId_ = preferredDeviceId;
    exclusiveRequested_ = exclusiveRequested;
    burstCountTarget_ = std::max(1, burstCountTarget);
    ring_.reset(sourceRate_ * 20 / 1000, sourceRate_ * 400 / 1000, sourceRate_ / 200);
    if (stream_) {
        stream_->stop();
        stream_->close();
        stream_.reset();
    }
    started_.store(true, std::memory_order_release);
    if (!openStreamLocked()) {
        started_.store(false, std::memory_order_release);
        return false;
    }
    return true;
}

void OboeAudioEngine::stop() {
    started_.store(false, std::memory_order_release);
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    if (stream_) {
        stream_->stop();
        stream_->close();
        stream_.reset();
    }
}

int32_t OboeAudioEngine::writePcm16(const int16_t* samples, int32_t count) {
    return ring_.write(samples, count);
}

void OboeAudioEngine::setTargets(int32_t targetMs, int32_t maxMs) {
    const int32_t tSamples = static_cast<int32_t>(static_cast<int64_t>(sourceRate_) * std::max(4, targetMs) / 1000);
    const int32_t mSamples = static_cast<int32_t>(static_cast<int64_t>(sourceRate_) * std::max(50, maxMs) / 1000);
    ring_.setTargets(tSamples, mSamples);
}

void OboeAudioEngine::setPlaybackRateAndGain(double controllerRatio, float gain) {
    controllerRatio_.store(controllerRatio, std::memory_order_relaxed);
    gain_.store(gain, std::memory_order_relaxed);
    const double baseRatio = static_cast<double>(sourceRate_) / static_cast<double>(std::max(8000, deviceRate_));
    ring_.setPlaybackRateAndGain(baseRatio * controllerRatio, gain);
}

void OboeAudioEngine::requestReanchor() {
    ring_.requestReanchor();
}

double OboeAudioEngine::getHardwareLatencyMs() const {
    return cachedLatencyMs_.load(std::memory_order_relaxed);
}

double OboeAudioEngine::getRingOccupancyMs() const {
    return ring_.availableSamples() * 1000.0 / static_cast<double>(std::max(8000, sourceRate_));
}

int32_t OboeAudioEngine::getUnderruns() const {
    uint32_t oboeXruns = 0;
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    if (stream_) {
        const auto r = stream_->getXRunCount();
        if (r) oboeXruns = static_cast<uint32_t>(std::max(0, r.value()));
    }
    return static_cast<int32_t>(std::max(ring_.underruns(), oboeXruns));
}

std::string OboeAudioEngine::getSummary() const {
    char buf[160];
    const double bufMs = bufferSizeFrames_ * 1000.0 / static_cast<double>(std::max(8000, deviceRate_));
    std::snprintf(buf, sizeof(buf), "Oboe/%s %s/%s · %d Hz · burst %df · buf %.1f ms",
                  grantedApi_.c_str(), grantedPerf_.c_str(), grantedSharing_.c_str(),
                  deviceRate_, framesPerBurst_, bufMs);
    return std::string(buf);
}

oboe::DataCallbackResult OboeAudioEngine::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
    auto* out = static_cast<int16_t*>(audioData);
    ring_.readResampled(out, numFrames, channels_);
    const uint64_t n = callbackCount_.fetch_add(1, std::memory_order_relaxed);
    if ((n & 31) == 0 && stream) {
        const auto lat = stream->calculateLatencyMillis();
        if (lat && lat.value() > 0.0 && lat.value() < 500.0) {
            cachedLatencyMs_.store(lat.value(), std::memory_order_relaxed);
        }
    }
    return oboe::DataCallbackResult::Continue;
}

void OboeAudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result error) {
    LOGW("Oboe stream error after close (%s), restarting stream", oboe::convertToText(error));
    if (!started_.load(std::memory_order_acquire)) return;
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    stream_.reset();
    if (started_.load(std::memory_order_acquire)) {
        openStreamLocked();
    }
}

} // namespace surroundlink

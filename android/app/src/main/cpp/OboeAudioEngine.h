#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <oboe/Oboe.h>
#include "LockFreeRingBuffer.h"

namespace surroundlink {

class OboeAudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeAudioEngine();
    ~OboeAudioEngine() override;

    bool start(int32_t sourceRate, int32_t preferredDeviceId, bool exclusiveRequested, int32_t burstCountTarget);
    void stop();

    int32_t writePcm16(const int16_t* samples, int32_t count);
    void setTargets(int32_t targetMs, int32_t maxMs);
    void setPlaybackRateAndGain(double controllerRatio, float gain);
    void requestReanchor();

    int32_t getDeviceRate() const { return deviceRate_; }
    int32_t getFramesPerBurst() const { return framesPerBurst_; }
    int32_t getBufferSizeInFrames() const { return bufferSizeFrames_; }
    double getHardwareLatencyMs() const;
    double getRingOccupancyMs() const;
    int32_t getUnderruns() const;
    uint64_t getOverflows() const { return ring_.overflowSamples(); }
    uint64_t getConcealedCallbacks() const { return ring_.concealedCallbacks(); }
    bool isPrebuffering() const { return ring_.isPrebuffering(); }
    bool isMMapUsed() const { return mmapUsed_; }
    std::string getSummary() const;

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool openStreamLocked();

    mutable std::mutex lifecycleMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    LockFreeRingBuffer ring_;

    int32_t sourceRate_{48000};
    int32_t preferredDeviceId_{0};
    bool exclusiveRequested_{true};
    int32_t burstCountTarget_{2};

    int32_t deviceRate_{48000};
    int32_t channels_{1};
    int32_t framesPerBurst_{256};
    int32_t bufferSizeFrames_{512};
    bool mmapUsed_{false};
    std::string grantedApi_{"Unknown"};
    std::string grantedPerf_{"None"};
    std::string grantedSharing_{"Shared"};
    std::atomic<double> controllerRatio_{1.0};
    std::atomic<float> gain_{0.75f};
    std::atomic<double> cachedLatencyMs_{20.0};
    std::atomic<bool> started_{false};
    std::atomic<uint64_t> callbackCount_{0};
};

} // namespace surroundlink

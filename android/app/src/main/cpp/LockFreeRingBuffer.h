#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace surroundlink {

/**
 * Wait-free single-producer single-consumer circular int16 ring buffer.
 * Producer exclusively owns writePos_; consumer (AAudio/Oboe callback) exclusively owns readPos_.
 */
class LockFreeRingBuffer {
public:
    explicit LockFreeRingBuffer(int32_t capacitySamples = 96000)
        : capacity_(std::max(16384, capacitySamples)),
          ring_(static_cast<size_t>(capacity_), 0) {}

    void reset(int32_t targetSamples, int32_t maxAllowedSamples, int32_t fadeSamples) {
        writePos_.store(0, std::memory_order_relaxed);
        readPos_.store(0, std::memory_order_relaxed);
        targetSamples_.store(std::max(64, std::min(capacity_ - 256, targetSamples)), std::memory_order_relaxed);
        maxAllowedSamples_.store(std::max(256, std::min(capacity_ - 64, maxAllowedSamples)), std::memory_order_relaxed);
        fadeSamples_ = std::max(32, fadeSamples);
        fracPos_ = 0.0;
        inPrebuffer_ = true;
        fadeInRemaining_ = fadeSamples_;
        lastSample_ = 0;
        overflowSamples_.store(0, std::memory_order_relaxed);
        concealedCallbacks_.store(0, std::memory_order_relaxed);
        underruns_.store(0, std::memory_order_relaxed);
    }

    void setTargets(int32_t targetSamples, int32_t maxAllowedSamples) {
        targetSamples_.store(std::max(64, std::min(capacity_ - 256, targetSamples)), std::memory_order_relaxed);
        maxAllowedSamples_.store(std::max(256, std::min(capacity_ - 64, maxAllowedSamples)), std::memory_order_relaxed);
    }

    void setPlaybackRateAndGain(double ratio, float gain) {
        playbackRatio_.store(std::max(0.5, std::min(2.0, ratio)), std::memory_order_relaxed);
        gain_.store(std::max(0.0f, std::min(1.0f, gain)), std::memory_order_relaxed);
    }

    void requestReanchor() {
        reanchorRequested_.store(true, std::memory_order_release);
    }

    // Called on producer (network/decoder) thread only.
    int32_t write(const int16_t* samples, int32_t count) {
        if (!samples || count <= 0) return 0;
        uint64_t wp = writePos_.load(std::memory_order_relaxed);
        uint64_t rp = readPos_.load(std::memory_order_acquire);
        int64_t freeSpace = static_cast<int64_t>(capacity_) - static_cast<int64_t>(wp - rp) - 16;
        if (freeSpace <= 0) {
            overflowSamples_.fetch_add(static_cast<uint64_t>(count), std::memory_order_relaxed);
            return 0;
        }
        int32_t toWrite = static_cast<int32_t>(std::min<int64_t>(count, freeSpace));
        if (toWrite < count) {
            overflowSamples_.fetch_add(static_cast<uint64_t>(count - toWrite), std::memory_order_relaxed);
        }
        for (int32_t i = 0; i < toWrite; ++i) {
            ring_[static_cast<size_t>((wp + i) % static_cast<uint64_t>(capacity_))] = samples[i];
        }
        writePos_.store(wp + static_cast<uint64_t>(toWrite), std::memory_order_release);
        return toWrite;
    }

    int32_t availableSamples() const {
        uint64_t wp = writePos_.load(std::memory_order_acquire);
        uint64_t rp = readPos_.load(std::memory_order_acquire);
        if (wp <= rp) return 0;
        int64_t diff = static_cast<int64_t>(wp - rp);
        return static_cast<int32_t>(std::min<int64_t>(diff, capacity_));
    }

    uint64_t overflowSamples() const { return overflowSamples_.load(std::memory_order_relaxed); }
    uint64_t concealedCallbacks() const { return concealedCallbacks_.load(std::memory_order_relaxed); }
    uint32_t underruns() const { return underruns_.load(std::memory_order_relaxed); }
    bool isPrebuffering() const { return prebufferingFlag_.load(std::memory_order_relaxed); }

    // Called inside real-time Oboe audio callback ONLY. Zero locks, zero allocations.
    bool readResampled(int16_t* out, int32_t numFrames, int32_t channels) {
        if (!out || numFrames <= 0) return false;
        const uint64_t wp = writePos_.load(std::memory_order_acquire);
        uint64_t rp = readPos_.load(std::memory_order_relaxed);
        int64_t avail = wp > rp ? static_cast<int64_t>(wp - rp) : 0;

        const int32_t target = targetSamples_.load(std::memory_order_relaxed);
        const int32_t maxAllowed = maxAllowedSamples_.load(std::memory_order_relaxed);
        const double ratio = playbackRatio_.load(std::memory_order_relaxed);
        const float g = gain_.load(std::memory_order_relaxed);

        if (reanchorRequested_.exchange(false, std::memory_order_acquire)) {
            if (avail > target) {
                uint64_t drop = static_cast<uint64_t>(avail - target);
                rp += drop;
                avail = target;
                fracPos_ = 0.0;
                fadeInRemaining_ = fadeSamples_;
            } else if (avail < target) {
                inPrebuffer_ = true;
                fadeInRemaining_ = fadeSamples_;
            }
        }

        if (avail > maxAllowed) {
            uint64_t drop = static_cast<uint64_t>(avail - target);
            rp += drop;
            avail = target;
            fracPos_ = 0.0;
            fadeInRemaining_ = fadeSamples_;
            overflowSamples_.fetch_add(drop, std::memory_order_relaxed);
        }

        if (inPrebuffer_) {
            if (avail < target) {
                prebufferingFlag_.store(true, std::memory_order_relaxed);
                emitDecay(out, numFrames, channels);
                concealedCallbacks_.fetch_add(1, std::memory_order_relaxed);
                readPos_.store(rp, std::memory_order_release);
                return false;
            }
            inPrebuffer_ = false;
            prebufferingFlag_.store(false, std::memory_order_relaxed);
            fadeInRemaining_ = std::max(fadeInRemaining_, fadeSamples_);
        }

        const int32_t minNeeded = std::max<int32_t>(4, static_cast<int32_t>(std::ceil(numFrames * ratio * 0.5)));
        if (avail < minNeeded) {
            inPrebuffer_ = true;
            prebufferingFlag_.store(true, std::memory_order_relaxed);
            underruns_.fetch_add(1, std::memory_order_relaxed);
            concealedCallbacks_.fetch_add(1, std::memory_order_relaxed);
            emitDecay(out, numFrames, channels);
            readPos_.store(rp, std::memory_order_release);
            return false;
        }

        for (int32_t i = 0; i < numFrames; ++i) {
            if (avail <= 1) {
                inPrebuffer_ = true;
                prebufferingFlag_.store(true, std::memory_order_relaxed);
                underruns_.fetch_add(1, std::memory_order_relaxed);
                concealedCallbacks_.fetch_add(1, std::memory_order_relaxed);
                emitDecay(out + i * channels, numFrames - i, channels);
                readPos_.store(rp, std::memory_order_release);
                return false;
            }

            const size_t i0 = static_cast<size_t>(rp % static_cast<uint64_t>(capacity_));
            const size_t i1 = static_cast<size_t>((rp + 1) % static_cast<uint64_t>(capacity_));
            const double s0 = static_cast<double>(ring_[i0]);
            const double s1 = static_cast<double>(ring_[i1]);
            double val = (s0 + (s1 - s0) * fracPos_) * static_cast<double>(g);

            if (fadeInRemaining_ > 0) {
                const double env = static_cast<double>(fadeSamples_ - fadeInRemaining_ + 1) / static_cast<double>(fadeSamples_);
                val *= std::max(0.0, std::min(1.0, env));
                fadeInRemaining_--;
            }

            int32_t rounded = static_cast<int32_t>(std::llround(val));
            rounded = std::max<int32_t>(-32768, std::min<int32_t>(32767, rounded));
            const int16_t sample = static_cast<int16_t>(rounded);
            lastSample_ = sample;
            for (int32_t c = 0; c < channels; ++c) {
                out[i * channels + c] = sample;
            }

            fracPos_ += ratio;
            const int64_t adv = static_cast<int64_t>(fracPos_);
            if (adv > 0) {
                const int64_t step = std::min<int64_t>(adv, avail);
                rp += static_cast<uint64_t>(step);
                avail -= step;
                fracPos_ -= static_cast<double>(step);
            }
        }
        prebufferingFlag_.store(false, std::memory_order_relaxed);
        readPos_.store(rp, std::memory_order_release);
        return true;
    }

private:
    void emitDecay(int16_t* dst, int32_t frames, int32_t channels) {
        for (int32_t i = 0; i < frames; ++i) {
            if (lastSample_ != 0) {
                int32_t next = static_cast<int32_t>(lastSample_ * 0.85f);
                if (std::abs(next) < 8) next = 0;
                lastSample_ = static_cast<int16_t>(next);
            }
            for (int32_t c = 0; c < channels; ++c) {
                dst[i * channels + c] = lastSample_;
            }
        }
    }

    const int32_t capacity_;
    std::vector<int16_t> ring_;
    alignas(64) std::atomic<uint64_t> writePos_{0};
    alignas(64) std::atomic<uint64_t> readPos_{0};

    std::atomic<int32_t> targetSamples_{2400};
    std::atomic<int32_t> maxAllowedSamples_{12000};
    std::atomic<double> playbackRatio_{1.0};
    std::atomic<float> gain_{0.75f};
    std::atomic<bool> reanchorRequested_{false};
    std::atomic<bool> prebufferingFlag_{true};

    std::atomic<uint64_t> overflowSamples_{0};
    std::atomic<uint64_t> concealedCallbacks_{0};
    std::atomic<uint32_t> underruns_{0};

    // Consumer-only state inside real-time callback
    int32_t fadeSamples_{240};
    int32_t fadeInRemaining_{240};
    bool inPrebuffer_{true};
    double fracPos_{0.0};
    int16_t lastSample_{0};
};

} // namespace surroundlink

package online.shardul.surroundlink;

final class PcmRingBuffer {
    private final short[] ring;
    private final int capacity;
    private final int sampleRate;
    private final int fadeSamples;
    private int readIndex;
    private int writeIndex;
    private int available;
    private double fracOffset;
    private int fadeInRemaining;
    private boolean inUnderrun = true;
    private int prebufferGoal;
    private short lastOutSample;
    private long overflowSamples;
    private long concealedFrames;
    private long totalWrittenSamples;
    private long totalReadSamples;

    PcmRingBuffer(int sampleRate, int capacityMs) {
        this.sampleRate = Math.max(8000, sampleRate);
        this.capacity = Math.max(this.sampleRate / 2, (int) ((long) this.sampleRate * capacityMs / 1000L));
        this.ring = new short[this.capacity];
        this.fadeSamples = Math.max(32, this.sampleRate / 200); // 5 ms ramp
    }

    synchronized void setPrebufferGoalSamples(int goalSamples) {
        this.prebufferGoal = Math.max(0, Math.min(capacity - 64, goalSamples));
    }

    synchronized int getAvailableSamples() {
        return available;
    }

    synchronized int getAvailableMs() {
        return (int) Math.round(available * 1000.0 / sampleRate);
    }

    synchronized int getCapacitySamples() {
        return capacity;
    }

    synchronized long getOverflowSamples() {
        return overflowSamples;
    }

    synchronized long getConcealedFrames() {
        return concealedFrames;
    }

    synchronized long getTotalWrittenSamples() {
        return totalWrittenSamples;
    }

    synchronized long getTotalReadSamples() {
        return totalReadSamples;
    }

    synchronized boolean isPrebuffering() {
        return inUnderrun && available < prebufferGoal;
    }

    synchronized void writeLittleEndianPcm16(byte[] src, int byteLen, int maxAllowedSamples) {
        int count = byteLen / 2;
        if (count <= 0) return;
        int capLimit = Math.max(64, Math.min(capacity, maxAllowedSamples));
        if (count >= capacity) {
            int skip = count - capLimit;
            overflowSamples += available + skip;
            readIndex = 0;
            writeIndex = 0;
            available = 0;
            fracOffset = 0.0;
            for (int i = skip; i < count; i++) {
                int bi = i * 2;
                ring[writeIndex] = (short) ((src[bi] & 0xFF) | (src[bi + 1] << 8));
                writeIndex = (writeIndex + 1) % capacity;
                available++;
            }
            totalWrittenSamples += count;
            fadeInRemaining = fadeSamples;
            return;
        }

        if (available + count > capLimit) {
            int excess = (available + count) - capLimit;
            int drop = Math.min(available, excess);
            readIndex = (readIndex + drop) % capacity;
            available -= drop;
            fracOffset = 0.0;
            overflowSamples += drop;
            fadeInRemaining = fadeSamples;
        }

        for (int i = 0; i < count; i++) {
            int bi = i * 2;
            ring[writeIndex] = (short) ((src[bi] & 0xFF) | (src[bi + 1] << 8));
            writeIndex = (writeIndex + 1) % capacity;
        }
        available += count;
        totalWrittenSamples += count;
    }

    synchronized void writeSamples(short[] src, int count, int maxAllowedSamples) {
        if (count <= 0) return;
        int capLimit = Math.max(64, Math.min(capacity, maxAllowedSamples));
        if (available + count > capLimit) {
            int excess = (available + count) - capLimit;
            int drop = Math.min(available, excess);
            readIndex = (readIndex + drop) % capacity;
            available -= drop;
            fracOffset = 0.0;
            overflowSamples += drop;
            fadeInRemaining = fadeSamples;
        }
        for (int i = 0; i < count; i++) {
            ring[writeIndex] = src[i];
            writeIndex = (writeIndex + 1) % capacity;
        }
        available += count;
        totalWrittenSamples += count;
    }

    /**
     * Performs one controlled re-anchor when the target delay jumps substantially.
     * If more audio than target is queued, trims excess with a short fade-in.
     * If less audio than target is queued, enters clean prebuffering so audio accumulates smoothly.
     */
    synchronized void reanchorTo(int targetSamples) {
        int clamped = Math.max(fadeSamples, Math.min(capacity - 64, targetSamples));
        if (available > clamped) {
            int drop = available - clamped;
            readIndex = (readIndex + drop) % capacity;
            available -= drop;
            fracOffset = 0.0;
            fadeInRemaining = fadeSamples;
        } else if (available < clamped) {
            prebufferGoal = clamped;
            inUnderrun = true;
            fadeInRemaining = fadeSamples;
        }
    }

    /**
     * Reads outCount samples at the requested resampling ratio into preallocated out[].
     * Returns true if real audio was produced, false if concealed silence/prebuffer was emitted.
     */
    synchronized boolean readResampled(short[] out, int outCount, double ratio) {
        if (outCount <= 0) return false;
        double safeRatio = Math.max(0.95, Math.min(1.05, ratio));

        if (inUnderrun) {
            if (available < prebufferGoal) {
                for (int i = 0; i < outCount; i++) {
                    out[i] = decayToZero();
                }
                concealedFrames++;
                return false;
            }
            inUnderrun = false;
            fadeInRemaining = Math.max(fadeInRemaining, fadeSamples);
        }

        int needed = (int) Math.ceil(outCount * safeRatio) + 2;
        if (available < Math.max(4, needed / 2)) {
            inUnderrun = true;
            for (int i = 0; i < outCount; i++) {
                out[i] = decayToZero();
            }
            concealedFrames++;
            return false;
        }

        for (int i = 0; i < outCount; i++) {
            if (available <= 1) {
                inUnderrun = true;
                for (int j = i; j < outCount; j++) {
                    out[j] = decayToZero();
                }
                concealedFrames++;
                return false;
            }
            int idx0 = readIndex;
            int idx1 = (readIndex + 1) % capacity;
            double s0 = ring[idx0];
            double s1 = ring[idx1];
            double interp = s0 + (s1 - s0) * fracOffset;

            if (fadeInRemaining > 0) {
                double gain = (double) (fadeSamples - fadeInRemaining + 1) / fadeSamples;
                interp *= Math.max(0.0, Math.min(1.0, gain));
                fadeInRemaining--;
            }

            short sample = (short) Math.max(-32768, Math.min(32767, Math.round(interp)));
            out[i] = sample;
            lastOutSample = sample;
            totalReadSamples++;

            fracOffset += safeRatio;
            int advance = (int) Math.floor(fracOffset);
            if (advance > 0) {
                int step = Math.min(advance, available);
                readIndex = (readIndex + step) % capacity;
                available -= step;
                fracOffset -= step;
            }
        }
        return true;
    }

    private short decayToZero() {
        if (lastOutSample == 0) return 0;
        int next = (int) (lastOutSample * 0.85f);
        if (Math.abs(next) < 8) next = 0;
        lastOutSample = (short) next;
        return lastOutSample;
    }
}

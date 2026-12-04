package online.shardul.surroundlink.audio;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.concurrent.locks.LockSupport;

/**
 * Java AudioTrack output backend supporting both optimized FastMixer low-latency
 * configuration and legacy Compatibility (>= 100 ms) fallback.
 */
public final class AudioTrackBackend implements AudioOutputBackend {
    private final AudioManager audioManager;
    private volatile AudioTrack track;
    private volatile boolean running;
    private Thread worker;

    private int sourceRate = 48000;
    private int deviceRate = 48000;
    private int framesPerBurst = 256;
    private int bufferSizeFrames;
    private int bufferSizeMs;
    private int underrunBase;
    private long writtenFrames;
    private volatile double hwLatencyMs = 40.0;
    private volatile double ratio = 1.0;
    private volatile float gain = 0.75f;
    private volatile int targetMs = 80;
    private volatile int maxAllowedMs = 300;
    private volatile boolean reanchorPending;
    private String summary = "AudioTrack idle";

    private final Object ringLock = new Object();
    private short[] ring;
    private int ringCap;
    private int readIdx;
    private int writeIdx;
    private int available;
    private double fracPos;
    private int fadeInRemaining;
    private int fadeSamples = 240;
    private boolean inPrebuffer = true;
    private short lastSample;
    private long overflowSamples;
    private long concealedFrames;
    private int internalUnderruns;

    public AudioTrackBackend(AudioManager audioManager) {
        this.audioManager = audioManager;
    }

    @Override
    public boolean start(int sourceSampleRate, int preferredDeviceId, boolean lowLatency,
                         boolean preferExclusive, int burstCountTarget) throws IOException {
        stopWorker();
        this.sourceRate = Math.max(8000, sourceSampleRate);
        int nativeRate = this.sourceRate;
        int burst = 256;
        AudioDeviceInfo preferredDev = null;

        if (audioManager != null) {
            try {
                String srProp = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE);
                if (srProp != null) {
                    int parsed = Integer.parseInt(srProp);
                    if (parsed >= 8000 && parsed <= 192000) nativeRate = parsed;
                }
            } catch (Exception ignored) {
            }
            try {
                String fpProp = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER);
                if (fpProp != null) {
                    int parsed = Integer.parseInt(fpProp);
                    if (parsed >= 64 && parsed <= 4096) burst = parsed;
                }
            } catch (Exception ignored) {
            }
            if (preferredDeviceId > 0) {
                for (AudioDeviceInfo dev : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    if (dev.getId() == preferredDeviceId) {
                        preferredDev = dev;
                        break;
                    }
                }
            }
        }

        // Preserve exact source sample rate if lowLatency requested and nativeRate matches, else resample via ring.
        this.deviceRate = lowLatency ? nativeRate : this.sourceRate;
        this.framesPerBurst = burst;

        int channel = AudioFormat.CHANNEL_OUT_MONO;
        int encoding = AudioFormat.ENCODING_PCM_16BIT;
        int minBytes = AudioTrack.getMinBufferSize(this.deviceRate, channel, encoding);
        if (minBytes <= 0) throw new IOException("AudioTrack cannot play sample rate " + this.deviceRate);

        int trackBytes;
        if (lowLatency) {
            int burstBytes = burst * 2 * Math.max(2, burstCountTarget);
            trackBytes = Math.max(minBytes, burstBytes);
        } else {
            trackBytes = Math.max(minBytes * 2, this.deviceRate / 5); // >= 100 ms Compatibility policy
        }

        AudioTrack.Builder builder = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(lowLatency ? AudioAttributes.CONTENT_TYPE_SONIFICATION : AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(this.deviceRate)
                        .setChannelMask(channel)
                        .setEncoding(encoding)
                        .build())
                .setBufferSizeInBytes(trackBytes)
                .setTransferMode(AudioTrack.MODE_STREAM);

        if (lowLatency) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
        }

        AudioTrack t = builder.build();
        if (preferredDev != null) {
            t.setPreferredDevice(preferredDev);
        }
        if (lowLatency) {
            try {
                Method setStart = AudioTrack.class.getMethod("setStartThresholdInFrames", int.class);
                setStart.invoke(t, Math.min(t.getBufferSizeInFrames(), Math.max(burst, 128)));
            } catch (Throwable ignored) {
            }
        }

        this.track = t;
        this.bufferSizeFrames = t.getBufferSizeInFrames();
        this.bufferSizeMs = (int) Math.round(bufferSizeFrames * 1000.0 / this.deviceRate);
        this.hwLatencyMs = this.bufferSizeMs;
        this.underrunBase = t.getUnderrunCount();
        this.writtenFrames = 0;

        int perf = t.getPerformanceMode();
        String perfLabel = perf == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY ? "LowLatency"
                : (perf == AudioTrack.PERFORMANCE_MODE_POWER_SAVING ? "PowerSaving" : "Normal");
        this.summary = String.format("AudioTrack/%s · %d Hz · burst %df · buf %d ms",
                perfLabel, this.deviceRate, this.framesPerBurst, this.bufferSizeMs);

        synchronized (ringLock) {
            this.ringCap = this.sourceRate * 2;
            this.ring = new short[this.ringCap];
            this.readIdx = 0;
            this.writeIdx = 0;
            this.available = 0;
            this.fracPos = 0.0;
            this.fadeSamples = Math.max(32, this.sourceRate / 200);
            this.fadeInRemaining = this.fadeSamples;
            this.inPrebuffer = true;
            this.lastSample = 0;
            this.overflowSamples = 0;
            this.concealedFrames = 0;
            this.internalUnderruns = 0;
        }

        t.setVolume(gain);
        this.running = true;
        this.worker = new Thread(() -> runWorker(lowLatency), "surround-audiotrack");
        this.worker.start();
        return true;
    }

    private void runWorker(boolean lowLatency) {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Exception ignored) {
        }
        AudioTrack t = this.track;
        if (t == null) return;
        final int blockFrames = lowLatency ? Math.max(96, Math.min(framesPerBurst, deviceRate / 200))
                : Math.max(160, deviceRate / 100);
        final short[] block = new short[blockFrames];
        final AudioTimestamp ts = new AudioTimestamp();
        long loops = 0;
        boolean played = false;

        try {
            while (running) {
                int targetSamples = (int) ((long) sourceRate * targetMs / 1000L);
                if (!played) {
                    int avail;
                    synchronized (ringLock) {
                        avail = available;
                    }
                    if (avail < targetSamples) {
                        LockSupport.parkNanos(2_000_000L);
                        continue;
                    }
                    t.play();
                    played = true;
                }

                readResampled(block, blockFrames);
                int pos = 0;
                while (pos < blockFrames && running) {
                    int n = t.write(block, pos, blockFrames - pos, AudioTrack.WRITE_BLOCKING);
                    if (n < 0) {
                        break;
                    }
                    if (n == 0) {
                        LockSupport.parkNanos(1_000_000L);
                    } else {
                        pos += n;
                        writtenFrames += n;
                    }
                }
                loops++;
                if ((loops & 7L) == 0L && t.getTimestamp(ts)) {
                    double queuedFrames = Math.max(0.0, (double) (writtenFrames - ts.framePosition));
                    double ageMs = (System.nanoTime() - ts.nanoTime) / 1_000_000.0;
                    double est = (queuedFrames * 1000.0 / deviceRate) - Math.max(0.0, Math.min(50.0, ageMs));
                    if (est >= 1.0 && est < 600.0) {
                        hwLatencyMs = est;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int writePcm16Bytes(byte[] data, int byteLen) {
        int count = byteLen / 2;
        if (count <= 0) return 0;
        synchronized (ringLock) {
            if (ring == null) return 0;
            int capLimit = Math.max(128, Math.min(ringCap - 64, (int) ((long) sourceRate * maxAllowedMs / 1000L)));
            int targetSamples = Math.max(64, Math.min(capLimit, (int) ((long) sourceRate * targetMs / 1000L)));
            if (available + count > capLimit) {
                int drop = Math.min(available, (available + count) - targetSamples);
                readIdx = (readIdx + drop) % ringCap;
                available -= drop;
                fracPos = 0.0;
                overflowSamples += drop;
                fadeInRemaining = fadeSamples;
            }
            for (int i = 0; i < count; i++) {
                int bi = i * 2;
                ring[writeIdx] = (short) ((data[bi] & 0xFF) | (data[bi + 1] << 8));
                writeIdx = (writeIdx + 1) % ringCap;
            }
            available += count;
            return count;
        }
    }

    @Override
    public int writePcm16Shorts(short[] data, int sampleCount) {
        if (sampleCount <= 0 || data == null) return 0;
        synchronized (ringLock) {
            if (ring == null) return 0;
            int capLimit = Math.max(128, Math.min(ringCap - 64, (int) ((long) sourceRate * maxAllowedMs / 1000L)));
            int targetSamples = Math.max(64, Math.min(capLimit, (int) ((long) sourceRate * targetMs / 1000L)));
            if (available + sampleCount > capLimit) {
                int drop = Math.min(available, (available + sampleCount) - targetSamples);
                readIdx = (readIdx + drop) % ringCap;
                available -= drop;
                fracPos = 0.0;
                overflowSamples += drop;
                fadeInRemaining = fadeSamples;
            }
            for (int i = 0; i < sampleCount; i++) {
                ring[writeIdx] = data[i];
                writeIdx = (writeIdx + 1) % ringCap;
            }
            available += sampleCount;
            return sampleCount;
        }
    }

    private void readResampled(short[] out, int outCount) {
        double baseRatio = (double) sourceRate / (double) Math.max(8000, deviceRate);
        double safeRatio = Math.max(0.5, Math.min(2.0, baseRatio * ratio));
        synchronized (ringLock) {
            int targetSamples = Math.max(64, Math.min(ringCap - 128, (int) ((long) sourceRate * targetMs / 1000L)));
            if (reanchorPending) {
                reanchorPending = false;
                if (available > targetSamples) {
                    int drop = available - targetSamples;
                    readIdx = (readIdx + drop) % ringCap;
                    available -= drop;
                    fracPos = 0.0;
                    fadeInRemaining = fadeSamples;
                } else if (available < targetSamples) {
                    inPrebuffer = true;
                    fadeInRemaining = fadeSamples;
                }
            }
            if (inPrebuffer) {
                if (available < targetSamples) {
                    for (int i = 0; i < outCount; i++) out[i] = decayToZero();
                    concealedFrames++;
                    return;
                }
                inPrebuffer = false;
                fadeInRemaining = Math.max(fadeInRemaining, fadeSamples);
            }
            int minNeeded = Math.max(4, (int) Math.ceil(outCount * safeRatio * 0.5));
            if (available < minNeeded) {
                inPrebuffer = true;
                internalUnderruns++;
                concealedFrames++;
                for (int i = 0; i < outCount; i++) out[i] = decayToZero();
                return;
            }
            for (int i = 0; i < outCount; i++) {
                if (available <= 1) {
                    inPrebuffer = true;
                    internalUnderruns++;
                    concealedFrames++;
                    for (int j = i; j < outCount; j++) out[j] = decayToZero();
                    return;
                }
                double s0 = ring[readIdx];
                double s1 = ring[(readIdx + 1) % ringCap];
                double interp = s0 + (s1 - s0) * fracPos;
                if (fadeInRemaining > 0) {
                    double env = (double) (fadeSamples - fadeInRemaining + 1) / fadeSamples;
                    interp *= Math.max(0.0, Math.min(1.0, env));
                    fadeInRemaining--;
                }
                short s = (short) Math.max(-32768, Math.min(32767, Math.round(interp)));
                out[i] = s;
                lastSample = s;
                fracPos += safeRatio;
                int adv = (int) Math.floor(fracPos);
                if (adv > 0) {
                    int step = Math.min(adv, available);
                    readIdx = (readIdx + step) % ringCap;
                    available -= step;
                    fracPos -= step;
                }
            }
        }
    }

    private short decayToZero() {
        if (lastSample == 0) return 0;
        int next = (int) (lastSample * 0.85f);
        if (Math.abs(next) < 8) next = 0;
        lastSample = (short) next;
        return lastSample;
    }

    @Override
    public void setRingTargets(int targetMs, int maxAllowedMs) {
        this.targetMs = Math.max(6, targetMs);
        this.maxAllowedMs = Math.max(80, maxAllowedMs);
    }

    @Override
    public void setPlaybackRateAndGain(double ratio, float gain) {
        this.ratio = ratio;
        this.gain = Math.max(0f, Math.min(1f, gain));
        AudioTrack t = this.track;
        if (t != null) {
            try {
                t.setVolume(this.gain);
            } catch (IllegalStateException ignored) {
            }
        }
    }

    @Override
    public void requestReanchor() {
        this.reanchorPending = true;
    }

    @Override
    public double getRingOccupancyMs() {
        synchronized (ringLock) {
            return available * 1000.0 / Math.max(8000, sourceRate);
        }
    }

    @Override
    public double getHardwareLatencyMs() {
        return hwLatencyMs;
    }

    @Override
    public int getBufferSizeMs() {
        return bufferSizeMs;
    }

    @Override
    public int getUnderruns() {
        AudioTrack t = this.track;
        int hwUnd = 0;
        if (t != null) {
            try {
                hwUnd = Math.max(0, t.getUnderrunCount() - underrunBase);
            } catch (IllegalStateException ignored) {
            }
        }
        synchronized (ringLock) {
            return Math.max(hwUnd, internalUnderruns);
        }
    }

    @Override
    public long getOverflows() {
        synchronized (ringLock) {
            return overflowSamples;
        }
    }

    @Override
    public long getConcealedFrames() {
        synchronized (ringLock) {
            return concealedFrames;
        }
    }

    @Override
    public boolean isPrebuffering() {
        synchronized (ringLock) {
            return inPrebuffer && available < (int) ((long) sourceRate * targetMs / 1000L);
        }
    }

    @Override
    public String getBackendSummary() {
        return summary;
    }

    @Override
    public boolean isNativeCallbackDriven() {
        return false;
    }

    private void stopWorker() {
        running = false;
        Thread w = worker;
        worker = null;
        if (w != null) {
            try {
                w.join(1200);
            } catch (InterruptedException ignored) {
            }
        }
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try {
                t.pause();
                t.flush();
            } catch (IllegalStateException ignored) {
            }
            try {
                t.release();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void close() {
        stopWorker();
    }
}

package online.shardul.surroundlink;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Network;
import android.os.Process;
import android.os.SystemClock;
import android.util.Base64;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

final class Receiver implements AutoCloseable {
    interface Status {
        void show(String message);
    }

    static final class Stats {
        final String phase;
        final int sampleRate;
        final double rttMs;
        final long clockOffsetUs;
        final int jitterMs;
        final long frames;
        final int lateDrops;
        final int underruns;
        final double underrunsPerMin;
        final long overflows;
        final long concealedFrames;
        final int bufferOccupancyMs;
        final int targetBufferMs;
        final int audioTrackBufferMs;
        final int driftPpm;
        final double playbackRate;
        final int requestedDelayMs;
        final int effectiveDelayMs;
        final boolean adjusting;
        final boolean clamped;
        final String stabilityLabel;
        final float rmsLevel;

        Stats(String phase, int sampleRate, double rttMs, long clockOffsetUs, int jitterMs,
              long frames, int lateDrops, int underruns, double underrunsPerMin, long overflows,
              long concealedFrames, int bufferOccupancyMs, int targetBufferMs, int audioTrackBufferMs,
              int driftPpm, double playbackRate, int requestedDelayMs, int effectiveDelayMs,
              boolean adjusting, boolean clamped, String stabilityLabel, float rmsLevel) {
            this.phase = phase;
            this.sampleRate = sampleRate;
            this.rttMs = rttMs;
            this.clockOffsetUs = clockOffsetUs;
            this.jitterMs = jitterMs;
            this.frames = frames;
            this.lateDrops = lateDrops;
            this.underruns = underruns;
            this.underrunsPerMin = underrunsPerMin;
            this.overflows = overflows;
            this.concealedFrames = concealedFrames;
            this.bufferOccupancyMs = bufferOccupancyMs;
            this.targetBufferMs = targetBufferMs;
            this.audioTrackBufferMs = audioTrackBufferMs;
            this.driftPpm = driftPpm;
            this.playbackRate = playbackRate;
            this.requestedDelayMs = requestedDelayMs;
            this.effectiveDelayMs = effectiveDelayMs;
            this.adjusting = adjusting;
            this.clamped = clamped;
            this.stabilityLabel = stabilityLabel;
            this.rmsLevel = rmsLevel;
        }
    }

    interface TelemetryListener {
        void onTelemetry(Stats stats);
    }

    private final Socket raw;
    private final Status status;
    private final TelemetryListener telemetry;
    private final DelayController controller;
    private volatile boolean stopped;
    private volatile boolean eofReached;
    private volatile float liveVolume = 0.75f;
    private volatile boolean liveMuted;
    private volatile AudioTrack activeTrack;

    Receiver(Network network, Status status) throws IOException {
        this(network, status, null, 0, 0.75f, false, StabilityProfile.AUTOMATIC);
    }

    Receiver(Network network, Status status, TelemetryListener telemetry,
             int trimMs, float volume, boolean muted, StabilityProfile profile) throws IOException {
        this.status = status;
        this.telemetry = telemetry;
        this.liveVolume = volume;
        this.liveMuted = muted;
        this.controller = new DelayController(profile, trimMs, false);
        this.raw = network == null ? new Socket() : network.getSocketFactory().createSocket();
    }

    void setTrimMs(int trimMs) {
        controller.setRequestedDelayMs(trimMs);
    }

    void setStabilityProfile(StabilityProfile profile) {
        controller.setStabilityProfile(profile);
    }

    void setVolume(float volume, boolean muted) {
        this.liveVolume = Math.max(0f, Math.min(1f, volume));
        this.liveMuted = muted;
        AudioTrack t = activeTrack;
        if (t != null) {
            try {
                t.setVolume(this.liveMuted ? 0f : this.liveVolume);
            } catch (IllegalStateException ignored) {
            }
        }
    }

    @Override
    public void close() {
        stopped = true;
        try {
            raw.close();
        } catch (IOException ignored) {
        }
    }

    private static long us() {
        return SystemClock.elapsedRealtimeNanos() / 1000;
    }

    static SSLSocketFactory pinned(byte[] pin) throws GeneralSecurityException {
        X509TrustManager trust = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                throw new CertificateException("Server role only");
            }
            public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                try {
                    if (chain.length == 0 || !MessageDigest.isEqual(pin,
                            MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()))) {
                        throw new CertificateException("Host does not match pairing ticket");
                    }
                } catch (NoSuchAlgorithmException e) {
                    throw new CertificateException(e);
                }
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{trust}, null);
        return ctx.getSocketFactory();
    }

    private void emitPhase(String phase, int rate, double rttMs, long offsetUs, int jitterMs,
                           long frames, int underruns, double undPerMin, long overflows,
                           long concealed, int occMs, int targetMs, int trackBufMs, float rms) {
        if (telemetry == null) return;
        telemetry.onTelemetry(new Stats(
                phase, rate, rttMs, offsetUs, jitterMs, frames, 0, underruns, undPerMin,
                overflows, concealed, occMs, targetMs, trackBufMs,
                controller.getDriftPpm(), controller.getPlaybackRate(),
                controller.getRequestedDelayMs(), controller.getEffectiveDelayMs(),
                controller.isAdjusting(), controller.isClamped(),
                controller.getProfile().label, rms));
    }

    void run(String host, String ticket, int trimMs) throws Exception {
        controller.setRequestedDelayMs(trimMs);
        byte[] key = Base64.decode(ticket.trim(), Base64.URL_SAFE);
        if (key.length != 48) throw new IOException("Invalid pairing ticket");
        emitPhase("Connecting", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f);
        raw.connect(new InetSocketAddress(host, 47832), 5000);
        raw.setSoTimeout(6000);
        raw.setTcpNoDelay(true);
        emitPhase("Authenticating", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f);
        try (SSLSocket tls = (SSLSocket) pinned(Arrays.copyOf(key, 32)).createSocket(raw, host, 47832, true)) {
            tls.startHandshake();
            DataInputStream in = new DataInputStream(new BufferedInputStream(tls.getInputStream(), 16384));
            DataOutputStream out = new DataOutputStream(tls.getOutputStream());
            out.writeBytes("SL01");
            out.write(key, 32, 16);
            if (in.readUnsignedShort() != 0x4f4b) throw new IOException("Pairing rejected");
            emitPhase("Synchronizing", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f);
            long[] clock = probe(in, out);
            controller.updateClockProbe(clock[0], clock[1]);
            int rate = in.readInt();
            if (rate < 8000 || rate > 192000) throw new IOException("Bad sample rate");
            double rttMs = clock[1] / 1000.0;
            status.show("Paired · " + rate + " Hz · clock probe RTT " + rttMs + " ms");
            emitPhase("Prebuffering", rate, rttMs, controller.getFilteredClockOffsetUs(), 0,
                    0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f);
            raw.setSoTimeout(0);
            streamDecoupled(in, out, rate, rttMs);
        } finally {
            close();
        }
    }

    static long[] probe(DataInputStream in, DataOutputStream out) throws IOException {
        long best = Long.MAX_VALUE, offset = 0;
        for (int i = 0; i < 5; i++) {
            long a = us();
            out.writeByte(1);
            long b = in.readLong(), c = in.readLong(), d = us();
            long rtt = d - a - (c - b);
            if (rtt < best) {
                best = rtt;
                offset = Wire.phoneOffset(a, b, c, d);
            }
        }
        return new long[]{offset, best};
    }

    private static float computeRms(short[] samples, int count) {
        if (count <= 0) return 0f;
        long sumSq = 0;
        for (int i = 0; i < count; i++) {
            int s = samples[i];
            sumSq += (long) s * s;
        }
        double rms = Math.sqrt((double) sumSq / count) / 32768.0;
        return (float) Math.min(1.0, rms);
    }

    private void streamDecoupled(DataInputStream in, DataOutputStream out, int rate, double initialRttMs) throws Exception {
        final PcmRingBuffer ringBuffer = new PcmRingBuffer(rate, 2000);
        final int initialTargetSamples = (int) ((long) rate * controller.getTargetBufferMs() / 1000L);
        ringBuffer.setPrebufferGoalSamples(initialTargetSamples);

        final double[] liveRttMs = {initialRttMs};
        final long[] liveFrames = {0};
        final int[] liveUnderruns = {0};
        final Throwable[] workerError = {null};
        final long startTimeMs = SystemClock.elapsedRealtime();

        Thread playbackThread = new Thread(() -> {
            try {
                runPlaybackWorker(ringBuffer, rate, startTimeMs, liveRttMs, liveFrames, liveUnderruns);
            } catch (Throwable t) {
                workerError[0] = t;
                close();
            }
        }, "surround-audio-out");
        playbackThread.start();

        int expected = 0;
        long previousArrival = 0;
        long previousPacketTarget = 0;
        double jitterUs = 0;
        byte[] rxBuf = new byte[rate / 25 + 64]; // Preallocated network frame buffer

        try {
            while (!stopped) {
                Wire packet = Wire.read(in, expected, rxBuf.length);
                if (packet == null) {
                    eofReached = true;
                    break;
                }
                int seq = packet.sequence;
                int size = packet.size;
                if (size == 0) {
                    long[] clock = probe(in, out);
                    controller.updateClockProbe(clock[0], clock[1]);
                    liveRttMs[0] = clock[1] / 1000.0;
                    continue;
                }
                expected++;
                in.readFully(rxBuf, 0, size);
                long arrival = us();
                if (previousArrival != 0) {
                    long expectedSpacing = packet.target - previousPacketTarget;
                    if (expectedSpacing > 0 && expectedSpacing < 100000) {
                        long variation = Math.abs((arrival - previousArrival) - expectedSpacing);
                        jitterUs += (Math.min(variation, 60000) - jitterUs) / 16.0;
                    }
                }
                previousArrival = arrival;
                previousPacketTarget = packet.target;

                controller.recordNetworkTiming(jitterUs / 1000.0, liveUnderruns[0], SystemClock.elapsedRealtime());
                int maxSamples = (int) ((long) rate * controller.getMaxAllowedBufferMs() / 1000L);
                ringBuffer.writeLittleEndianPcm16(rxBuf, size, maxSamples);
                liveFrames[0] = Integer.toUnsignedLong(seq) + 1L;
            }
        } finally {
            eofReached = true;
            playbackThread.join(1500);
            if (workerError[0] instanceof Exception) {
                throw (Exception) workerError[0];
            }
        }
    }

    private void runPlaybackWorker(PcmRingBuffer ringBuffer, int rate, long startTimeMs,
                                   double[] liveRttMs, long[] liveFrames, int[] liveUnderruns) throws IOException {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Exception ignored) {
        }

        int channel = AudioFormat.CHANNEL_OUT_MONO;
        int encoding = AudioFormat.ENCODING_PCM_16BIT;
        int minBytes = AudioTrack.getMinBufferSize(rate, channel, encoding);
        if (minBytes <= 0) throw new IOException("AudioTrack cannot play this sample rate");
        int trackBufferBytes = Math.max(minBytes * 2, rate / 5); // >= 100 ms at 48 kHz mono

        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(channel)
                        .setEncoding(encoding)
                        .build())
                .setBufferSizeInBytes(trackBufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        activeTrack = track;
        track.setVolume(liveMuted ? 0f : liveVolume);
        int trackBufferMs = (int) Math.round(track.getBufferSizeInFrames() * 1000.0 / rate);

        int blockSamples = Math.max(80, rate / 100); // 10 ms output block
        short[] outBlock = new short[blockSamples];
        long tickCount = 0;

        try {
            // Initial prebuffer before starting AudioTrack so startup avoids immediate underruns.
            while (!stopped && !eofReached) {
                int targetSamples = (int) ((long) rate * controller.getDesiredTargetBufferMs() / 1000L);
                ringBuffer.setPrebufferGoalSamples(targetSamples);
                if (ringBuffer.getAvailableSamples() >= targetSamples) break;
                emitPhase("Prebuffering", rate, liveRttMs[0], controller.getFilteredClockOffsetUs(),
                        (int) Math.round(controller.getSmoothedJitterMs()), liveFrames[0],
                        0, 0.0, ringBuffer.getOverflowSamples() / blockSamples,
                        ringBuffer.getConcealedFrames(), ringBuffer.getAvailableMs(),
                        controller.getTargetBufferMs(), trackBufferMs, 0f);
                LockSupport.parkNanos(5_000_000L);
            }

            if (stopped) return;
            track.play();

            while (!stopped) {
                if (eofReached && ringBuffer.getAvailableSamples() < blockSamples) {
                    break;
                }

                int desiredSamples = (int) ((long) rate * controller.getDesiredTargetBufferMs() / 1000L);
                ringBuffer.setPrebufferGoalSamples(desiredSamples);
                if (controller.consumePendingReanchor()) {
                    ringBuffer.reanchorTo(desiredSamples);
                }

                double ratio = controller.tick(ringBuffer.getAvailableMs(), 10);
                boolean realAudio = ringBuffer.readResampled(outBlock, blockSamples, ratio);

                int pos = 0;
                while (pos < blockSamples && !stopped) {
                    int n = track.write(outBlock, pos, blockSamples - pos, AudioTrack.WRITE_BLOCKING);
                    if (n < 0) throw new IOException("AudioTrack write failed: " + n);
                    if (n == 0) {
                        LockSupport.parkNanos(2_000_000L);
                    } else {
                        pos += n;
                    }
                }

                tickCount++;
                int und = track.getUnderrunCount();
                liveUnderruns[0] = und;

                if (tickCount % 10 == 0) {
                    float rms = realAudio ? computeRms(outBlock, blockSamples) : 0f;
                    double elapsedMin = Math.max(1.0 / 60.0, (SystemClock.elapsedRealtime() - startTimeMs) / 60000.0);
                    double undPerMin = und / elapsedMin;
                    String phase = controller.isAdjusting()
                            ? "Adjusting synchronization"
                            : (ringBuffer.isPrebuffering() ? "Prebuffering" : "Playing");
                    int occMs = ringBuffer.getAvailableMs();
                    int targetMs = controller.getTargetBufferMs();
                    long overflows = ringBuffer.getOverflowSamples() / blockSamples;
                    long concealed = ringBuffer.getConcealedFrames();
                    emitPhase(phase, rate, liveRttMs[0], controller.getFilteredClockOffsetUs(),
                            (int) Math.round(controller.getSmoothedJitterMs()), liveFrames[0],
                            und, undPerMin, overflows, concealed, occMs, targetMs, trackBufferMs, rms);
                    if (tickCount % 100 == 0) {
                        status.show(phase + " · buf " + occMs + "/" + targetMs + " ms · jitter "
                                + Math.round(controller.getSmoothedJitterMs()) + " ms · underruns " + und);
                    }
                }
            }
        } finally {
            activeTrack = null;
            try {
                track.pause();
                track.flush();
            } catch (IllegalStateException ignored) {
            }
            track.release();
        }
    }
}

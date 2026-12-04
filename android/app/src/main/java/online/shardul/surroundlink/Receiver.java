package online.shardul.surroundlink;

import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Network;
import android.os.Process;
import android.os.SystemClock;
import android.util.Base64;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Locale;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import online.shardul.surroundlink.audio.AudioOutputBackend;
import online.shardul.surroundlink.audio.AudioTrackBackend;
import online.shardul.surroundlink.audio.OboeAudioBackend;
import online.shardul.surroundlink.audio.OpusCodec;
import online.shardul.surroundlink.transport.AudioTransport;
import online.shardul.surroundlink.transport.TcpAudioTransport;
import online.shardul.surroundlink.transport.UdpAudioTransport;
import org.json.JSONObject;

final class Receiver implements AutoCloseable {
    enum EnginePreference {
        AUTO("auto", "Automatic (Oboe/AAudio)"),
        OBOE("oboe", "Oboe / AAudio"),
        AUDIOTRACK_LOW_LATENCY("audiotrack_ll", "AudioTrack Low-Latency"),
        AUDIOTRACK_COMPAT("audiotrack_compat", "AudioTrack Compatibility");

        final String id;
        final String label;

        EnginePreference(String id, String label) {
            this.id = id;
            this.label = label;
        }

        static EnginePreference fromId(String id) {
            if (id != null) {
                for (EnginePreference p : values()) {
                    if (p.id.equalsIgnoreCase(id)) return p;
                }
            }
            return AUTO;
        }
    }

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
        final String transportLabel;
        final String backendLabel;
        final String operatingModeLabel;
        final double hardwareLatencyMs;
        final double estTotalRearMs;
        final boolean controlledFront;
        final double frontHwLatencyMs;
        final double frontDelayMs;
        final long packetLoss;
        final long outOfOrder;

        Stats(String phase, int sampleRate, double rttMs, long clockOffsetUs, int jitterMs,
              long frames, int lateDrops, int underruns, double underrunsPerMin, long overflows,
              long concealedFrames, int bufferOccupancyMs, int targetBufferMs, int audioTrackBufferMs,
              int driftPpm, double playbackRate, int requestedDelayMs, int effectiveDelayMs,
              boolean adjusting, boolean clamped, String stabilityLabel, float rmsLevel,
              String transportLabel, String backendLabel, String operatingModeLabel,
              double hardwareLatencyMs, double estTotalRearMs, boolean controlledFront,
              double frontHwLatencyMs, double frontDelayMs, long packetLoss, long outOfOrder) {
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
            this.transportLabel = transportLabel;
            this.backendLabel = backendLabel;
            this.operatingModeLabel = operatingModeLabel;
            this.hardwareLatencyMs = hardwareLatencyMs;
            this.estTotalRearMs = estTotalRearMs;
            this.controlledFront = controlledFront;
            this.frontHwLatencyMs = frontHwLatencyMs;
            this.frontDelayMs = frontDelayMs;
            this.packetLoss = packetLoss;
            this.outOfOrder = outOfOrder;
        }
    }

    interface TelemetryListener {
        void onTelemetry(Stats stats);
    }

    private final Network network;
    private final AudioManager audioManager;
    private final Status status;
    private final TelemetryListener telemetry;
    private final DelayController controller;
    private volatile OperatingMode operatingMode;
    private volatile EnginePreference enginePref;
    private volatile boolean preferBuiltinSpeaker;
    private volatile boolean stopped;
    private volatile float liveVolume = 0.75f;
    private volatile boolean liveMuted;
    private volatile AudioOutputBackend activeBackend;
    private volatile AudioTransport activeTransport;
    private Socket rawSocket;

    Receiver(Network network, Status status) {
        this(network, null, status, null, 0, 0.75f, false,
                StabilityProfile.AUTOMATIC, OperatingMode.SYNCHRONIZED_CINEMA, EnginePreference.AUTO, true);
    }

    Receiver(Network network, AudioManager audioManager, Status status, TelemetryListener telemetry,
             int trimMs, float volume, boolean muted, StabilityProfile profile,
             OperatingMode opMode, EnginePreference enginePref, boolean preferBuiltinSpeaker) {
        this.network = network;
        this.audioManager = audioManager;
        this.status = status;
        this.telemetry = telemetry;
        this.liveVolume = volume;
        this.liveMuted = muted;
        this.operatingMode = opMode == null ? OperatingMode.SYNCHRONIZED_CINEMA : opMode;
        this.enginePref = enginePref == null ? EnginePreference.AUTO : enginePref;
        this.preferBuiltinSpeaker = preferBuiltinSpeaker;
        this.controller = new DelayController(profile, trimMs, false);
        if (this.operatingMode != OperatingMode.COMPATIBILITY) {
            this.controller.setOperatingMode(this.operatingMode, false);
        }
    }

    void setTrimMs(int trimMs) {
        controller.setRequestedDelayMs(trimMs);
    }

    void setStabilityProfile(StabilityProfile profile) {
        controller.setStabilityProfile(profile);
    }

    void setOperatingMode(OperatingMode mode) {
        if (mode == null) return;
        this.operatingMode = mode;
        controller.setOperatingMode(mode, controller.getEffectiveDelayMs() < 0 && activeTransport != null && activeTransport.isControlledFrontActive());
    }

    void setVolume(float volume, boolean muted) {
        this.liveVolume = Math.max(0f, Math.min(1f, volume));
        this.liveMuted = muted;
        AudioOutputBackend b = activeBackend;
        if (b != null) {
            b.setPlaybackRateAndGain(controller.getPlaybackRate(), this.liveMuted ? 0f : this.liveVolume);
        }
    }

    @Override
    public void close() {
        stopped = true;
        AudioTransport tp = activeTransport;
        if (tp != null) {
            try { tp.close(); } catch (Exception ignored) {}
        }
        Socket r = rawSocket;
        if (r != null) {
            try { r.close(); } catch (IOException ignored) {}
        }
        AudioOutputBackend b = activeBackend;
        if (b != null) {
            try { b.close(); } catch (Exception ignored) {}
        }
    }

    private static long us() {
        return SystemClock.elapsedRealtimeNanos() / 1000L;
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

    static long[] probe(DataInputStream in, DataOutputStream out) throws IOException {
        long best = Long.MAX_VALUE, offset = 0;
        for (int i = 0; i < 5; i++) {
            long a = us();
            out.writeByte(1);
            out.flush();
            long b = in.readLong(), c = in.readLong(), d = us();
            long rtt = d - a - (c - b);
            if (rtt < best) {
                best = rtt;
                offset = Wire.phoneOffset(a, b, c, d);
            }
        }
        return new long[]{offset, best};
    }

    private int resolveBuiltinSpeakerId() {
        if (!preferBuiltinSpeaker || audioManager == null) return 0;
        for (AudioDeviceInfo dev : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (dev.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                return dev.getId();
            }
        }
        return 0;
    }

    private AudioOutputBackend openBackend(int sampleRate, int frameMs) throws IOException {
        int speakerId = resolveBuiltinSpeakerId();
        boolean wantLowLat = enginePref != EnginePreference.AUDIOTRACK_COMPAT
                && operatingMode != OperatingMode.COMPATIBILITY
                && operatingMode != OperatingMode.MAXIMUM_STABILITY;
        int burstTarget = wantLowLat ? 2 : 4;

        boolean tryOboe = (enginePref == EnginePreference.AUTO || enginePref == EnginePreference.OBOE)
                && wantLowLat
                && OboeAudioBackend.isAvailable();

        if (tryOboe) {
            try {
                OboeAudioBackend oboe = new OboeAudioBackend();
                if (oboe.start(sampleRate, speakerId, true, true, burstTarget)) {
                    return oboe;
                }
                oboe.close();
            } catch (Throwable ignored) {
            }
        }

        AudioTrackBackend trackBackend = new AudioTrackBackend(audioManager);
        trackBackend.start(sampleRate, speakerId, wantLowLat, true, burstTarget);
        return trackBackend;
    }

    void run(String host, String ticket, int trimMs) throws Exception {
        controller.setRequestedDelayMs(trimMs);
        byte[] key = Base64.decode(ticket.trim(), Base64.URL_SAFE);
        if (key.length != 48) throw new IOException("Invalid pairing ticket");
        emitPhase("Connecting", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f, "", "");

        rawSocket = network == null ? new Socket() : network.getSocketFactory().createSocket();
        rawSocket.connect(new InetSocketAddress(host, 47832), 5000);
        rawSocket.setSoTimeout(6000);
        rawSocket.setTcpNoDelay(true);
        emitPhase("Authenticating", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f, "", "");

        boolean forceLegacy = operatingMode == OperatingMode.COMPATIBILITY
                || enginePref == EnginePreference.AUDIOTRACK_COMPAT;

        try (SSLSocket tls = (SSLSocket) pinned(Arrays.copyOf(key, 32)).createSocket(rawSocket, host, 47832, true)) {
            tls.startHandshake();
            BufferedInputStream rawBin = new BufferedInputStream(tls.getInputStream(), 16384);
            DataInputStream in = new DataInputStream(rawBin);
            DataOutputStream out = new DataOutputStream(tls.getOutputStream());

            out.writeBytes(forceLegacy ? "SL01" : "SL02");
            out.write(key, 32, 16);
            out.flush();
            if (in.readUnsignedShort() != 0x4f4b) throw new IOException("Pairing rejected");
            emitPhase("Synchronizing", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, controller.getTargetBufferMs(), 0, 0f, "", "");

            long[] clock = probe(in, out);
            controller.updateClockProbe(clock[0], clock[1]);
            double initialRttMs = clock[1] / 1000.0;

            AudioTransport transport;
            if (forceLegacy) {
                int rate = in.readInt();
                if (rate < 8000 || rate > 192000) throw new IOException("Bad sample rate");
                rawSocket.setSoTimeout(0);
                transport = new TcpAudioTransport(rawSocket, in, out, false, rate, 10,
                        AudioTransport.CODEC_PCM, initialRttMs, controller.getFilteredClockOffsetUs(),
                        false, 0.0, 0.0);
            } else {
                DatagramSocket preUdp = new DatagramSocket();
                if (network != null) network.bindSocket(preUdp);
                JSONObject caps = new JSONObject();
                caps.put("opus", OpusCodec.isAvailable());
                caps.put("udp", true);
                caps.put("udp_port", preUdp.getLocalPort());
                caps.put("op_mode", operatingMode.id);
                byte[] capBytes = caps.toString().getBytes(StandardCharsets.UTF_8);
                out.writeShort(capBytes.length);
                out.write(capBytes);
                out.flush();

                int cfgLen = in.readUnsignedShort();
                if (cfgLen <= 0 || cfgLen > 16384) throw new IOException("Bad SL02 config frame");
                byte[] cfgBytes = new byte[cfgLen];
                in.readFully(cfgBytes);
                JSONObject cfg = new JSONObject(new String(cfgBytes, StandardCharsets.UTF_8));

                int rate = cfg.getInt("rate");
                String tpStr = cfg.optString("transport", "tcp");
                String codecStr = cfg.optString("codec", "pcm");
                int frameMs = cfg.optInt("frame_ms", 10);
                boolean ctrlFront = cfg.optBoolean("controlled_front", false);
                String hostOpMode = cfg.optString("op_mode", "");
                if (!hostOpMode.isEmpty()) {
                    OperatingMode resolved = OperatingMode.fromId(hostOpMode);
                    this.operatingMode = resolved;
                    this.controller.setOperatingMode(resolved, ctrlFront);
                }
                int codecId = "opus".equalsIgnoreCase(codecStr) ? AudioTransport.CODEC_OPUS : AudioTransport.CODEC_PCM;

                if ("udp".equalsIgnoreCase(tpStr)) {
                    int udpPort = cfg.getInt("udp_port");
                    byte[] sid = Base64.decode(cfg.getString("session_id_b64"), Base64.DEFAULT);
                    byte[] ukey = Base64.decode(cfg.getString("udp_key_b64"), Base64.DEFAULT);
                    rawSocket.setSoTimeout(0);
                    BufferedReader ctrlIn = new BufferedReader(new InputStreamReader(tls.getInputStream(), StandardCharsets.UTF_8));
                    PrintWriter ctrlOut = new PrintWriter(new OutputStreamWriter(tls.getOutputStream(), StandardCharsets.UTF_8), true);
                    transport = new UdpAudioTransport(network, rawSocket, ctrlIn, ctrlOut, preUdp, host, udpPort,
                            sid, ukey, rate, frameMs, codecId, initialRttMs, controller.getFilteredClockOffsetUs(),
                            ctrlFront, 0.0, 0.0);
                } else {
                    preUdp.close();
                    rawSocket.setSoTimeout(0);
                    transport = new TcpAudioTransport(rawSocket, in, out, true, rate, frameMs, codecId,
                            initialRttMs, controller.getFilteredClockOffsetUs(), ctrlFront, 0.0, 0.0);
                }
            }
            streamTransport(transport, trimMs);
        } finally {
            close();
        }
    }

    void streamTransport(AudioTransport transport, int trimMs) throws Exception {
        this.activeTransport = transport;
        controller.setRequestedDelayMs(trimMs);
        controller.setControlledFrontMode(transport.isControlledFrontActive());
        int rate = transport.getSampleRate();
        int frameMs = transport.getFrameMs();
        int codecId = transport.getCodecId();

        AudioOutputBackend backend = openBackend(rate, frameMs);
        this.activeBackend = backend;
        backend.setRingTargets(controller.getTargetBufferMs(), controller.getMaxAllowedBufferMs());
        backend.setPlaybackRateAndGain(1.0, liveMuted ? 0f : liveVolume);

        status.show("Paired · " + rate + " Hz · " + transport.getTransportLabel() + " · " + backend.getBackendSummary());

        OpusCodec opus = (codecId == AudioTransport.CODEC_OPUS && OpusCodec.isAvailable())
                ? new OpusCodec(rate, 1)
                : null;
        int frameSamples = Math.max(40, (rate * frameMs) / 1000);
        short[] decodedPcm = new short[Math.max(960, frameSamples * 2)];
        AudioTransport.Packet pkt = new AudioTransport.Packet();
        pkt.data = new byte[Math.max(4096, (rate / 10) * 2)];

        try {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
            } catch (Exception ignored) {
            }

            long startTimeMs = SystemClock.elapsedRealtime();
            long previousArrival = 0;
            long previousTarget = 0;
            double jitterUs = 0;
            long lastSeq = -1;
            long lastStatEmitMs = startTimeMs;
            long lastReportMs = startTimeMs;
            long lastExcessReanchorMs = startTimeMs;
            long rxFrames = 0;

            while (!stopped && transport.readNext(pkt)) {
                if (transport.hasUpdatedClockProbe()) {
                    controller.updateClockProbe(transport.getClockOffsetUs(), Math.round(transport.getRttMs() * 1000.0));
                }
                if (pkt.controlProbeMarker) {
                    continue;
                }
                controller.setControlledFrontMode(transport.isControlledFrontActive());

                if (previousArrival != 0) {
                    long expectedSpacing = pkt.targetUs - previousTarget;
                    if (expectedSpacing > 0 && expectedSpacing < 100_000L) {
                        long var = Math.abs((pkt.arrivalUs - previousArrival) - expectedSpacing);
                        jitterUs += (Math.min(var, 60_000L) - jitterUs) / 16.0;
                    }
                }
                previousArrival = pkt.arrivalUs;
                previousTarget = pkt.targetUs;

                // Opus PLC for 1..3 lost packets
                if (opus != null && pkt.codec == AudioTransport.CODEC_OPUS && lastSeq >= 0 && pkt.seq > lastSeq + 1) {
                    long missed = Math.min(3L, pkt.seq - lastSeq - 1);
                    for (long m = 0; m < missed; m++) {
                        int nPlc = opus.decodePlc(decodedPcm, frameSamples);
                        if (nPlc > 0) backend.writePcm16Shorts(decodedPcm, nPlc);
                    }
                }
                if (pkt.seq > lastSeq) lastSeq = pkt.seq;

                int samplesWritten;
                float rms;
                if (pkt.codec == AudioTransport.CODEC_OPUS && opus != null) {
                    int nDec = opus.decode(pkt.data, pkt.length, decodedPcm, frameSamples, false);
                    samplesWritten = nDec > 0 ? nDec : 0;
                    if (samplesWritten > 0) backend.writePcm16Shorts(decodedPcm, samplesWritten);
                    rms = computeRmsShorts(decodedPcm, samplesWritten);
                } else {
                    samplesWritten = pkt.length / 2;
                    backend.writePcm16Bytes(pkt.data, pkt.length);
                    rms = computeRmsBytes(pkt.data, pkt.length);
                }
                rxFrames++;

                long nowMs = SystemClock.elapsedRealtime();
                int und = backend.getUnderruns();
                controller.setHostAutoDelayMs(transport.getHostRearDelayMs());
                controller.recordNetworkTiming(jitterUs / 1000.0, und, nowMs);

                if (rxFrames == 30 && backend.getRingOccupancyMs() > controller.getDesiredTargetBufferMs() + 15.0) {
                    backend.requestReanchor();
                    lastExcessReanchorMs = nowMs;
                } else if (!controller.isAdjusting() && nowMs - lastExcessReanchorMs >= 2500
                        && backend.getRingOccupancyMs() > controller.getDesiredTargetBufferMs() + 35.0) {
                    backend.requestReanchor();
                    lastExcessReanchorMs = nowMs;
                }

                if (controller.consumePendingReanchor()) {
                    backend.requestReanchor();
                }

                double ratio = controller.tick(backend.getRingOccupancyMs(), frameMs);
                backend.setRingTargets(controller.getDesiredTargetBufferMs(), controller.getMaxAllowedBufferMs());
                backend.setPlaybackRateAndGain(ratio, liveMuted ? 0f : liveVolume);

                if (nowMs - lastStatEmitMs >= 100) {
                    lastStatEmitMs = nowMs;
                    double elapsedMin = Math.max(1.0 / 60.0, (nowMs - startTimeMs) / 60000.0);
                    double undPerMin = und / elapsedMin;
                    String phase = controller.isAdjusting()
                            ? "Adjusting synchronization"
                            : (backend.isPrebuffering() ? "Prebuffering" : "Playing");
                    emitPhase(phase, rate, transport.getRttMs(), controller.getFilteredClockOffsetUs(),
                            (int) Math.round(controller.getSmoothedJitterMs()), rxFrames, und, undPerMin,
                            backend.getOverflows() / Math.max(1, frameSamples), backend.getConcealedFrames(),
                            (int) Math.round(backend.getRingOccupancyMs()), controller.getTargetBufferMs(),
                            backend.getBufferSizeMs(), rms,
                            transport.getTransportLabel(), backend.getBackendSummary());
                }

                if (nowMs - lastReportMs >= 500) {
                    lastReportMs = nowMs;
                    transport.requestAsyncClockProbe();
                    transport.sendLatencyReport(
                            backend.getHardwareLatencyMs(),
                            backend.getRingOccupancyMs(),
                            controller.getBaselineBufferMs(),
                            und,
                            (int) Math.round(controller.getSmoothedJitterMs()),
                            transport.getRttMs(),
                            backend.getBackendSummary());
                }
            }
        } finally {
            if (opus != null) {
                try { opus.close(); } catch (Exception ignored) {}
            }
            activeBackend = null;
            activeTransport = null;
            try { backend.close(); } catch (Exception ignored) {}
            try { transport.close(); } catch (Exception ignored) {}
        }
    }

    private void emitPhase(String phase, int rate, double rttMs, long offsetUs, int jitterMs,
                           long frames, int underruns, double undPerMin, long overflows,
                           long concealed, int occMs, int targetMs, int trackBufMs, float rms,
                           String tpLabel, String backendLabel) {
        if (telemetry == null) return;
        AudioTransport tp = activeTransport;
        AudioOutputBackend bk = activeBackend;
        double hwLat = bk != null ? bk.getHardwareLatencyMs() : trackBufMs;
        double codecMs = (tp != null && tp.getCodecId() == AudioTransport.CODEC_OPUS) ? 2.5 : 0.0;
        double estTotal = (rttMs * 0.5) + codecMs + occMs + hwLat;
        telemetry.onTelemetry(new Stats(
                phase, rate, rttMs, offsetUs, jitterMs, frames,
                tp != null ? (int) tp.getLateDrops() : 0,
                underruns, undPerMin, overflows, concealed, occMs, targetMs, trackBufMs,
                controller.getDriftPpm(), controller.getPlaybackRate(),
                controller.getRequestedDelayMs(), controller.getEffectiveDelayMs(),
                controller.isAdjusting(), controller.isClamped(),
                controller.getProfile().label, rms,
                tpLabel.isEmpty() && tp != null ? tp.getTransportLabel() : tpLabel,
                backendLabel.isEmpty() && bk != null ? bk.getBackendSummary() : backendLabel,
                operatingMode.label,
                hwLat,
                estTotal,
                tp != null && tp.isControlledFrontActive(),
                tp != null ? tp.getFrontHwLatencyMs() : 0.0,
                tp != null ? tp.getFrontDelayMs() : 0.0,
                tp != null ? tp.getLostPackets() : 0L,
                tp != null ? tp.getOutOfOrderPackets() : 0L));
    }

    private static float computeRmsShorts(short[] samples, int count) {
        if (count <= 0) return 0f;
        long sumSq = 0;
        for (int i = 0; i < count; i++) {
            int s = samples[i];
            sumSq += (long) s * s;
        }
        return (float) Math.min(1.0, Math.sqrt((double) sumSq / count) / 32768.0);
    }

    private static float computeRmsBytes(byte[] pcm, int len) {
        int count = len / 2;
        if (count <= 0) return 0f;
        long sumSq = 0;
        for (int i = 0; i < count; i++) {
            short s = (short) ((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8));
            sumSq += (long) s * s;
        }
        return (float) Math.min(1.0, Math.sqrt((double) sumSq / count) / 32768.0);
    }
}

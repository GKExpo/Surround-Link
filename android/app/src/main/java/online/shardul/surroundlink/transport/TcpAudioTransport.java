package online.shardul.surroundlink.transport;

import android.os.SystemClock;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import online.shardul.surroundlink.Wire;

/**
 * TLS TCP audio transport supporting both legacy SL01 and negotiated SL02 framing.
 */
public final class TcpAudioTransport implements AudioTransport {
    private final Socket rawSocket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final boolean sl02;
    private final int sampleRate;
    private final int frameMs;
    private final int defaultCodec;
    private final boolean controlledFront;
    private final double frontHwMs;
    private final double frontDelayMs;

    private int expectedSeq;
    private volatile double rttMs;
    private volatile long clockOffsetUs;
    private volatile boolean clockDirty;

    public TcpAudioTransport(Socket rawSocket, DataInputStream in, DataOutputStream out,
                             boolean sl02, int sampleRate, int frameMs, int defaultCodec,
                             double initialRttMs, long initialOffsetUs,
                             boolean controlledFront, double frontHwMs, double frontDelayMs) {
        this.rawSocket = rawSocket;
        this.in = in;
        this.out = out;
        this.sl02 = sl02;
        this.sampleRate = sampleRate;
        this.frameMs = frameMs;
        this.defaultCodec = defaultCodec;
        this.rttMs = initialRttMs;
        this.clockOffsetUs = initialOffsetUs;
        this.clockDirty = true;
        this.controlledFront = controlledFront;
        this.frontHwMs = frontHwMs;
        this.frontDelayMs = frontDelayMs;
    }

    private static long us() {
        return SystemClock.elapsedRealtimeNanos() / 1000L;
    }

    @Override
    public boolean readNext(Packet p) throws IOException {
        if (!sl02) {
            Wire w = Wire.read(in, expectedSeq, p.data.length);
            if (w == null) return false;
            if (w.size == 0) {
                runBlockingProbe();
                p.controlProbeMarker = true;
                return true;
            }
            expectedSeq++;
            in.readFully(p.data, 0, w.size);
            p.controlProbeMarker = false;
            p.seq = Integer.toUnsignedLong(w.sequence);
            p.targetUs = w.target;
            p.codec = defaultCodec;
            p.flags = 0;
            p.length = w.size;
            p.arrivalUs = us();
            return true;
        }

        int seq;
        try {
            seq = in.readInt();
        } catch (IOException e) {
            return false;
        }
        long target = in.readLong();
        int size = in.readUnsignedShort();
        int codec = in.readUnsignedByte();
        if (size == 0) {
            runBlockingProbe();
            p.controlProbeMarker = true;
            return true;
        }
        if (seq != expectedSeq || size > p.data.length) {
            throw new IOException("Corrupt SL02 TCP audio header");
        }
        expectedSeq++;
        in.readFully(p.data, 0, size);
        p.controlProbeMarker = false;
        p.seq = Integer.toUnsignedLong(seq);
        p.targetUs = target;
        p.codec = codec;
        p.flags = 0;
        p.length = size;
        p.arrivalUs = us();
        return true;
    }

    private void runBlockingProbe() throws IOException {
        long best = Long.MAX_VALUE;
        long offset = 0;
        for (int i = 0; i < 5; i++) {
            long a = us();
            out.writeByte(1);
            out.flush();
            long b = in.readLong();
            long c = in.readLong();
            long d = us();
            long rtt = d - a - (c - b);
            if (rtt < best) {
                best = rtt;
                offset = Wire.phoneOffset(a, b, c, d);
            }
        }
        rttMs = best / 1000.0;
        clockOffsetUs = offset;
        clockDirty = true;
    }

    @Override
    public void sendLatencyReport(double hwLatencyMs, double ringOccMs, int ringTargetMs, int underruns, int jitterMs, double rttMs, String backendSummary) {
        // SL01/SL02 TCP transport is streaming-only on the socket to avoid mixing control lines mid-stream.
    }

    @Override
    public void requestAsyncClockProbe() {
    }

    @Override public int getSampleRate() { return sampleRate; }
    @Override public int getFrameMs() { return frameMs; }
    @Override public int getCodecId() { return defaultCodec; }
    @Override public double getRttMs() { return rttMs; }
    @Override public long getClockOffsetUs() { return clockOffsetUs; }
    @Override public boolean hasUpdatedClockProbe() {
        boolean d = clockDirty;
        clockDirty = false;
        return d;
    }
    @Override public long getLostPackets() { return 0; }
    @Override public long getOutOfOrderPackets() { return 0; }
    @Override public long getLateDrops() { return 0; }
    @Override public boolean isControlledFrontActive() { return controlledFront; }
    @Override public double getFrontHwLatencyMs() { return frontHwMs; }
    @Override public double getFrontDelayMs() { return frontDelayMs; }
    @Override public String getTransportLabel() {
        String c = defaultCodec == CODEC_OPUS ? "Opus" : "PCM16";
        return "TLS TCP (" + (sl02 ? "SL02 " : "SL01 ") + c + ")";
    }

    @Override
    public void close() {
        try {
            rawSocket.close();
        } catch (IOException ignored) {
        }
    }
}

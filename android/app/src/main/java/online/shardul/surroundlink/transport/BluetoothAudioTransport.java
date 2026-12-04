package online.shardul.surroundlink.transport;

import android.bluetooth.BluetoothSocket;
import android.os.SystemClock;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import online.shardul.surroundlink.Wire;

/**
 * Authenticated, AES-256-GCM encrypted Bluetooth Classic RFCOMM audio transport (SLB1).
 */
public final class BluetoothAudioTransport implements AudioTransport {
    private static final int HEADER_BYTES = 23; // type(1)+codec(1)+sid(8)+seq(4)+target(8)+flags(1)
    private static final int TYPE_AUDIO = 0;
    private static final int TYPE_CONTROL = 1;
    private static final int TYPE_PROBE = 2;
    private static final int TYPE_PONG = 3;

    private final BluetoothSocket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final byte[] sessionId;
    private final SecretKeySpec keySpec;
    private final Cipher decCipher;
    private final Cipher encCipher;
    private final Object txLock = new Object();
    private final byte[] rxFrameBuf = new byte[4096];
    private final byte[] nonceDec = new byte[12];
    private final byte[] nonceEnc = new byte[12];
    private final ReplayWindow replayWindow = new ReplayWindow();
    private final AtomicInteger txSeq = new AtomicInteger(1);

    private final int sampleRate;
    private final int frameMs;
    private final int codecId;
    private volatile boolean closed;
    private volatile double rttMs;
    private volatile long clockOffsetUs;
    private volatile boolean clockDirty;
    private volatile long lateDrops;
    private volatile boolean controlledFront;
    private volatile double frontHwMs;
    private volatile double frontDelayMs;
    private volatile int hostRearDelayMs;

    public BluetoothAudioTransport(BluetoothSocket socket, byte[] aesKey, byte[] sessionId,
                                   int sampleRate, int frameMs, int codecId) throws Exception {
        this.socket = socket;
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 16384));
        this.out = new DataOutputStream(socket.getOutputStream());
        this.sessionId = Arrays.copyOf(sessionId, 8);
        this.keySpec = new SecretKeySpec(aesKey, "AES");
        this.decCipher = Cipher.getInstance("AES/GCM/NoPadding");
        this.encCipher = Cipher.getInstance("AES/GCM/NoPadding");
        this.sampleRate = sampleRate;
        this.frameMs = frameMs;
        this.codecId = codecId;
    }

    private static long us() {
        return SystemClock.elapsedRealtimeNanos() / 1000L;
    }

    private void sendEncrypted(int msgType, int seq, byte[] payload) {
        if (closed) return;
        synchronized (txLock) {
            try {
                ByteBuffer hdr = ByteBuffer.allocate(HEADER_BYTES);
                hdr.put((byte) msgType);
                hdr.put((byte) 0);
                hdr.put(sessionId);
                hdr.putInt(seq);
                hdr.putLong(0L);
                hdr.put((byte) 0);
                byte[] aad = hdr.array();

                System.arraycopy(sessionId, 0, nonceEnc, 0, 8);
                nonceEnc[8] = (byte) (seq >>> 24);
                nonceEnc[9] = (byte) (seq >>> 16);
                nonceEnc[10] = (byte) (seq >>> 8);
                nonceEnc[11] = (byte) seq;

                encCipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(128, nonceEnc));
                encCipher.updateAAD(aad);
                byte[] sealed = encCipher.doFinal(payload);

                int total = aad.length + sealed.length;
                out.writeShort(total);
                out.write(aad);
                out.write(sealed);
                out.flush();
            } catch (Exception ignored) {
                close();
            }
        }
    }

    @Override
    public boolean readNext(Packet outPkt) throws Exception {
        while (!closed) {
            int frameLen;
            try {
                frameLen = in.readUnsignedShort();
            } catch (IOException e) {
                return false;
            }
            if (frameLen < HEADER_BYTES + 16 || frameLen > rxFrameBuf.length) {
                throw new IOException("Invalid SLB1 frame size: " + frameLen);
            }
            in.readFully(rxFrameBuf, 0, frameLen);

            int msgType = rxFrameBuf[0] & 0xFF;
            int codec = rxFrameBuf[1] & 0xFF;
            boolean sidMatch = true;
            for (int i = 0; i < 8; i++) {
                if (rxFrameBuf[2 + i] != sessionId[i]) {
                    sidMatch = false;
                    break;
                }
            }
            if (!sidMatch) {
                lateDrops++;
                continue;
            }
            ByteBuffer hdr = ByteBuffer.wrap(rxFrameBuf, 0, HEADER_BYTES);
            hdr.position(10);
            long seq = Integer.toUnsignedLong(hdr.getInt());
            long targetUs = hdr.getLong();
            int flags = hdr.get() & 0xFF;

            System.arraycopy(sessionId, 0, nonceDec, 0, 8);
            nonceDec[8] = (byte) (seq >>> 24);
            nonceDec[9] = (byte) (seq >>> 16);
            nonceDec[10] = (byte) (seq >>> 8);
            nonceDec[11] = (byte) seq;

            decCipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, nonceDec));
            decCipher.updateAAD(rxFrameBuf, 0, HEADER_BYTES);
            int ptLen = decCipher.doFinal(rxFrameBuf, HEADER_BYTES, frameLen - HEADER_BYTES, outPkt.data, 0);

            if (msgType == TYPE_AUDIO) {
                if (replayWindow.accept(seq) == ReplayWindow.REJECT_REPLAY_OR_TOO_OLD) {
                    lateDrops++;
                    continue;
                }
                outPkt.controlProbeMarker = false;
                outPkt.seq = seq;
                outPkt.targetUs = targetUs;
                outPkt.codec = codec;
                outPkt.flags = flags;
                outPkt.length = ptLen;
                outPkt.arrivalUs = us();
                return true;
            } else if (msgType == TYPE_PONG) {
                String line = new String(outPkt.data, 0, ptLen, StandardCharsets.UTF_8).trim();
                String[] p = line.split(" ");
                if (p.length >= 5) {
                    long d = us();
                    long a = Long.parseLong(p[2]);
                    long b = Long.parseLong(p[3]);
                    long c = Long.parseLong(p[4]);
                    long rtt = d - a - (c - b);
                    if (rtt > 0 && rtt < 250_000L) {
                        rttMs = rtt / 1000.0;
                        clockOffsetUs = Wire.phoneOffset(a, b, c, d);
                        clockDirty = true;
                    }
                }
            } else if (msgType == TYPE_CONTROL) {
                String line = new String(outPkt.data, 0, ptLen, StandardCharsets.UTF_8).trim();
                if (line.startsWith("SYNC_STATE ")) {
                    for (String tok : line.split(" ")) {
                        int eq = tok.indexOf('=');
                        if (eq > 0) {
                            String k = tok.substring(0, eq);
                            String v = tok.substring(eq + 1);
                            if ("controlled".equals(k)) controlledFront = "1".equals(v);
                            else if ("front_hw".equals(k)) frontHwMs = Double.parseDouble(v);
                            else if ("front_delay".equals(k)) frontDelayMs = Double.parseDouble(v);
                            else if ("rear_delay".equals(k)) hostRearDelayMs = Math.max(0, Math.min(500, (int) Math.round(Double.parseDouble(v))));
                        }
                    }
                } else if ("BYE".equals(line)) {
                    close();
                    return false;
                }
            }
        }
        return false;
    }

    @Override
    public void sendLatencyReport(double hwLatencyMs, double ringOccMs, int ringTargetMs, int underruns, int jitterMs, double rttMs, String backendSummary) {
        String msg = String.format(Locale.US,
                "LATENCY_REPORT hw_ms=%.2f ring_occ_ms=%.1f ring_target_ms=%d underruns=%d jitter_ms=%d rtt_ms=%.2f lost=%d ooo=%d",
                hwLatencyMs, ringOccMs, ringTargetMs, underruns, jitterMs, rttMs,
                replayWindow.getLostCount(), replayWindow.getOutOfOrderCount());
        int seq = 0x40000000 | (txSeq.getAndIncrement() & 0x3FFFFFFF);
        sendEncrypted(TYPE_CONTROL, seq, msg.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void requestAsyncClockProbe() {
        int id = txSeq.getAndIncrement() & 0x3FFFFFFF;
        String msg = "PROBE " + id + " " + us();
        sendEncrypted(TYPE_PROBE, 0x40000000 | id, msg.getBytes(StandardCharsets.UTF_8));
    }

    @Override public int getSampleRate() { return sampleRate; }
    @Override public int getFrameMs() { return frameMs; }
    @Override public int getCodecId() { return codecId; }
    @Override public double getRttMs() { return rttMs; }
    @Override public long getClockOffsetUs() { return clockOffsetUs; }
    @Override public boolean hasUpdatedClockProbe() {
        boolean d = clockDirty;
        clockDirty = false;
        return d;
    }
    @Override public long getLostPackets() { return replayWindow.getLostCount(); }
    @Override public long getOutOfOrderPackets() { return replayWindow.getOutOfOrderCount(); }
    @Override public long getLateDrops() { return lateDrops + replayWindow.getReplayDrops(); }
    @Override public boolean isControlledFrontActive() { return controlledFront; }
    @Override public double getFrontHwLatencyMs() { return frontHwMs; }
    @Override public double getFrontDelayMs() { return frontDelayMs; }
    @Override public int getHostRearDelayMs() { return hostRearDelayMs; }
    @Override public String getTransportLabel() {
        return "Bluetooth RFCOMM (" + (codecId == CODEC_OPUS ? "Opus" : "PCM16") + " · " + frameMs + " ms)";
    }

    @Override
    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}

package online.shardul.surroundlink.transport;

import android.net.Network;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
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
 * Encrypted AES-256-GCM UDP audio transport (SLU1) paired with a reliable TLS TCP control channel.
 */
public final class UdpAudioTransport implements AudioTransport {
    private static final int HEADER_BYTES = 26; // SLU1 (4) + sid (8) + seq (4) + target (8) + codec (1) + flags (1)
    private static final byte[] MAGIC = new byte[]{'S', 'L', 'U', '1'};

    private final Socket tlsRawSocket;
    private final DatagramSocket udpSock;
    private final InetAddress hostAddr;
    private final int udpPort;
    private final byte[] sessionId;
    private final SecretKeySpec keySpec;
    private final Cipher gcmCipher;
    private final byte[] rxPacketBuf = new byte[2048];
    private final byte[] nonceBuf = new byte[12];
    private final ReplayWindow replayWindow = new ReplayWindow();

    private final PrintWriter ctrlOut;
    private final Thread ctrlRxThread;
    private final AtomicInteger probeCounter = new AtomicInteger(1);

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

    public UdpAudioTransport(Network network, Socket tlsRawSocket, BufferedReader ctrlIn, PrintWriter ctrlOut,
                             DatagramSocket boundSock, String host, int udpPort, byte[] sessionId, byte[] udpKey,
                             int sampleRate, int frameMs, int codecId,
                             double initialRttMs, long initialOffsetUs,
                             boolean controlledFront, double frontHwMs, double frontDelayMs) throws Exception {
        this.tlsRawSocket = tlsRawSocket;
        this.ctrlOut = ctrlOut;
        this.hostAddr = InetAddress.getByName(host);
        this.udpPort = udpPort;
        this.sessionId = Arrays.copyOf(sessionId, 8);
        this.keySpec = new SecretKeySpec(udpKey, "AES");
        this.gcmCipher = Cipher.getInstance("AES/GCM/NoPadding");
        this.sampleRate = sampleRate;
        this.frameMs = frameMs;
        this.codecId = codecId;
        this.rttMs = initialRttMs;
        this.clockOffsetUs = initialOffsetUs;
        this.clockDirty = true;
        this.controlledFront = controlledFront;
        this.frontHwMs = frontHwMs;
        this.frontDelayMs = frontDelayMs;

        this.udpSock = boundSock != null ? boundSock : new DatagramSocket();
        if (network != null && boundSock == null) {
            network.bindSocket(this.udpSock);
        }
        this.udpSock.setReceiveBufferSize(131072);
        this.udpSock.setSoTimeout(3000);

        punchUdp();

        this.ctrlRxThread = new Thread(() -> runControlReader(ctrlIn), "surround-udp-ctrl");
        this.ctrlRxThread.start();
    }

    private void punchUdp() throws IOException {
        byte[] hello = new byte[12];
        hello[0] = 'S'; hello[1] = 'L'; hello[2] = 'U'; hello[3] = 'H';
        System.arraycopy(sessionId, 0, hello, 4, 8);
        byte[] ack = new byte[16];
        DatagramPacket rx = new DatagramPacket(ack, ack.length);
        int oldTimeout = udpSock.getSoTimeout();
        udpSock.setSoTimeout(150);
        try {
            for (int attempt = 0; attempt < 15; attempt++) {
                udpSock.send(new DatagramPacket(hello, hello.length, hostAddr, udpPort));
                try {
                    udpSock.receive(rx);
                    if (rx.getLength() >= 12 && ack[0] == 'S' && ack[1] == 'L' && ack[2] == 'U' && ack[3] == 'A') {
                        return;
                    }
                } catch (IOException ignored) {
                }
            }
            throw new IOException("UDP audio path handshake timed out on port " + udpPort);
        } finally {
            udpSock.setSoTimeout(oldTimeout);
        }
    }

    private static long us() {
        return SystemClock.elapsedRealtimeNanos() / 1000L;
    }

    private void runControlReader(BufferedReader ctrlIn) {
        try {
            String line;
            while (!closed && (line = ctrlIn.readLine()) != null) {
                if (line.startsWith("PONG ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 5) {
                        long d = us();
                        long a = Long.parseLong(p[2]);
                        long b = Long.parseLong(p[3]);
                        long c = Long.parseLong(p[4]);
                        long rtt = d - a - (c - b);
                        if (rtt > 0 && rtt < 100_000L) {
                            rttMs = rtt / 1000.0;
                            clockOffsetUs = Wire.phoneOffset(a, b, c, d);
                            clockDirty = true;
                        }
                    }
                } else if (line.startsWith("SYNC_STATE ")) {
                    // Format: SYNC_STATE controlled=<0|1> front_hw=<ms> front_delay=<ms>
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
                } else if ("BYE".equals(line.trim())) {
                    close();
                    break;
                }
            }
        } catch (Exception ignored) {
        }
        close();
    }

    @Override
    public boolean readNext(Packet out) throws Exception {
        DatagramPacket dp = new DatagramPacket(rxPacketBuf, rxPacketBuf.length);
        while (!closed) {
            try {
                udpSock.receive(dp);
            } catch (IOException e) {
                if (closed) return false;
                throw e;
            }
            int len = dp.getLength();
            if (len < HEADER_BYTES + 16) continue;
            if (rxPacketBuf[0] != MAGIC[0] || rxPacketBuf[1] != MAGIC[1]
                    || rxPacketBuf[2] != MAGIC[2] || rxPacketBuf[3] != MAGIC[3]) {
                continue;
            }
            boolean sidOk = true;
            for (int i = 0; i < 8; i++) {
                if (rxPacketBuf[4 + i] != sessionId[i]) {
                    sidOk = false;
                    break;
                }
            }
            if (!sidOk) continue;

            ByteBuffer hdr = ByteBuffer.wrap(rxPacketBuf, 0, HEADER_BYTES);
            hdr.position(12);
            long seq = Integer.toUnsignedLong(hdr.getInt());
            long targetUs = hdr.getLong();
            int codec = hdr.get() & 0xFF;
            int flags = hdr.get() & 0xFF;

            int verdict = replayWindow.accept(seq);
            if (verdict == ReplayWindow.REJECT_REPLAY_OR_TOO_OLD) {
                lateDrops++;
                continue;
            }

            System.arraycopy(sessionId, 0, nonceBuf, 0, 8);
            nonceBuf[8] = (byte) (seq >>> 24);
            nonceBuf[9] = (byte) (seq >>> 16);
            nonceBuf[10] = (byte) (seq >>> 8);
            nonceBuf[11] = (byte) seq;

            try {
                gcmCipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, nonceBuf));
                gcmCipher.updateAAD(rxPacketBuf, 0, HEADER_BYTES);
                int ptLen = gcmCipher.doFinal(rxPacketBuf, HEADER_BYTES, len - HEADER_BYTES, out.data, 0);
                out.controlProbeMarker = false;
                out.seq = seq;
                out.targetUs = targetUs;
                out.codec = codec;
                out.flags = flags;
                out.length = ptLen;
                out.arrivalUs = us();
                return true;
            } catch (Exception authFailure) {
                lateDrops++;
            }
        }
        return false;
    }

    @Override
    public void sendLatencyReport(double hwLatencyMs, double ringOccMs, int ringTargetMs, int underruns, int jitterMs, double rttMs, String backendSummary) {
        if (closed) return;
        synchronized (ctrlOut) {
            ctrlOut.printf(Locale.US,
                    "LATENCY_REPORT hw_ms=%.2f ring_occ_ms=%.1f ring_target_ms=%d underruns=%d jitter_ms=%d rtt_ms=%.2f lost=%d ooo=%d%n",
                    hwLatencyMs, ringOccMs, ringTargetMs, underruns, jitterMs, rttMs,
                    replayWindow.getLostCount(), replayWindow.getOutOfOrderCount());
            ctrlOut.flush();
        }
    }

    @Override
    public void requestAsyncClockProbe() {
        if (closed) return;
        int id = probeCounter.getAndIncrement();
        long t1 = us();
        synchronized (ctrlOut) {
            ctrlOut.println("PROBE " + id + " " + t1);
            ctrlOut.flush();
        }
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
        return "UDP AES-GCM (" + (codecId == CODEC_OPUS ? "Opus" : "PCM16") + " · " + frameMs + " ms)";
    }

    @Override
    public void close() {
        closed = true;
        try { udpSock.close(); } catch (Exception ignored) {}
        try { tlsRawSocket.close(); } catch (Exception ignored) {}
    }
}

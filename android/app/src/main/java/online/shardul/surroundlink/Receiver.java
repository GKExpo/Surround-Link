package online.shardul.surroundlink;

import android.media.*;
import android.net.Network;
import android.os.SystemClock;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import javax.net.ssl.*;

final class Receiver implements AutoCloseable {
    interface Status { void show(String message); }
    private final Socket raw;
    private final Network network;
    private final Status status;
    private volatile boolean stopped;

    Receiver(Network network, Status status) throws IOException {
        this.network = network;
        this.status = status;
        raw = network == null ? new Socket() : network.getSocketFactory().createSocket();
    }

    public void close() {
        stopped = true;
        try { raw.close(); } catch (IOException ignored) { }
    }

    private static long us() { return SystemClock.elapsedRealtimeNanos() / 1000; }

    static SSLSocketFactory pinned(byte[] pin) throws GeneralSecurityException {
        X509TrustManager trust = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                throw new CertificateException("Server role only");
            }
            public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                try {
                    if (chain.length == 0 || !MessageDigest.isEqual(pin,
                            MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded())))
                        throw new CertificateException("Host does not match pairing ticket");
                } catch (NoSuchAlgorithmException e) { throw new CertificateException(e); }
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{trust}, null);
        return ctx.getSocketFactory();
    }

    void run(String host, String ticket, int trimMs) throws Exception {
        byte[] key = Base64.decode(ticket.trim(), Base64.URL_SAFE);
        if (key.length != 48) throw new IOException("Invalid pairing ticket");
        raw.connect(new InetSocketAddress(host, 47832), 5000);
        raw.setSoTimeout(6000);
        raw.setTcpNoDelay(true);
        try (SSLSocket tls = (SSLSocket)pinned(Arrays.copyOf(key, 32)).createSocket(raw, host, 47832, true)) {
            tls.startHandshake();
            DataInputStream in = new DataInputStream(new BufferedInputStream(tls.getInputStream(), 8192));
            DataOutputStream out = new DataOutputStream(tls.getOutputStream());
            out.writeBytes("SL01");
            out.write(key, 32, 16);
            if (in.readUnsignedShort() != 0x4f4b) throw new IOException("Pairing rejected");
            long[] clock = probe(in, out);
            int rate = in.readInt();
            if (rate < 8000 || rate > 192000) throw new IOException("Bad sample rate");
            status.show("Paired · " + rate + " Hz · clock probe RTT " + clock[1] / 1000.0 + " ms");
            raw.setSoTimeout(0);
            play(in, out, rate, clock[0], trimMs);
        } finally { close(); }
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

    private void play(DataInputStream in, DataOutputStream out, int rate, long offset, int trimMs) throws IOException {
        int channel = AudioFormat.CHANNEL_OUT_MONO, encoding = AudioFormat.ENCODING_PCM_16BIT;
        int min = AudioTrack.getMinBufferSize(rate, channel, encoding);
        if (min <= 0) throw new IOException("AudioTrack cannot play this sample rate");
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(channel).setEncoding(encoding).build())
                .setBufferSizeInBytes(Math.max(min, rate / 5)).setTransferMode(AudioTrack.MODE_STREAM).build();
        long written = 0, previousArrival = 0, previousTarget = 0;
        int expected = 0, discarded = 0;
        double jitter = 0;
        long lastSync = us();
        byte[] pcm = new byte[rate / 50 + 2];
        try {
            track.play();
            while (!stopped) {
                Wire packet = Wire.read(in, expected, pcm.length);
                if (packet == null) {
                    long deadline = us() + 500000;
                    while (!stopped && us() < deadline && Integer.toUnsignedLong(track.getPlaybackHeadPosition()) < written)
                        LockSupport.parkNanos(2000000);
                    return;
                }
                int seq = packet.sequence;
                long target = packet.target + offset + trimMs * 1000L;
                int size = packet.size;
                if (size == 0) {
                    long[] clock = probe(in, out);
                    long syncTime = us();
                    if (clock[1] < 30000) {
                        double skew = (double)(clock[0] - offset) / Math.max(1, syncTime - lastSync);
                        float speed = (float)(1 - Math.max(-0.002, Math.min(0.002, skew)));
                        track.setPlaybackParams(track.getPlaybackParams().setSpeed(speed));
                        offset = clock[0];
                        lastSync = syncTime;
                    }
                    continue;
                }
                expected++;
                in.readFully(pcm, 0, size);
                long arrival = us();
                if (previousArrival != 0) {
                    long variation = Math.abs((arrival - previousArrival) - (target - previousTarget));
                    jitter += (Math.min(variation, 50000) - jitter) / 16;
                }
                previousArrival = arrival;
                previousTarget = target;
                target += Math.min(40000, (long)(2 * jitter));
                long queued = Math.max(0, written - Integer.toUnsignedLong(track.getPlaybackHeadPosition()));
                long wait = target - arrival - queued * 1000000 / rate;
                if (wait > 1000000) throw new IOException("Invalid presentation time");
                if (wait < -100000) { discarded++; continue; }
                while (wait > 0 && !stopped) {
                    LockSupport.parkNanos(Math.min(wait, 10000) * 1000);
                    wait = target - us() - queued * 1000000 / rate;
                }
                int pos = 0;
                while (pos < size && !stopped) {
                    int n = track.write(pcm, pos, size - pos, AudioTrack.WRITE_BLOCKING);
                    if (n <= 0) throw new IOException("AudioTrack write failed: " + n);
                    pos += n;
                }
                written += pos / 2;
                if (seq % 100 == 0)
                    status.show("Playing · frame " + Integer.toUnsignedLong(seq) + " · jitter " +
                            Math.round(jitter / 1000) + " ms · late drops " + discarded +
                            " · underruns " + track.getUnderrunCount());
            }
        } finally { track.pause(); track.flush(); track.release(); }
    }
}

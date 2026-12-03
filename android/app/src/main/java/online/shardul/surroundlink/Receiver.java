package online.shardul.surroundlink;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Network;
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

    interface TelemetryListener {
        void onTelemetry(String phase, int rate, double rttMs, long offsetUs, int jitterMs,
                         long frames, int lateDrops, int underruns, float rmsLevel);
    }

    private final Socket raw;
    private final Status status;
    private final TelemetryListener telemetry;
    private volatile boolean stopped;
    private volatile int liveTrimMs;
    private volatile float liveVolume = 0.75f;
    private volatile boolean liveMuted;
    private volatile AudioTrack activeTrack;

    Receiver(Network network, Status status) throws IOException {
        this(network, status, null, 0, 0.75f, false);
    }

    Receiver(Network network, Status status, TelemetryListener telemetry,
             int trimMs, float volume, boolean muted) throws IOException {
        this.status = status;
        this.telemetry = telemetry;
        this.liveTrimMs = trimMs;
        this.liveVolume = volume;
        this.liveMuted = muted;
        raw = network == null ? new Socket() : network.getSocketFactory().createSocket();
    }

    void setTrimMs(int trimMs) {
        this.liveTrimMs = trimMs;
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

    private void emit(String phase, int rate, double rttMs, long offsetUs, int jitterMs,
                      long frames, int lateDrops, int underruns, float rms) {
        if (telemetry != null) {
            telemetry.onTelemetry(phase, rate, rttMs, offsetUs, jitterMs, frames, lateDrops, underruns, rms);
        }
    }

    void run(String host, String ticket, int trimMs) throws Exception {
        this.liveTrimMs = trimMs;
        byte[] key = Base64.decode(ticket.trim(), Base64.URL_SAFE);
        if (key.length != 48) throw new IOException("Invalid pairing ticket");
        emit("Connecting", 0, 0, 0, 0, 0, 0, 0, 0f);
        raw.connect(new InetSocketAddress(host, 47832), 5000);
        raw.setSoTimeout(6000);
        raw.setTcpNoDelay(true);
        emit("Authenticating", 0, 0, 0, 0, 0, 0, 0, 0f);
        try (SSLSocket tls = (SSLSocket) pinned(Arrays.copyOf(key, 32)).createSocket(raw, host, 47832, true)) {
            tls.startHandshake();
            DataInputStream in = new DataInputStream(new BufferedInputStream(tls.getInputStream(), 8192));
            DataOutputStream out = new DataOutputStream(tls.getOutputStream());
            out.writeBytes("SL01");
            out.write(key, 32, 16);
            if (in.readUnsignedShort() != 0x4f4b) throw new IOException("Pairing rejected");
            emit("Synchronizing", 0, 0, 0, 0, 0, 0, 0, 0f);
            long[] clock = probe(in, out);
            int rate = in.readInt();
            if (rate < 8000 || rate > 192000) throw new IOException("Bad sample rate");
            double rttMs = clock[1] / 1000.0;
            status.show("Paired · " + rate + " Hz · clock probe RTT " + rttMs + " ms");
            emit("Buffering", rate, rttMs, clock[0], 0, 0, 0, 0, 0f);
            raw.setSoTimeout(0);
            play(in, out, rate, clock[0], rttMs);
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

    private static float computeRms(byte[] pcm, int size) {
        if (size < 2) return 0f;
        long sumSq = 0;
        int samples = size / 2;
        for (int i = 0; i + 1 < size; i += 2) {
            short s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            sumSq += (long) s * s;
        }
        double rms = Math.sqrt((double) sumSq / samples) / 32768.0;
        return (float) Math.min(1.0, rms);
    }

    private void play(DataInputStream in, DataOutputStream out, int rate, long offset, double rttMs) throws IOException {
        int channel = AudioFormat.CHANNEL_OUT_MONO, encoding = AudioFormat.ENCODING_PCM_16BIT;
        int min = AudioTrack.getMinBufferSize(rate, channel, encoding);
        if (min <= 0) throw new IOException("AudioTrack cannot play this sample rate");
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(channel).setEncoding(encoding).build())
                .setBufferSizeInBytes(Math.max(min, rate / 5)).setTransferMode(AudioTrack.MODE_STREAM).build();
        activeTrack = track;
        track.setVolume(liveMuted ? 0f : liveVolume);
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
                    while (!stopped && us() < deadline && Integer.toUnsignedLong(track.getPlaybackHeadPosition()) < written) {
                        LockSupport.parkNanos(2000000);
                    }
                    return;
                }
                int seq = packet.sequence;
                long target = packet.target + offset + liveTrimMs * 1000L;
                int size = packet.size;
                if (size == 0) {
                    long[] clock = probe(in, out);
                    long syncTime = us();
                    if (clock[1] < 30000) {
                        double skew = (double) (clock[0] - offset) / Math.max(1, syncTime - lastSync);
                        float speed = (float) (1 - Math.max(-0.002, Math.min(0.002, skew)));
                        track.setPlaybackParams(track.getPlaybackParams().setSpeed(speed));
                        offset = clock[0];
                        rttMs = clock[1] / 1000.0;
                        lastSync = syncTime;
                    }
                    emit("Buffering", rate, rttMs, offset, (int) Math.round(jitter / 1000.0),
                            Integer.toUnsignedLong(seq), discarded, track.getUnderrunCount(), 0f);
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
                target += Math.min(40000, (long) (2 * jitter));
                long queued = Math.max(0, written - Integer.toUnsignedLong(track.getPlaybackHeadPosition()));
                long wait = target - arrival - queued * 1000000 / rate;
                if (wait > 1000000) throw new IOException("Invalid presentation time");
                if (wait < -100000) {
                    discarded++;
                    continue;
                }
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
                float rms = computeRms(pcm, size);
                if (seq % 10 == 0) {
                    emit("Playing", rate, rttMs, offset, (int) Math.round(jitter / 1000.0),
                            Integer.toUnsignedLong(seq), discarded, track.getUnderrunCount(), rms);
                }
                if (seq % 100 == 0) {
                    status.show("Playing · frame " + Integer.toUnsignedLong(seq) + " · jitter " +
                            Math.round(jitter / 1000) + " ms · late drops " + discarded +
                            " · underruns " + track.getUnderrunCount());
                }
            }
        } finally {
            activeTrack = null;
            track.pause();
            track.flush();
            track.release();
        }
    }
}

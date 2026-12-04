package online.shardul.surroundlink;

import android.os.Build;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.math.BigInteger;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

final class Nearby implements AutoCloseable {
    private static final String KEY_ALIAS = "STC.SurroundLink.Identity.v1";

    interface Events {
        void offer(String host, String code, String fingerprint);
        void connect(String ip, String ticket, String name, String fingerprint);
        void error(String msg);
    }

    interface TrustCheck {
        boolean shouldAutoApprove(String fingerprint);
    }

    private final Events events;
    private final TrustCheck trustCheck;
    private final Object lock = new Object();
    private volatile boolean closed;
    private volatile DatagramSocket socket;
    private volatile String deviceName;
    private KeyPair keys;
    private PublicKey computer;
    private InetAddress address;
    private int port;
    private String nonce, name, modulus, fingerprint;
    private boolean approved;
    private long expires;

    Nearby(Events cb, String initialName, TrustCheck trustCheck) {
        this.events = cb;
        this.trustCheck = trustCheck;
        setDeviceName(initialName);
        new Thread(this::listen, "surround-discovery").start();
    }

    void setDeviceName(String candidate) {
        String clean = candidate == null ? "" : candidate.replaceAll("[\\p{Cntrl}]", "").trim();
        if (clean.isEmpty()) clean = Build.MODEL;
        if (clean.length() > 60) clean = clean.substring(0, 60);
        this.deviceName = clean;
    }

    static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static String b64(byte[] b) {
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    static byte[] decode(String s) {
        return Base64.decode(s, Base64.NO_WRAP);
    }

    static String hash(String s) throws GeneralSecurityException {
        StringBuilder h = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes(s))) {
            h.append(String.format(Locale.ROOT, "%02X", b));
        }
        return h.toString();
    }

    static PublicKey key(String s) throws GeneralSecurityException {
        byte[] n = decode(s);
        if (n.length != 256) throw new InvalidKeyException("Unsupported discovery key");
        return KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(new BigInteger(1, n), BigInteger.valueOf(65537)));
    }

    static boolean valid(PublicKey k, String body, String sig) throws GeneralSecurityException {
        Signature check = Signature.getInstance("SHA256withRSA");
        check.initVerify(k);
        check.update(bytes(body));
        return check.verify(decode(sig));
    }

    static KeyPair loadOrCreateIdentity() throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) {
                KeyStore.Entry entry = ks.getEntry(KEY_ALIAS, null);
                if (entry instanceof KeyStore.PrivateKeyEntry) {
                    KeyStore.PrivateKeyEntry pke = (KeyStore.PrivateKeyEntry) entry;
                    return new KeyPair(pke.getCertificate().getPublicKey(), pke.getPrivateKey());
                }
            }
            KeyPairGenerator kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .build();
            kpg.initialize(spec);
            return kpg.generateKeyPair();
        } catch (Exception ignored) {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            return gen.generateKeyPair();
        }
    }

    static byte[] extract256Modulus(PublicKey pub) {
        byte[] raw = ((RSAPublicKey) pub).getModulus().toByteArray();
        byte[] n = new byte[256];
        if (raw.length >= 256) {
            System.arraycopy(raw, raw.length - 256, n, 0, 256);
        } else {
            System.arraycopy(raw, 0, n, 256 - raw.length, raw.length);
        }
        return n;
    }

    static byte[] oaepDecrypt(KeyPair kp, byte[] encrypted) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        OAEPParameterSpec oaepSpec = new OAEPParameterSpec(
                "SHA-1", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT);
        c.init(Cipher.DECRYPT_MODE, kp.getPrivate(), oaepSpec);
        return c.doFinal(encrypted);
    }

    static String signBody(KeyPair kp, String body) throws GeneralSecurityException {
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(bytes(body));
        return b64(sig.sign());
    }

    private byte[] decryptTicket(byte[] encrypted) throws GeneralSecurityException {
        return oaepDecrypt(keys, encrypted);
    }

    void send(String s, InetAddress ip, int p) throws Exception {
        byte[] data = bytes(s);
        DatagramSocket sRef = socket;
        if (sRef != null && !sRef.isClosed()) {
            sRef.send(new DatagramPacket(data, data.length, ip, p));
        }
    }

    private void listen() {
        try (DatagramSocket udp = new DatagramSocket(null)) {
            udp.setReuseAddress(true);
            udp.bind(new InetSocketAddress(47834));
            socket = udp;
            if (closed) return;
            keys = loadOrCreateIdentity();
            modulus = b64(extract256Modulus(keys.getPublic()));
            byte[] data = new byte[3500];
            while (!closed) {
                DatagramPacket p = new DatagramPacket(data, data.length);
                udp.receive(p);
                String msg = new String(data, 0, p.getLength(), StandardCharsets.UTF_8);
                if (msg.equals("SLD1")) {
                    send("PHONE|" + b64(bytes(deviceName)) + "|" + modulus, p.getAddress(), p.getPort());
                    continue;
                }
                String[] a = msg.split("\\|", -1);
                synchronized (lock) {
                    try {
                        if (a.length == 6 && a[0].equals("OFFER") && a[3].equals(modulus) && a[4].matches("[a-f0-9]{32}")) {
                            PublicKey host = key(a[2]);
                            if (!valid(host, msg.substring(0, msg.lastIndexOf('|')), a[5])) continue;
                            if (nonce != null && SystemClock.elapsedRealtime() < expires && !host.equals(computer)) continue;
                            String label = new String(decode(a[1]), StandardCharsets.UTF_8);
                            if (label.isEmpty() || label.length() > 80 || label.matches(".*[\\p{Cntrl}].*")) continue;
                            computer = host;
                            address = p.getAddress();
                            port = p.getPort();
                            nonce = a[4];
                            name = label;
                            fingerprint = hash(a[2]);
                            approved = false;
                            expires = SystemClock.elapsedRealtime() + 60000;
                            String code = hash(a[2] + "|" + modulus + "|" + nonce).substring(0, 8);
                            if (trustCheck != null && trustCheck.shouldAutoApprove(fingerprint)) {
                                approveLocked();
                            } else {
                                events.offer(name, code, fingerprint);
                            }
                        } else if (a.length == 4 && a[0].equals("KEY") && approved && a[1].equals(nonce)
                                && address.equals(p.getAddress()) && port == p.getPort()
                                && SystemClock.elapsedRealtime() < expires) {
                            if (!valid(computer, msg.substring(0, msg.lastIndexOf('|')), a[3])) continue;
                            String ticket = new String(decryptTicket(decode(a[2])), StandardCharsets.US_ASCII);
                            String ip = address.getHostAddress();
                            String hostName = name;
                            String hostFp = fingerprint;
                            approved = false;
                            nonce = null;
                            events.connect(ip, ticket, hostName, hostFp);
                        }
                    } catch (GeneralSecurityException | IllegalArgumentException e) {
                        events.error("Pairing verification error: " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            if (!closed) events.error("Discovery unavailable: " + e.getMessage());
        }
    }

    private void approveLocked() {
        try {
            if (nonce == null || SystemClock.elapsedRealtime() >= expires) {
                throw new IllegalStateException("Invitation expired");
            }
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(keys.getPrivate());
            String body = "ACCEPT|" + nonce;
            sig.update(bytes(body));
            approved = true;
            send(body + "|" + b64(sig.sign()), address, port);
        } catch (Exception e) {
            events.error(e.getMessage());
        }
    }

    void approve() {
        new Thread(() -> {
            synchronized (lock) {
                approveLocked();
            }
        }, "surround-approval").start();
    }

    void reject() {
        new Thread(() -> {
            synchronized (lock) {
                try {
                    if (nonce != null && address != null) {
                        Signature sig = Signature.getInstance("SHA256withRSA");
                        sig.initSign(keys.getPrivate());
                        String body = "REJECT|" + nonce;
                        sig.update(bytes(body));
                        send(body + "|" + b64(sig.sign()), address, port);
                    }
                } catch (Exception ignored) {
                } finally {
                    nonce = null;
                    approved = false;
                }
            }
        }, "surround-reject").start();
    }

    @Override
    public void close() {
        closed = true;
        DatagramSocket s = socket;
        if (s != null) s.close();
    }
}

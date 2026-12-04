package online.shardul.surroundlink;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import online.shardul.surroundlink.audio.OpusCodec;
import online.shardul.surroundlink.transport.AudioTransport;
import online.shardul.surroundlink.transport.BluetoothAudioTransport;
import org.json.JSONObject;

/**
 * Listens for Bluetooth Classic RFCOMM audio connections using mutual SurroundLink RSA authentication.
 */
final class BluetoothServer implements AutoCloseable {
    static final UUID SERVICE_UUID = UUID.fromString("7f2d6e40-8a1c-4b9e-9c3d-5f1a2b3c4d5e");

    interface Events {
        void offerBluetooth(String hostName, String code, String fingerprint);
        void connectBluetooth(BluetoothAudioTransport transport, String hostName, String fingerprint, String opMode);
        void status(String msg);
    }

    private final Events events;
    private final Nearby.TrustCheck trustCheck;
    private volatile String deviceName;
    private volatile boolean closed;
    private volatile BluetoothServerSocket serverSocket;

    private final Object approvalLock = new Object();
    private CountDownLatch pendingLatch;
    private boolean pendingApproved;

    BluetoothServer(Events events, String initialName, Nearby.TrustCheck trustCheck) {
        this.events = events;
        this.trustCheck = trustCheck;
        this.deviceName = (initialName == null || initialName.trim().isEmpty()) ? Build.MODEL : initialName.trim();
        new Thread(this::listenLoop, "surround-bt-rfcomm").start();
    }

    void setDeviceName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            this.deviceName = name.trim();
        }
    }

    void approve() {
        synchronized (approvalLock) {
            pendingApproved = true;
            if (pendingLatch != null) pendingLatch.countDown();
        }
    }

    void reject() {
        synchronized (approvalLock) {
            pendingApproved = false;
            if (pendingLatch != null) pendingLatch.countDown();
        }
    }

    @SuppressLint("MissingPermission")
    private void listenLoop() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            events.status("Bluetooth adapter is disabled");
            return;
        }
        try {
            KeyPair keys = Nearby.loadOrCreateIdentity();
            String phoneMod = Nearby.b64(Nearby.extract256Modulus(keys.getPublic()));
            serverSocket = adapter.listenUsingRfcommWithServiceRecord("SurroundLink Audio", SERVICE_UUID);
            events.status("Bluetooth RFCOMM listening (application-level authentication active)");
            while (!closed) {
                BluetoothSocket client = serverSocket.accept();
                handleClient(client, keys, phoneMod);
            }
        } catch (SecurityException se) {
            if (!closed) events.status("Bluetooth permission required: " + se.getMessage());
        } catch (Exception e) {
            if (!closed) events.status("Bluetooth listener stopped: " + e.getMessage());
        }
    }

    private void handleClient(BluetoothSocket sock, KeyPair keys, String phoneMod) {
        boolean handedOff = false;
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
            PrintWriter pw = new PrintWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8), true);

            String hello = br.readLine();
            if (hello == null) return;
            String[] p = hello.split("\\|", -1);
            if (p.length != 5 || !"SLB_HELLO".equals(p[0])) return;

            String hostName = new String(Nearby.decode(p[1]), StandardCharsets.UTF_8);
            String hostMod = p[2];
            String nonce = p[3];
            String hostSig = p[4];
            PublicKey hostPub = Nearby.key(hostMod);
            if (!Nearby.valid(hostPub, hello.substring(0, hello.lastIndexOf('|')), hostSig)) return;

            String hostFp = Nearby.hash(hostMod);
            String code = Nearby.hash(hostMod + "|" + phoneMod + "|" + nonce).substring(0, 8);

            String phoneBody = "SLB_PHONE|" + Nearby.b64(Nearby.bytes(deviceName)) + "|" + phoneMod + "|" + nonce;
            pw.println(phoneBody + "|" + Nearby.signBody(keys, phoneBody));

            boolean authorized = trustCheck != null && trustCheck.shouldAutoApprove(hostFp);
            if (!authorized) {
                CountDownLatch latch = new CountDownLatch(1);
                synchronized (approvalLock) {
                    pendingApproved = false;
                    pendingLatch = latch;
                }
                events.offerBluetooth(hostName, code, hostFp);
                latch.await(45, TimeUnit.SECONDS);
                synchronized (approvalLock) {
                    authorized = pendingApproved;
                    pendingLatch = null;
                }
            }

            if (!authorized) {
                pw.println("SLB_DECLINE|" + nonce);
                return;
            }

            String accBody = "SLB_ACCEPT|" + nonce;
            pw.println(accBody + "|" + Nearby.signBody(keys, accBody));

            String keyLine = br.readLine();
            if (keyLine == null) return;
            String[] kp = keyLine.split("\\|", -1);
            if (kp.length != 4 || !"SLB_KEY".equals(kp[0]) || !nonce.equals(kp[1])) return;
            if (!Nearby.valid(hostPub, keyLine.substring(0, keyLine.lastIndexOf('|')), kp[3])) return;

            byte[] secret = Nearby.oaepDecrypt(keys, Nearby.decode(kp[2]));
            if (secret.length < 40) return;
            byte[] aesKey = Arrays.copyOfRange(secret, 0, 32);
            byte[] sessionId = Arrays.copyOfRange(secret, 32, 40);

            JSONObject caps = new JSONObject();
            caps.put("opus", OpusCodec.isAvailable());
            caps.put("rate", 48000);
            pw.println("SLB_CAP|" + caps.toString());

            String startLine = br.readLine();
            if (startLine == null || !startLine.startsWith("SLB_START|")) return;
            JSONObject cfg = new JSONObject(startLine.substring(10));
            int rate = cfg.optInt("rate", 48000);
            int frameMs = cfg.optInt("frame_ms", 10);
            String codecStr = cfg.optString("codec", "opus");
            String opMode = cfg.optString("op_mode", "cinema");
            int codecId = "opus".equalsIgnoreCase(codecStr) ? AudioTransport.CODEC_OPUS : AudioTransport.CODEC_PCM;

            BluetoothAudioTransport transport = new BluetoothAudioTransport(sock, aesKey, sessionId, rate, frameMs, codecId);
            handedOff = true;
            events.connectBluetooth(transport, hostName, hostFp, opMode);
        } catch (Exception e) {
            events.status("Bluetooth session handshake failed: " + e.getMessage());
        } finally {
            if (!handedOff) {
                try { sock.close(); } catch (Exception ignored) {}
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        reject();
        BluetoothServerSocket s = serverSocket;
        serverSocket = null;
        if (s != null) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }
}

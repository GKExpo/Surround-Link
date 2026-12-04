package online.shardul.surroundlink;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Network;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import online.shardul.surroundlink.transport.BluetoothAudioTransport;

public class SpeakerService extends Service {
    static final String END = "online.shardul.surroundlink.STOP";
    static final String TOGGLE_MUTE = "online.shardul.surroundlink.TOGGLE_MUTE";

    static final class Snapshot {
        final boolean active;
        final String host;
        final String hostFingerprint;
        final String hostIp;
        final String phase;
        final String statusText;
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
        final float peak;
        final float gain;
        final boolean muted;
        final int trimMs;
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

        Snapshot(boolean active, String host, String hostFingerprint, String hostIp, String phase,
                 String statusText, int sampleRate, double rttMs, long clockOffsetUs, int jitterMs,
                 long frames, int lateDrops, int underruns, double underrunsPerMin, long overflows,
                 long concealedFrames, int bufferOccupancyMs, int targetBufferMs, int audioTrackBufferMs,
                 int driftPpm, double playbackRate, int requestedDelayMs, int effectiveDelayMs,
                 boolean adjusting, boolean clamped, String stabilityLabel,
                 float peak, float gain, boolean muted, int trimMs,
                 String transportLabel, String backendLabel, String operatingModeLabel,
                 double hardwareLatencyMs, double estTotalRearMs, boolean controlledFront,
                 double frontHwLatencyMs, double frontDelayMs, long packetLoss, long outOfOrder) {
            this.active = active;
            this.host = host;
            this.hostFingerprint = hostFingerprint;
            this.hostIp = hostIp;
            this.phase = phase;
            this.statusText = statusText;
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
            this.peak = peak;
            this.gain = gain;
            this.muted = muted;
            this.trimMs = trimMs;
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

    interface Listener {
        void onSnapshot(Snapshot snapshot);
    }

    static volatile Network pendingNetwork;
    static volatile BluetoothAudioTransport pendingBluetoothTransport;
    static volatile Listener listener;
    static volatile StabilityProfile stabilityProfile = StabilityProfile.AUTOMATIC;
    static volatile OperatingMode operatingMode = OperatingMode.SYNCHRONIZED_CINEMA;
    static volatile Receiver.EnginePreference enginePreference = Receiver.EnginePreference.AUTO;
    static volatile boolean preferBuiltinSpeaker = true;

    static volatile String state = "Ready", host = "", hostFingerprint = "", hostIp = "", phase = "Idle";
    static volatile String transportLabel = "Idle", backendLabel = "Idle", operatingModeLabel = OperatingMode.SYNCHRONIZED_CINEMA.label;
    static volatile boolean active, muted, adjusting, clamped, controlledFront;
    static volatile float gain = 0.75f, peak;
    static volatile int trim, sampleRate, jitterMs, lateDrops, underruns;
    static volatile int bufferOccupancyMs, targetBufferMs = 28, audioTrackBufferMs, driftPpm;
    static volatile int requestedDelayMs, effectiveDelayMs;
    static volatile double rttMs, underrunsPerMin, playbackRate = 1.0, hardwareLatencyMs, estTotalRearMs, frontHwLatencyMs, frontDelayMs;
    static volatile long clockOffsetUs, frames, overflows, concealedFrames, packetLoss, outOfOrder;

    private static volatile SpeakerService instance;

    private Receiver receiver;
    private int generation;
    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private boolean ducked;

    static Snapshot snapshot() {
        return new Snapshot(active, host, hostFingerprint, hostIp, phase, state,
                sampleRate, rttMs, clockOffsetUs, jitterMs, frames, lateDrops, underruns,
                underrunsPerMin, overflows, concealedFrames, bufferOccupancyMs, targetBufferMs,
                audioTrackBufferMs, driftPpm, playbackRate, requestedDelayMs, effectiveDelayMs,
                adjusting, clamped, stabilityProfile.label, peak, gain, muted, trim,
                transportLabel, backendLabel, operatingMode.label, hardwareLatencyMs,
                estTotalRearMs, controlledFront, frontHwLatencyMs, frontDelayMs, packetLoss, outOfOrder);
    }

    static void notifyListener() {
        Listener l = listener;
        if (l != null) l.onSnapshot(snapshot());
    }

    static void updateVolume(float newGain, boolean newMuted) {
        gain = Math.max(0f, Math.min(1f, newGain));
        muted = newMuted;
        SpeakerService svc = instance;
        if (svc != null) {
            svc.applyEffectiveVolume();
            svc.updateNotification();
        }
        notifyListener();
    }

    static void updateTrim(int newTrimMs) {
        trim = Math.max(-500, Math.min(500, newTrimMs));
        requestedDelayMs = trim;
        SpeakerService svc = instance;
        if (svc != null && svc.receiver != null) svc.receiver.setTrimMs(trim);
        notifyListener();
    }

    static void updateStabilityProfile(StabilityProfile profile) {
        stabilityProfile = profile == null ? StabilityProfile.AUTOMATIC : profile;
        SpeakerService svc = instance;
        if (svc != null && svc.receiver != null) svc.receiver.setStabilityProfile(stabilityProfile);
        notifyListener();
    }

    static void updateOperatingMode(OperatingMode mode) {
        operatingMode = mode == null ? OperatingMode.SYNCHRONIZED_CINEMA : mode;
        operatingModeLabel = operatingMode.label;
        SpeakerService svc = instance;
        if (svc != null && svc.receiver != null) svc.receiver.setOperatingMode(operatingMode);
        notifyListener();
    }

    static void updateEnginePreference(Receiver.EnginePreference pref) {
        enginePreference = pref == null ? Receiver.EnginePreference.AUTO : pref;
        notifyListener();
    }

    static void updatePreferSpeaker(boolean prefer) {
        preferBuiltinSpeaker = prefer;
        notifyListener();
    }

    private void applyEffectiveVolume() {
        Receiver r = receiver;
        if (r != null) {
            float effective = ducked ? gain * 0.3f : gain;
            r.setVolume(effective, muted);
        }
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    private Notification notification(String text) {
        PendingIntent stop = PendingIntent.getService(
                this, 0, new Intent(this, SpeakerService.class).setAction(END), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent muteToggle = PendingIntent.getService(
                this, 2, new Intent(this, SpeakerService.class).setAction(TOGGLE_MUTE), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(
                this, 1, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        String muteLabel = muted ? "Unmute" : "Mute";
        String title = (host == null || host.isEmpty()) ? "SurroundLink Rear Speaker" : host + " · Rear Speaker";
        return new Notification.Builder(this, "speaker")
                .setSmallIcon(R.drawable.ic_stat_surroundlink)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, muteLabel, muteToggle).build())
                .addAction(new Notification.Action.Builder(null, "Disconnect", stop).build())
                .build();
    }

    private void updateNotification() {
        if (!active) return;
        String desc = muted ? "Muted · " + phase : phase + (sampleRate > 0 ? " · " + sampleRate + " Hz · " + transportLabel : "");
        getSystemService(NotificationManager.class).notify(24, notification(desc));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        NotificationChannel ch = new NotificationChannel("speaker", "Rear speaker playback", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Active SurroundLink wireless audio session");
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        audioManager = getSystemService(AudioManager.class);
    }

    private void acquireLocks(boolean needWifi) {
        try {
            PowerManager pm = getSystemService(PowerManager.class);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SurroundLink:Playback");
                wakeLock.acquire();
            }
        } catch (Exception ignored) {
        }
        if (needWifi) {
            try {
                WifiManager wm = getApplicationContext().getSystemService(WifiManager.class);
                if (wm != null && wifiLock == null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "SurroundLink:Wifi");
                    wifiLock.acquire();
                }
            } catch (Exception ignored) {
            }
        }
        try {
            if (audioManager != null) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build();
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(change -> {
                            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                                stopSelf();
                            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                                ducked = true;
                                Receiver r = receiver;
                                if (r != null) r.setVolume(0f, true);
                            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                                ducked = true;
                                applyEffectiveVolume();
                            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                                ducked = false;
                                applyEffectiveVolume();
                            }
                        })
                        .build();
                audioManager.requestAudioFocus(focusRequest);
            }
        } catch (Exception ignored) {
        }
    }

    private void releaseLocks() {
        try {
            if (audioManager != null && focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
        } catch (Exception ignored) {
        }
        focusRequest = null;
        try {
            if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        } catch (Exception ignored) {
        }
        wifiLock = null;
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
        wakeLock = null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || END.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (TOGGLE_MUTE.equals(intent.getAction())) {
            updateVolume(gain, !muted);
            return START_NOT_STICKY;
        }
        if (active) return START_NOT_STICKY;

        int session = ++generation;
        String nameExtra = intent.getStringExtra("name");
        String address = intent.getStringExtra("address");
        String ticket = intent.getStringExtra("ticket");
        String trust = intent.getStringExtra("trust");
        boolean saveTrust = intent.getBooleanExtra("remember", true);
        boolean isBt = intent.getBooleanExtra("bluetooth", false);
        String opModeId = intent.getStringExtra("op_mode");
        if (opModeId != null && !opModeId.isEmpty()) {
            operatingMode = OperatingMode.fromId(opModeId);
            operatingModeLabel = operatingMode.label;
        }

        host = (nameExtra == null || nameExtra.isEmpty()) ? (address != null ? address : "Windows Host") : nameExtra;
        hostFingerprint = trust == null ? "" : trust;
        hostIp = isBt ? "Bluetooth RFCOMM" : (address == null ? "" : address);
        phase = "Connecting";
        state = "Connecting to " + host;
        transportLabel = isBt ? "Bluetooth RFCOMM" : "Connecting…";
        backendLabel = enginePreference.label;
        sampleRate = 0;
        rttMs = 0;
        clockOffsetUs = 0;
        jitterMs = 0;
        frames = 0;
        lateDrops = 0;
        underruns = 0;
        underrunsPerMin = 0;
        overflows = 0;
        concealedFrames = 0;
        bufferOccupancyMs = 0;
        targetBufferMs = operatingMode.initialBufferMs;
        audioTrackBufferMs = 0;
        driftPpm = 0;
        playbackRate = 1.0;
        requestedDelayMs = trim;
        effectiveDelayMs = trim;
        hardwareLatencyMs = 0;
        estTotalRearMs = 0;
        controlledFront = false;
        frontHwLatencyMs = 0;
        frontDelayMs = 0;
        packetLoss = 0;
        outOfOrder = 0;
        adjusting = false;
        clamped = false;
        peak = 0f;
        active = true;

        Network net = pendingNetwork;
        pendingNetwork = null;
        BluetoothAudioTransport btTransport = isBt ? pendingBluetoothTransport : null;
        pendingBluetoothTransport = null;

        startForeground(24, notification("Connecting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        acquireLocks(!isBt);
        notifyListener();

        new Thread(() -> {
            try {
                Receiver r = new Receiver(
                        net,
                        audioManager,
                        msg -> {
                            if (session == generation) {
                                state = msg;
                                if (msg.startsWith("Paired")) {
                                    updateNotification();
                                    if (saveTrust && trust != null && !trust.isEmpty()) {
                                        TrustedComputers.upsert(this, trust, host, hostIp, true);
                                    }
                                }
                                notifyListener();
                            }
                        },
                        s -> {
                            if (session == generation) {
                                boolean phaseChanged = !s.phase.equals(phase);
                                phase = s.phase;
                                sampleRate = s.sampleRate;
                                rttMs = s.rttMs;
                                clockOffsetUs = s.clockOffsetUs;
                                jitterMs = s.jitterMs;
                                frames = s.frames;
                                lateDrops = s.lateDrops;
                                underruns = s.underruns;
                                underrunsPerMin = s.underrunsPerMin;
                                overflows = s.overflows;
                                concealedFrames = s.concealedFrames;
                                bufferOccupancyMs = s.bufferOccupancyMs;
                                targetBufferMs = s.targetBufferMs;
                                audioTrackBufferMs = s.audioTrackBufferMs;
                                driftPpm = s.driftPpm;
                                playbackRate = s.playbackRate;
                                requestedDelayMs = s.requestedDelayMs;
                                effectiveDelayMs = s.effectiveDelayMs;
                                adjusting = s.adjusting;
                                clamped = s.clamped;
                                peak = s.rmsLevel;
                                transportLabel = s.transportLabel;
                                backendLabel = s.backendLabel;
                                operatingModeLabel = s.operatingModeLabel;
                                hardwareLatencyMs = s.hardwareLatencyMs;
                                estTotalRearMs = s.estTotalRearMs;
                                controlledFront = s.controlledFront;
                                frontHwLatencyMs = s.frontHwLatencyMs;
                                frontDelayMs = s.frontDelayMs;
                                packetLoss = s.packetLoss;
                                outOfOrder = s.outOfOrder;
                                if (phaseChanged) updateNotification();
                                notifyListener();
                            }
                        },
                        trim, gain, muted, stabilityProfile,
                        operatingMode, enginePreference, preferBuiltinSpeaker
                );
                synchronized (this) {
                    if (session != generation) {
                        r.close();
                        if (btTransport != null) btTransport.close();
                        return;
                    }
                    receiver = r;
                }
                if (btTransport != null) {
                    r.streamTransport(btTransport, trim);
                } else {
                    r.run(address, ticket, trim);
                }
                if (session == generation) {
                    phase = "Ended";
                    state = "Stream finished";
                    notifyListener();
                }
            } catch (Exception ex) {
                if (session == generation) {
                    phase = "Error";
                    state = "Connection ended · " + ex.getMessage();
                    notifyListener();
                }
            } finally {
                main.post(() -> {
                    if (session == generation) {
                        active = false;
                        stopSelf();
                    }
                });
            }
        }, "surround-speaker").start();
        return START_NOT_STICKY;
    }

    @Override
    public synchronized void onDestroy() {
        generation++;
        if (receiver != null) receiver.close();
        receiver = null;
        active = false;
        peak = 0f;
        if (!"Error".equals(phase)) {
            phase = "Idle";
            if (state.startsWith("Playing") || state.startsWith("Paired") || state.startsWith("Connecting")
                    || state.startsWith("Prebuffering") || state.startsWith("Adjusting")) {
                state = "Disconnected";
            }
        }
        releaseLocks();
        stopForeground(STOP_FOREGROUND_REMOVE);
        notifyListener();
        if (instance == this) instance = null;
        super.onDestroy();
    }
}

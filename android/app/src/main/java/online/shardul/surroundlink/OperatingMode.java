package online.shardul.surroundlink;

public enum OperatingMode {
    REAL_TIME(
            "realtime",
            "Real-Time",
            "Lowest reliable end-to-end latency using Oboe/AAudio and UDP",
            18, 10, 45, true, true, 5),
    SYNCHRONIZED_CINEMA(
            "cinema",
            "Synchronized Cinema",
            "Front/rear acoustic synchronization with smooth low-latency buffering",
            28, 16, 75, true, true, 5),
    GAMING(
            "gaming",
            "Gaming",
            "Minimal buffering for responsive wireless audio (discloses total lag)",
            14, 8, 35, true, true, 5),
    MAXIMUM_STABILITY(
            "max_stability",
            "Maximum Stability",
            "Larger adaptive buffer (120–240 ms) for congested wireless links",
            140, 110, 240, true, false, 10),
    COMPATIBILITY(
            "compat",
            "Compatibility",
            "Verified v0.2.1 encrypted TCP + standard AudioTrack behavior",
            80, 50, 220, true, false, 10);

    public final String id;
    public final String label;
    public final String description;
    public final int initialBufferMs;
    public final int minBufferMs;
    public final int maxBufferMs;
    public final boolean adaptive;
    public final boolean lowLatencyEngine;
    public final int preferredFrameMs;

    OperatingMode(String id, String label, String description,
                  int initialBufferMs, int minBufferMs, int maxBufferMs,
                  boolean adaptive, boolean lowLatencyEngine, int preferredFrameMs) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.initialBufferMs = initialBufferMs;
        this.minBufferMs = minBufferMs;
        this.maxBufferMs = maxBufferMs;
        this.adaptive = adaptive;
        this.lowLatencyEngine = lowLatencyEngine;
        this.preferredFrameMs = preferredFrameMs;
    }

    public static OperatingMode fromId(String id) {
        if (id != null) {
            for (OperatingMode m : values()) {
                if (m.id.equalsIgnoreCase(id)) return m;
            }
        }
        return SYNCHRONIZED_CINEMA;
    }
}

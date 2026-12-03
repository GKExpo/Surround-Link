package online.shardul.surroundlink;

public enum StabilityProfile {
    AUTOMATIC("automatic", "Automatic", "Adapts buffering (50–220 ms) to live Wi-Fi jitter and underruns", 80, 50, 220, true),
    ULTRA_LOW_LATENCY("ultra_low", "Ultra Low Latency", "Experimental ~35 ms target buffer for minimal lag on ideal links", 35, 35, 35, false),
    LOW_LATENCY("low", "Low Latency", "~55 ms target buffer for fast response on clean Wi-Fi", 55, 55, 55, false),
    BALANCED("balanced", "Balanced", "~90 ms target buffer balancing latency and smooth playback", 90, 90, 90, false),
    SMOOTH_AUDIO("smooth", "Smooth Audio", "~150 ms target buffer for Bluetooth-like stability", 150, 150, 150, false),
    MAXIMUM_STABILITY("max_stability", "Maximum Stability", "~240 ms target buffer for congested wireless networks", 240, 240, 240, false);

    public final String id;
    public final String label;
    public final String description;
    public final int initialTargetMs;
    public final int minTargetMs;
    public final int maxTargetMs;
    public final boolean adaptive;

    StabilityProfile(String id, String label, String description,
                     int initialTargetMs, int minTargetMs, int maxTargetMs, boolean adaptive) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.initialTargetMs = initialTargetMs;
        this.minTargetMs = minTargetMs;
        this.maxTargetMs = maxTargetMs;
        this.adaptive = adaptive;
    }

    public static StabilityProfile fromId(String id) {
        if (id != null) {
            for (StabilityProfile p : values()) {
                if (p.id.equalsIgnoreCase(id)) return p;
            }
        }
        return AUTOMATIC;
    }
}

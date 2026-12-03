package online.shardul.surroundlink;

final class DelayController {
    static final int MIN_SAFE_BUFFER_MS = 25;
    static final int MAX_DELAY_MS = 500;
    static final int MIN_DELAY_MS = -500;
    static final int LARGE_JUMP_THRESHOLD_MS = 120;

    private StabilityProfile profile;
    private final boolean controlledFrontMode;

    private int requestedDelayMs;
    private int effectiveDelayMs;
    private double appliedDelayMs;
    private int adaptiveExtraMs;

    private double smoothedJitterMs;
    private double smoothedOccupancyMs;
    private double driftIntegral;
    private double driftPpm;
    private double playbackRate = 1.0;

    private long filteredClockOffsetUs;
    private boolean hasClockBaseline;
    private long lastAdaptationMs;
    private long lastCleanWindowStartMs;
    private int lastUnderrunSnapshot;
    private boolean pendingReanchor;

    DelayController(StabilityProfile profile, int initialRequestedMs, boolean controlledFrontMode) {
        this.profile = profile == null ? StabilityProfile.AUTOMATIC : profile;
        this.controlledFrontMode = controlledFrontMode;
        this.requestedDelayMs = clampRequest(initialRequestedMs);
        recomputeEffective();
        this.appliedDelayMs = this.effectiveDelayMs;
        this.smoothedOccupancyMs = getTargetBufferMs();
    }

    private static int clampRequest(int ms) {
        return Math.max(MIN_DELAY_MS, Math.min(MAX_DELAY_MS, ms));
    }

    synchronized void setStabilityProfile(StabilityProfile newProfile) {
        if (newProfile == null || newProfile == this.profile) return;
        int prevTarget = getTargetBufferMs();
        this.profile = newProfile;
        this.adaptiveExtraMs = 0;
        recomputeEffective();
        int newTarget = getTargetBufferMs();
        if (Math.abs(newTarget - prevTarget) > LARGE_JUMP_THRESHOLD_MS) {
            pendingReanchor = true;
            appliedDelayMs = effectiveDelayMs;
        }
    }

    synchronized void setRequestedDelayMs(int ms) {
        int clampedReq = clampRequest(ms);
        this.requestedDelayMs = clampedReq;
        int prevEffective = this.effectiveDelayMs;
        recomputeEffective();
        if (Math.abs(this.effectiveDelayMs - appliedDelayMs) > LARGE_JUMP_THRESHOLD_MS) {
            pendingReanchor = true;
            appliedDelayMs = this.effectiveDelayMs;
            driftIntegral = 0;
        } else if (prevEffective != this.effectiveDelayMs) {
            // Moderate change slews smoothly via bounded rate in tick()
            driftIntegral = 0;
        }
    }

    private void recomputeEffective() {
        int base = getBaselineBufferMs();
        if (requestedDelayMs >= 0) {
            effectiveDelayMs = requestedDelayMs;
        } else if (controlledFrontMode) {
            effectiveDelayMs = requestedDelayMs;
        } else {
            // In uncontrolled WASAPI mode, never trim buffer below MIN_SAFE_BUFFER_MS.
            int minAllowed = -(base - MIN_SAFE_BUFFER_MS);
            effectiveDelayMs = Math.max(requestedDelayMs, minAllowed);
        }
    }

    synchronized int getBaselineBufferMs() {
        if (!profile.adaptive) {
            return profile.initialTargetMs;
        }
        return Math.max(profile.minTargetMs, Math.min(profile.maxTargetMs, profile.initialTargetMs + adaptiveExtraMs));
    }

    synchronized int getTargetBufferMs() {
        int delayPart = controlledFrontMode ? Math.max(0, (int) Math.round(appliedDelayMs)) : (int) Math.round(appliedDelayMs);
        return Math.max(MIN_SAFE_BUFFER_MS, getBaselineBufferMs() + delayPart);
    }

    synchronized int getDesiredTargetBufferMs() {
        int delayPart = controlledFrontMode ? Math.max(0, effectiveDelayMs) : effectiveDelayMs;
        return Math.max(MIN_SAFE_BUFFER_MS, getBaselineBufferMs() + delayPart);
    }

    synchronized int getMaxAllowedBufferMs() {
        return Math.max(300, getDesiredTargetBufferMs() + 260);
    }

    synchronized boolean consumePendingReanchor() {
        boolean r = pendingReanchor;
        pendingReanchor = false;
        return r;
    }

    synchronized void recordNetworkTiming(double interarrivalJitterMs, int currentUnderruns, long nowMs) {
        smoothedJitterMs += (Math.min(100.0, Math.max(0.0, interarrivalJitterMs)) - smoothedJitterMs) * 0.15;
        if (!profile.adaptive) {
            lastUnderrunSnapshot = currentUnderruns;
            return;
        }
        if (lastAdaptationMs == 0) {
            lastAdaptationMs = nowMs;
            lastCleanWindowStartMs = nowMs;
            lastUnderrunSnapshot = currentUnderruns;
            return;
        }
        int newUnderruns = Math.max(0, currentUnderruns - lastUnderrunSnapshot);
        lastUnderrunSnapshot = currentUnderruns;
        if (newUnderruns > 0 || smoothedJitterMs > 22.0) {
            lastCleanWindowStartMs = nowMs;
            if (nowMs - lastAdaptationMs >= 2500) {
                int maxExtra = profile.maxTargetMs - profile.initialTargetMs;
                adaptiveExtraMs = Math.min(maxExtra, adaptiveExtraMs + 20);
                lastAdaptationMs = nowMs;
                recomputeEffective();
            }
        } else if (nowMs - lastCleanWindowStartMs >= 20000 && smoothedJitterMs < 12.0 && nowMs - lastAdaptationMs >= 5000) {
            int minExtra = profile.minTargetMs - profile.initialTargetMs;
            if (adaptiveExtraMs > minExtra) {
                adaptiveExtraMs = Math.max(minExtra, adaptiveExtraMs - 10);
                lastAdaptationMs = nowMs;
                recomputeEffective();
            }
        }
    }

    synchronized void updateClockProbe(long measuredOffsetUs, long rttUs) {
        if (rttUs <= 0 || (hasClockBaseline && rttUs > 40000)) {
            return;
        }
        if (!hasClockBaseline) {
            filteredClockOffsetUs = measuredOffsetUs;
            hasClockBaseline = true;
        } else {
            long delta = measuredOffsetUs - filteredClockOffsetUs;
            filteredClockOffsetUs += Math.round(delta * 0.2);
        }
    }

    /**
     * Called once per audio output tick (typically every 10 ms).
     * Smoothly slews appliedDelayMs toward effectiveDelayMs and stabilizes occupancy drift.
     */
    synchronized double tick(double currentOccupancyMs, int tickMs) {
        smoothedOccupancyMs += (currentOccupancyMs - smoothedOccupancyMs) * 0.08;

        double diffMs = effectiveDelayMs - appliedDelayMs;
        double slewRate = 0.0;
        if (Math.abs(diffMs) > 1.5) {
            // Positive diffMs means we want MORE delay (accumulate audio => read slightly slower < 1.0).
            // Negative diffMs means we want LESS delay (consume audio slightly faster > 1.0).
            double maxStepRate = 0.012; // +-1.2% smooth pitch-safe slew (~12 ms/sec)
            slewRate = diffMs > 0 ? -maxStepRate : maxStepRate;
            double deltaApplied = -slewRate * tickMs;
            if (Math.abs(deltaApplied) >= Math.abs(diffMs)) {
                appliedDelayMs = effectiveDelayMs;
                slewRate = 0.0;
            } else {
                appliedDelayMs += deltaApplied;
            }
            playbackRate = 1.0 + slewRate;
            driftPpm = Math.round(slewRate * 1_000_000.0);
            return playbackRate;
        }

        appliedDelayMs = effectiveDelayMs;
        double targetMs = getTargetBufferMs();
        double occErrorMs = smoothedOccupancyMs - targetMs;

        // Deadband +-4 ms to avoid hunting on ordinary network micro-jitter.
        double deadbandError = Math.abs(occErrorMs) < 4.0 ? 0.0 : (occErrorMs > 0 ? occErrorMs - 4.0 : occErrorMs + 4.0);
        driftIntegral = Math.max(-250.0, Math.min(250.0, driftIntegral + deadbandError * (tickMs / 1000.0)));
        double corrPpm = Math.max(-2000.0, Math.min(2000.0, deadbandError * 18.0 + driftIntegral * 1.2));
        driftPpm = corrPpm;
        playbackRate = 1.0 + (corrPpm / 1_000_000.0);
        return playbackRate;
    }

    synchronized StabilityProfile getProfile() { return profile; }
    synchronized int getRequestedDelayMs() { return requestedDelayMs; }
    synchronized int getEffectiveDelayMs() { return effectiveDelayMs; }
    synchronized int getAppliedDelayMs() { return (int) Math.round(appliedDelayMs); }
    synchronized boolean isClamped() { return effectiveDelayMs != requestedDelayMs; }
    synchronized boolean isAdjusting() { return Math.abs(effectiveDelayMs - appliedDelayMs) > 2.0; }
    synchronized double getSmoothedJitterMs() { return smoothedJitterMs; }
    synchronized double getPlaybackRate() { return playbackRate; }
    synchronized int getDriftPpm() { return (int) Math.round(driftPpm); }
    synchronized long getFilteredClockOffsetUs() { return filteredClockOffsetUs; }
}

package online.shardul.surroundlink;

final class DelayController {
    static final int MIN_SAFE_BUFFER_MS = 25;
    static final int MIN_LOW_LATENCY_BUFFER_MS = 8;
    static final int MAX_DELAY_MS = 500;
    static final int MIN_DELAY_MS = -500;
    static final int LARGE_JUMP_THRESHOLD_MS = 120;

    private StabilityProfile profile;
    private int minSafeBufferMs = MIN_SAFE_BUFFER_MS;
    private int customInitialMs = -1;
    private int customMinMs = -1;
    private int customMaxMs = -1;
    private boolean customAdaptive = true;
    private boolean controlledFrontMode;

    private int requestedDelayMs;
    private int hostAutoDelayMs;
    private int effectiveDelayMs;
    private double appliedDelayMs;
    private double appliedHostDelayMs;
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

    synchronized void setOperatingMode(OperatingMode mode, boolean controlledFront) {
        if (mode == null) return;
        int prevTarget = getTargetBufferMs();
        this.controlledFrontMode = controlledFront;
        this.minSafeBufferMs = mode.lowLatencyEngine ? MIN_LOW_LATENCY_BUFFER_MS : MIN_SAFE_BUFFER_MS;
        this.customInitialMs = mode.initialBufferMs;
        this.customMinMs = mode.minBufferMs;
        this.customMaxMs = mode.maxBufferMs;
        this.customAdaptive = mode.adaptive;
        this.adaptiveExtraMs = 0;
        recomputeEffective();
        int newTarget = getTargetBufferMs();
        if (Math.abs(newTarget - prevTarget) > LARGE_JUMP_THRESHOLD_MS) {
            pendingReanchor = true;
            appliedDelayMs = effectiveDelayMs;
        }
    }

    synchronized void setControlledFrontMode(boolean controlledFront) {
        if (this.controlledFrontMode != controlledFront) {
            this.controlledFrontMode = controlledFront;
            recomputeEffective();
        }
    }

    synchronized void setStabilityProfile(StabilityProfile newProfile) {
        if (newProfile == null || newProfile == this.profile) return;
        int prevTarget = getTargetBufferMs();
        this.profile = newProfile;
        this.customInitialMs = -1;
        this.minSafeBufferMs = newProfile == StabilityProfile.ULTRA_LOW_LATENCY ? MIN_LOW_LATENCY_BUFFER_MS : MIN_SAFE_BUFFER_MS;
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
            // In uncontrolled WASAPI mode, never trim buffer below minSafeBufferMs.
            int minAllowed = -(base - minSafeBufferMs);
            effectiveDelayMs = Math.max(requestedDelayMs, minAllowed);
        }
    }

    synchronized int getBaselineBufferMs() {
        if (customInitialMs > 0) {
            if (!customAdaptive) return customInitialMs;
            return Math.max(customMinMs, Math.min(customMaxMs, customInitialMs + adaptiveExtraMs));
        }
        if (!profile.adaptive) {
            return profile.initialTargetMs;
        }
        return Math.max(profile.minTargetMs, Math.min(profile.maxTargetMs, profile.initialTargetMs + adaptiveExtraMs));
    }

    synchronized void setHostAutoDelayMs(int ms) {
        int clamped = Math.max(0, Math.min(MAX_DELAY_MS, ms));
        if (this.hostAutoDelayMs == clamped) return;
        int prevDesired = getDesiredTargetBufferMs();
        this.hostAutoDelayMs = clamped;
        int newDesired = getDesiredTargetBufferMs();
        if (Math.abs(newDesired - prevDesired) > LARGE_JUMP_THRESHOLD_MS) {
            pendingReanchor = true;
            appliedHostDelayMs = clamped;
            driftIntegral = 0;
        } else {
            driftIntegral = 0;
        }
    }

    synchronized int getTargetBufferMs() {
        int delayPart = controlledFrontMode ? Math.max(0, (int) Math.round(appliedDelayMs)) : (int) Math.round(appliedDelayMs);
        int autoPart = (int) Math.round(appliedHostDelayMs);
        return Math.max(minSafeBufferMs, getBaselineBufferMs() + delayPart + autoPart);
    }

    synchronized int getDesiredTargetBufferMs() {
        int delayPart = controlledFrontMode ? Math.max(0, effectiveDelayMs) : effectiveDelayMs;
        return Math.max(minSafeBufferMs, getBaselineBufferMs() + delayPart + hostAutoDelayMs);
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
        boolean adaptive = customInitialMs > 0 ? customAdaptive : profile.adaptive;
        int initTarget = customInitialMs > 0 ? customInitialMs : profile.initialTargetMs;
        int minTarget = customInitialMs > 0 ? customMinMs : profile.minTargetMs;
        int maxTarget = customInitialMs > 0 ? customMaxMs : profile.maxTargetMs;
        if (!adaptive) {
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
                int maxExtra = maxTarget - initTarget;
                adaptiveExtraMs = Math.min(maxExtra, adaptiveExtraMs + 15);
                lastAdaptationMs = nowMs;
                recomputeEffective();
            }
        } else if (nowMs - lastCleanWindowStartMs >= 20000 && smoothedJitterMs < 12.0 && nowMs - lastAdaptationMs >= 5000) {
            int minExtra = minTarget - initTarget;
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
        double diffHostMs = hostAutoDelayMs - appliedHostDelayMs;
        double slewRate = 0.0;
        if (Math.abs(diffMs) > 1.5 || Math.abs(diffHostMs) > 1.5) {
            double maxStepRate = 0.03; // +-3.0% smooth pitch-safe slew (~30 ms/sec)
            double primaryDiff = Math.abs(diffHostMs) > Math.abs(diffMs) ? diffHostMs : diffMs;
            slewRate = primaryDiff > 0 ? -maxStepRate : maxStepRate;
            if (Math.abs(diffMs) > 1.5) {
                double dU = (diffMs > 0 ? 1.0 : -1.0) * maxStepRate * tickMs;
                appliedDelayMs = Math.abs(dU) >= Math.abs(diffMs) ? effectiveDelayMs : appliedDelayMs + dU;
            } else {
                appliedDelayMs = effectiveDelayMs;
            }
            if (Math.abs(diffHostMs) > 1.5) {
                double dH = (diffHostMs > 0 ? 1.0 : -1.0) * maxStepRate * tickMs;
                appliedHostDelayMs = Math.abs(dH) >= Math.abs(diffHostMs) ? hostAutoDelayMs : appliedHostDelayMs + dH;
            } else {
                appliedHostDelayMs = hostAutoDelayMs;
            }
            playbackRate = 1.0 + slewRate;
            driftPpm = Math.round(slewRate * 1_000_000.0);
            return playbackRate;
        }

        appliedDelayMs = effectiveDelayMs;
        appliedHostDelayMs = hostAutoDelayMs;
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
    synchronized boolean isAdjusting() { return Math.abs(effectiveDelayMs - appliedDelayMs) > 2.0 || Math.abs(hostAutoDelayMs - appliedHostDelayMs) > 2.0; }
    synchronized double getSmoothedJitterMs() { return smoothedJitterMs; }
    synchronized double getPlaybackRate() { return playbackRate; }
    synchronized int getDriftPpm() { return (int) Math.round(driftPpm); }
    synchronized long getFilteredClockOffsetUs() { return filteredClockOffsetUs; }
}

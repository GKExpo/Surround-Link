package online.shardul.surroundlink;

public class AudioEngineTest {
    static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    static byte[] rampBytes(int start, int count) {
        byte[] b = new byte[count * 2];
        for (int i = 0; i < count; i++) {
            short s = (short) ((start + i) % 10000);
            b[i * 2] = (byte) (s & 0xFF);
            b[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return b;
    }

    static void testRingBufferWraparoundAndOverflow() {
        PcmRingBuffer rb = new PcmRingBuffer(48000, 500); // 24000 samples
        rb.setPrebufferGoalSamples(4800); // 100 ms
        short[] out = new short[480];
        // Prebuffer 100 ms
        for (int i = 0; i < 10; i++) {
            rb.writeLittleEndianPcm16(rampBytes(i * 480, 480), 960, 20000);
        }
        check(rb.getAvailableSamples() == 4800, "Expected 4800 prebuffered samples");

        // Wrap around > 3x capacity (75000 samples)
        int realCount = 0;
        for (int i = 10; i < 160; i++) {
            rb.writeLittleEndianPcm16(rampBytes(i * 480, 480), 960, 20000);
            if (rb.readResampled(out, 480, 1.0)) realCount++;
        }
        check(realCount == 150, "Expected continuous playback across wraparound, got " + realCount);
        check(rb.getOverflowSamples() == 0, "Unexpected overflow");

        // Test overflow bounding
        for (int i = 0; i < 40; i++) {
            rb.writeLittleEndianPcm16(rampBytes(i * 480, 480), 960, 9600);
        }
        check(rb.getAvailableSamples() <= 9600, "Overflow bound violated: " + rb.getAvailableSamples());
        check(rb.getOverflowSamples() > 0, "Expected overflow accounting");
    }

    static void testUnderrunConcealmentAndRecovery() {
        PcmRingBuffer rb = new PcmRingBuffer(48000, 1000);
        rb.setPrebufferGoalSamples(2400); // 50 ms
        short[] out = new short[480];

        // Underrun before prebuffer met
        check(!rb.readResampled(out, 480, 1.0), "Should prebuffer before emitting real audio");
        check(rb.getConcealedFrames() == 1, "Expected concealed frame count");

        // Fill prebuffer (5 * 480 = 2400)
        for (int i = 0; i < 5; i++) {
            short[] tone = new short[480];
            java.util.Arrays.fill(tone, (short) 4000);
            rb.writeSamples(tone, 480, 24000);
        }
        check(rb.readResampled(out, 480, 1.0), "Expected playback start after prebuffer");
        check(out[0] < out[239], "Expected smooth fade-in on startup/recovery");

        // Drain into underrun and verify decay-to-zero concealment
        for (int i = 0; i < 6; i++) {
            rb.readResampled(out, 480, 1.0);
        }
        check(!rb.readResampled(out, 480, 1.0), "Expected underrun concealment");
        check(Math.abs(out[479]) <= 10, "Expected smooth decay to silence on underrun");
    }

    static void testDelayControllerAndStability() {
        DelayController dc = new DelayController(StabilityProfile.AUTOMATIC, 0, false);
        check(dc.getTargetBufferMs() == 80, "Automatic base target should be 80 ms");

        // Positive delays (+150, +300, +500 ms)
        dc.setRequestedDelayMs(150);
        check(!dc.isClamped() && dc.getEffectiveDelayMs() == 150, "+150 ms must be exact");
        check(dc.getDesiredTargetBufferMs() == 230, "Expected 230 ms target at +150 ms");
        check(dc.consumePendingReanchor(), "+150 ms jump should request controlled single reanchor");

        dc.setRequestedDelayMs(300);
        check(dc.getEffectiveDelayMs() == 300 && dc.getDesiredTargetBufferMs() == 380, "+300 ms failed");
        dc.consumePendingReanchor();

        dc.setRequestedDelayMs(500);
        check(dc.getEffectiveDelayMs() == 500 && dc.getDesiredTargetBufferMs() == 580, "+500 ms failed");
        dc.consumePendingReanchor();

        // Negative delays in uncontrolled WASAPI mode clamp safely instead of dropping frames
        dc.setRequestedDelayMs(-50);
        check(!dc.isClamped() && dc.getEffectiveDelayMs() == -50, "-50 ms should fit within 80 ms buffer");
        check(dc.getDesiredTargetBufferMs() == 30, "Expected 30 ms safe buffer at -50 ms");

        dc.setRequestedDelayMs(-150);
        check(dc.isClamped() && dc.getEffectiveDelayMs() == -55, "-150 ms must clamp safely at -55 ms");
        check(dc.getDesiredTargetBufferMs() == DelayController.MIN_SAFE_BUFFER_MS, "Safe floor violated");

        dc.setRequestedDelayMs(-200);
        check(dc.isClamped() && dc.getEffectiveDelayMs() == -55, "-200 ms must clamp safely at -55 ms");

        // Controlled front mode allows full -500 ms
        DelayController controlled = new DelayController(StabilityProfile.BALANCED, -500, true);
        check(!controlled.isClamped() && controlled.getEffectiveDelayMs() == -500, "Controlled front allows -500 ms");
        check(controlled.getTargetBufferMs() == 90, "Controlled front keeps safe 90 ms rear buffer");

        // Rapid slider sweep + return to 0 + smooth slewing
        dc.setRequestedDelayMs(0);
        for (int i = 0; i < 600; i++) {
            dc.tick(dc.getTargetBufferMs(), 10);
        }
        check(dc.getAppliedDelayMs() == 0, "Should return cleanly to 0 ms");
        dc.consumePendingReanchor();
        dc.setRequestedDelayMs(40);
        check(!dc.consumePendingReanchor(), "Moderate 40 ms change should slew smoothly without reanchor");
        check(dc.isAdjusting(), "Should report adjusting synchronization during slew");
        for (int i = 0; i < 400; i++) {
            dc.tick(dc.getTargetBufferMs(), 10);
        }
        check(!dc.isAdjusting() && dc.getAppliedDelayMs() == 40, "Slew should converge to 40 ms");

        // Drift PI convergence: sustained excess occupancy -> rate > 1.0; deficit -> rate < 1.0
        double highRate = 1.0;
        for (int i = 0; i < 15; i++) highRate = dc.tick(dc.getTargetBufferMs() + 25.0, 10);
        check(highRate > 1.0 && highRate <= 1.002, "Excess occupancy should speed playback within +-0.2%");
        DelayController dcLow = new DelayController(StabilityProfile.BALANCED, 0, false);
        double lowRate = 1.0;
        for (int i = 0; i < 15; i++) lowRate = dcLow.tick(dcLow.getTargetBufferMs() - 25.0, 10);
        check(lowRate < 1.0 && lowRate >= 0.998, "Deficit occupancy should slow playback within +-0.2%");

        // Clock outlier filtering
        dc.updateClockProbe(50000, 2000);
        dc.updateClockProbe(999999, 80000); // outlier > 40 ms RTT rejected
        check(dc.getFilteredClockOffsetUs() == 50000, "High-RTT clock probe outlier should be rejected");

        // Adaptive jitter hysteresis
        dc.recordNetworkTiming(30.0, 2, 1000);
        dc.recordNetworkTiming(30.0, 4, 4000);
        check(dc.getBaselineBufferMs() > 80, "Sustained jitter/underruns should step up Automatic buffer");
    }

    static void testReplayWindowAndOperatingModes() {
        online.shardul.surroundlink.transport.ReplayWindow rw = new online.shardul.surroundlink.transport.ReplayWindow();
        check(rw.accept(10) == online.shardul.surroundlink.transport.ReplayWindow.ACCEPT_IN_ORDER, "Initial packet");
        check(rw.accept(11) == online.shardul.surroundlink.transport.ReplayWindow.ACCEPT_IN_ORDER, "In-order packet");
        check(rw.accept(11) == online.shardul.surroundlink.transport.ReplayWindow.REJECT_REPLAY_OR_TOO_OLD, "Duplicate replay must be rejected");
        check(rw.accept(15) == online.shardul.surroundlink.transport.ReplayWindow.ACCEPT_IN_ORDER, "Jump to 15 records 3 missing");
        check(rw.getLostCount() == 3, "Expected 3 lost before out-of-order fill");
        check(rw.accept(13) == online.shardul.surroundlink.transport.ReplayWindow.ACCEPT_OUT_OF_ORDER, "In-window OOO accepted");
        check(rw.getLostCount() == 2 && rw.getOutOfOrderCount() == 1, "Lost count decrements when OOO arrives");
        check(rw.accept(13) == online.shardul.surroundlink.transport.ReplayWindow.REJECT_REPLAY_OR_TOO_OLD, "Replay of OOO packet rejected");
        check(rw.accept(100) == online.shardul.surroundlink.transport.ReplayWindow.ACCEPT_IN_ORDER, ">64 shift clears old window");
        check(rw.accept(20) == online.shardul.surroundlink.transport.ReplayWindow.REJECT_REPLAY_OR_TOO_OLD, "Too-old packet rejected");

        DelayController rt = new DelayController(StabilityProfile.AUTOMATIC, 0, true);
        rt.setOperatingMode(OperatingMode.REAL_TIME, true);
        check(rt.getTargetBufferMs() == OperatingMode.REAL_TIME.initialBufferMs, "REAL_TIME uses low initial target");
        rt.setOperatingMode(OperatingMode.GAMING, false);
        rt.setRequestedDelayMs(-100);
        check(rt.getDesiredTargetBufferMs() == DelayController.MIN_LOW_LATENCY_BUFFER_MS, "GAMING low-latency floor is 8 ms");
    }

    public static void main(String[] args) {
        testRingBufferWraparoundAndOverflow();
        testUnderrunConcealmentAndRecovery();
        testDelayControllerAndStability();
        testReplayWindowAndOperatingModes();
        System.out.println("Android audio engine tests passed");
    }
}

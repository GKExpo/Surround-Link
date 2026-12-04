package online.shardul.surroundlink.transport;

/**
 * 64-packet sliding-window replay protector, packet-loss tracker, and out-of-order detector.
 */
public final class ReplayWindow {
    public static final int ACCEPT_IN_ORDER = 0;
    public static final int ACCEPT_OUT_OF_ORDER = 1;
    public static final int REJECT_REPLAY_OR_TOO_OLD = -1;

    private boolean initialized;
    private long highestSeq;
    private long windowMask; // Bit i represents (highestSeq - i) for i in 0..63
    private long receivedCount;
    private long lostCount;
    private long outOfOrderCount;
    private long replayDrops;

    public synchronized int accept(long unsignedSeq) {
        long seq = unsignedSeq & 0xFFFFFFFFL;
        if (!initialized) {
            initialized = true;
            highestSeq = seq;
            windowMask = 1L;
            receivedCount = 1;
            return ACCEPT_IN_ORDER;
        }
        if (seq > highestSeq) {
            long shift = seq - highestSeq;
            if (shift > 1) {
                lostCount += (shift - 1);
            }
            if (shift >= 64) {
                windowMask = 1L;
            } else {
                windowMask = (windowMask << (int) shift) | 1L;
            }
            highestSeq = seq;
            receivedCount++;
            return ACCEPT_IN_ORDER;
        }
        long diff = highestSeq - seq;
        if (diff >= 64) {
            replayDrops++;
            return REJECT_REPLAY_OR_TOO_OLD;
        }
        long bit = 1L << (int) diff;
        if ((windowMask & bit) != 0L) {
            replayDrops++;
            return REJECT_REPLAY_OR_TOO_OLD;
        }
        windowMask |= bit;
        receivedCount++;
        outOfOrderCount++;
        if (lostCount > 0) {
            lostCount--;
        }
        return ACCEPT_OUT_OF_ORDER;
    }

    public synchronized long getHighestSeq() { return highestSeq; }
    public synchronized long getReceivedCount() { return receivedCount; }
    public synchronized long getLostCount() { return lostCount; }
    public synchronized long getOutOfOrderCount() { return outOfOrderCount; }
    public synchronized long getReplayDrops() { return replayDrops; }
}

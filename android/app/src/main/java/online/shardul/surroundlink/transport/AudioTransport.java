package online.shardul.surroundlink.transport;

public interface AudioTransport extends AutoCloseable {
    int CODEC_PCM = 0;
    int CODEC_OPUS = 1;

    final class Packet {
        public long seq;
        public long targetUs;
        public int codec;
        public int flags;
        public byte[] data;
        public int length;
        public boolean controlProbeMarker;
        public long arrivalUs;
    }

    /**
     * Reads next audio frame (or returns false cleanly on EOF).
     * Control-only messages (e.g. legacy SL01 0-byte probe marker) return true with packet.controlProbeMarker = true.
     */
    boolean readNext(Packet out) throws Exception;

    void sendLatencyReport(double hwLatencyMs, double ringOccMs, int ringTargetMs, int underruns, int jitterMs, double rttMs, String backendSummary);
    void requestAsyncClockProbe();

    int getSampleRate();
    int getFrameMs();
    int getCodecId();
    double getRttMs();
    long getClockOffsetUs();
    boolean hasUpdatedClockProbe();
    long getLostPackets();
    long getOutOfOrderPackets();
    long getLateDrops();
    boolean isControlledFrontActive();
    double getFrontHwLatencyMs();
    double getFrontDelayMs();
    default int getHostRearDelayMs() { return 0; }
    String getTransportLabel();

    @Override
    void close();
}

package online.shardul.surroundlink.audio;

public interface AudioOutputBackend extends AutoCloseable {
    boolean start(int sourceSampleRate, int preferredDeviceId, boolean lowLatency, boolean preferExclusive, int burstCountTarget) throws Exception;
    int writePcm16Bytes(byte[] data, int byteLen);
    int writePcm16Shorts(short[] data, int sampleCount);
    void setRingTargets(int targetMs, int maxAllowedMs);
    void setPlaybackRateAndGain(double ratio, float gain);
    void requestReanchor();
    double getRingOccupancyMs();
    double getHardwareLatencyMs();
    int getBufferSizeMs();
    int getUnderruns();
    long getOverflows();
    long getConcealedFrames();
    boolean isPrebuffering();
    String getBackendSummary();
    boolean isNativeCallbackDriven();
    @Override
    void close();
}

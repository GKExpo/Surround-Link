package online.shardul.surroundlink.audio;

public final class OboeAudioBackend implements AudioOutputBackend {
    private static final boolean LIBRARY_LOADED;
    private static final String LOAD_ERROR;

    static {
        boolean ok = false;
        String err = "";
        try {
            System.loadLibrary("surroundlink_native");
            ok = true;
        } catch (Throwable t) {
            err = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        }
        LIBRARY_LOADED = ok;
        LOAD_ERROR = err;
    }

    public static boolean isAvailable() {
        return LIBRARY_LOADED;
    }

    public static String getLoadError() {
        return LOAD_ERROR;
    }

    private long handle;

    public OboeAudioBackend() {
        if (!LIBRARY_LOADED) {
            throw new IllegalStateException("Native Oboe library unavailable: " + LOAD_ERROR);
        }
        this.handle = nativeCreate();
    }

    @Override
    public boolean start(int sourceSampleRate, int preferredDeviceId, boolean lowLatency,
                         boolean preferExclusive, int burstCountTarget) {
        if (handle == 0L) return false;
        return nativeStart(handle, sourceSampleRate, preferredDeviceId, preferExclusive, burstCountTarget);
    }

    @Override
    public int writePcm16Bytes(byte[] data, int byteLen) {
        return handle == 0L ? 0 : nativeWritePcm16Bytes(handle, data, byteLen);
    }

    @Override
    public int writePcm16Shorts(short[] data, int sampleCount) {
        return handle == 0L ? 0 : nativeWritePcm16Shorts(handle, data, sampleCount);
    }

    @Override
    public void setRingTargets(int targetMs, int maxAllowedMs) {
        if (handle != 0L) nativeSetTargets(handle, targetMs, maxAllowedMs);
    }

    @Override
    public void setPlaybackRateAndGain(double ratio, float gain) {
        if (handle != 0L) nativeSetRateAndGain(handle, ratio, gain);
    }

    @Override
    public void requestReanchor() {
        if (handle != 0L) nativeRequestReanchor(handle);
    }

    @Override
    public double getRingOccupancyMs() {
        return handle == 0L ? 0.0 : nativeGetOccupancyMs(handle);
    }

    @Override
    public double getHardwareLatencyMs() {
        return handle == 0L ? 0.0 : nativeGetHardwareLatencyMs(handle);
    }

    @Override
    public int getBufferSizeMs() {
        return handle == 0L ? 0 : nativeGetBufferSizeMs(handle);
    }

    @Override
    public int getUnderruns() {
        return handle == 0L ? 0 : nativeGetUnderruns(handle);
    }

    @Override
    public long getOverflows() {
        return handle == 0L ? 0L : nativeGetOverflows(handle);
    }

    @Override
    public long getConcealedFrames() {
        return handle == 0L ? 0L : nativeGetConcealed(handle);
    }

    @Override
    public boolean isPrebuffering() {
        return handle != 0L && nativeIsPrebuffering(handle);
    }

    @Override
    public String getBackendSummary() {
        return handle == 0L ? "Oboe closed" : nativeGetSummary(handle);
    }

    @Override
    public boolean isNativeCallbackDriven() {
        return true;
    }

    @Override
    public synchronized void close() {
        if (handle != 0L) {
            nativeStop(handle);
            nativeDestroy(handle);
            handle = 0L;
        }
    }

    private static native long nativeCreate();
    private static native void nativeDestroy(long handle);
    private static native boolean nativeStart(long handle, int sourceRate, int preferredDeviceId, boolean exclusiveRequested, int burstCountTarget);
    private static native void nativeStop(long handle);
    private static native int nativeWritePcm16Bytes(long handle, byte[] data, int byteLength);
    private static native int nativeWritePcm16Shorts(long handle, short[] data, int sampleCount);
    private static native void nativeSetTargets(long handle, int targetMs, int maxMs);
    private static native void nativeSetRateAndGain(long handle, double ratio, float gain);
    private static native void nativeRequestReanchor(long handle);
    private static native double nativeGetHardwareLatencyMs(long handle);
    private static native double nativeGetOccupancyMs(long handle);
    private static native int nativeGetBufferSizeMs(long handle);
    private static native int nativeGetUnderruns(long handle);
    private static native long nativeGetOverflows(long handle);
    private static native long nativeGetConcealed(long handle);
    private static native boolean nativeIsPrebuffering(long handle);
    private static native String nativeGetSummary(long handle);
}

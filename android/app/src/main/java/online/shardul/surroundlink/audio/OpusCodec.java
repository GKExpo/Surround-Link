package online.shardul.surroundlink.audio;

public final class OpusCodec implements AutoCloseable {
    public static boolean isAvailable() {
        return OboeAudioBackend.isAvailable();
    }

    public static String getVersion() {
        return isAvailable() ? nativeGetVersion() : "Unavailable";
    }

    private long handle;
    private final int sampleRate;
    private final int channels;

    public OpusCodec(int sampleRate, int channels) {
        if (!isAvailable()) {
            throw new IllegalStateException("Native libopus unavailable: " + OboeAudioBackend.getLoadError());
        }
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.handle = nativeCreateDecoder(sampleRate, channels);
        if (this.handle == 0L) {
            throw new IllegalStateException("Failed to create Opus decoder for " + sampleRate + " Hz");
        }
    }

    public int decode(byte[] packet, int packetLen, short[] outPcm, int frameSamples, boolean fec) {
        if (handle == 0L) return -1;
        return nativeDecode(handle, packet, packetLen, outPcm, frameSamples, fec);
    }

    public int decodePlc(short[] outPcm, int frameSamples) {
        if (handle == 0L) return -1;
        return nativeDecode(handle, null, 0, outPcm, frameSamples, false);
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public int getChannels() {
        return channels;
    }

    @Override
    public synchronized void close() {
        if (handle != 0L) {
            nativeDestroyDecoder(handle);
            handle = 0L;
        }
    }

    private static native long nativeCreateDecoder(int sampleRate, int channels);
    private static native void nativeDestroyDecoder(long handle);
    private static native int nativeDecode(long handle, byte[] packet, int packetLen, short[] pcmOut, int frameSizeSamples, boolean decodeFec);
    private static native String nativeGetVersion();
}

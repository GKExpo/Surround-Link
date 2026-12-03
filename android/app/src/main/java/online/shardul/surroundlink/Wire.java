package online.shardul.surroundlink;

import java.io.DataInputStream;
import java.io.IOException;

final class Wire {
    final int sequence;
    final long target;
    final int size;

    private Wire(int sequence, long target, int size) {
        this.sequence = sequence;
        this.target = target;
        this.size = size;
    }

    static Wire read(DataInputStream in, int expected, int maxBytes) throws IOException {
        int first = in.read();
        if (first < 0) return null;
        int sequence = (first << 24) | (in.readUnsignedByte() << 16) | in.readUnsignedShort();
        long target = in.readLong();
        int size = in.readUnsignedShort();
        if (sequence != expected || size > maxBytes || (size & 1) != 0 ||
                (size == 0 ? target != 0 : target <= 0))
            throw new IOException("Invalid frame header or sequence");
        return new Wire(sequence, target, size);
    }

    static long phoneOffset(long phoneSend, long hostReceive, long hostSend, long phoneReceive) {
        return ((phoneSend - hostReceive) + (phoneReceive - hostSend)) / 2;
    }
}

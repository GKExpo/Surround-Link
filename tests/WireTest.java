package online.shardul.surroundlink;

import java.io.*;

public class WireTest {
    static DataInputStream hex(String s) {
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte)Integer.parseInt(s.substring(2*i, 2*i+2), 16);
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static void reject(String s) throws Exception {
        try { Wire.read(hex(s), 0, 960); } catch (IOException expected) { return; }
        throw new AssertionError("Accepted malformed frame");
    }
    public static void main(String[] args) throws Exception {
        Wire w = Wire.read(hex("ffffffff00000000000f424003c0"), -1, 960);
        check(w.sequence == -1 && w.target == 1000000 && w.size == 960);
        check(Wire.read(hex("0000000000000000000000000000"), 0, 960).size == 0);
        check(Wire.read(hex(""), 0, 960) == null);
        reject("0000");
        reject("0000000100000000000000010002");
        reject("0000000000000000000000010003");
        reject("000000000000000000000001ffff");
        reject("0000000000000000000000010000");
        check(Wire.phoneOffset(50000, 1000, 1200, 50400) == 49100);
        System.out.println("Android wire format and clock fixtures passed");
    }
}

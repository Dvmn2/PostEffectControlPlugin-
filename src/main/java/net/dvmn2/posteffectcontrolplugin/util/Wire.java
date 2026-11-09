package net.dvmn2.posteffectcontrolplugin.util;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Binary encoding shared with the client mod: VarInt, VarLong and length-prefixed UTF-8 strings.
 */
public final class Wire {

    private static final int VAR_INT_MAX_SHIFT = 28;
    private static final int VAR_LONG_MAX_SHIFT = 63;
    private static final int SEGMENT_BITS = 0x7F;
    private static final int BITS_PER_SEGMENT = 7;
    private static final int CONTINUE_BIT = 0x80;

    private Wire() {
    }

    /**
     * Writes a VarInt (1-5 bytes).
     */
    public static void writeVarInt(DataOutput out, int value) throws IOException {
        int remaining = value;
        while ((remaining & ~SEGMENT_BITS) != 0) {
            out.writeByte((remaining & SEGMENT_BITS) | CONTINUE_BIT);
            remaining >>>= BITS_PER_SEGMENT;
        }
        out.writeByte(remaining);
    }

    /**
     * Writes a VarLong (1-10 bytes).
     */
    public static void writeVarLong(DataOutput out, long value) throws IOException {
        long remaining = value;
        while ((remaining & ~((long) SEGMENT_BITS)) != 0L) {
            out.writeByte((int) ((remaining & SEGMENT_BITS) | CONTINUE_BIT));
            remaining >>>= BITS_PER_SEGMENT;
        }
        out.writeByte((int) remaining);
    }

    /**
     * Writes a string as a VarInt byte length followed by UTF-8 bytes.
     */
    public static void writeString(DataOutput out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    /**
     * Reads a VarInt; fails when it is longer than 5 bytes.
     */
    public static int readVarInt(DataInput in) throws IOException {
        int result = 0;
        int shift = 0;
        while (true) {
            int current = in.readUnsignedByte();
            result |= (current & SEGMENT_BITS) << shift;
            if ((current & CONTINUE_BIT) == 0) {
                return result;
            }
            shift += BITS_PER_SEGMENT;
            if (shift > VAR_INT_MAX_SHIFT) {
                throw new IOException("VarInt is too long");
            }
        }
    }

    /**
     * Reads a VarLong; fails when it is longer than 10 bytes.
     */
    public static long readVarLong(DataInput in) throws IOException {
        long result = 0L;
        int shift = 0;
        while (true) {
            int current = in.readUnsignedByte();
            result |= (long) (current & SEGMENT_BITS) << shift;
            if ((current & CONTINUE_BIT) == 0) {
                return result;
            }
            shift += BITS_PER_SEGMENT;
            if (shift > VAR_LONG_MAX_SHIFT) {
                throw new IOException("VarLong is too long");
            }
        }
    }

    /**
     * Reads a string whose encoded length must not exceed {@code maxBytes}.
     */
    public static String readString(DataInput in, int maxBytes) throws IOException {
        int length = readVarInt(in);
        if (length < 0 || length > maxBytes) {
            throw new IOException("String length " + length + " exceeds " + maxBytes);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}

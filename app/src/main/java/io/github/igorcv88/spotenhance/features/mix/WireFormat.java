package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Reads and edits encoded protobuf messages; unreadable input throws IllegalArgumentException. */
public final class WireFormat {
    private WireFormat() {}

    public interface Edit {
        /** Returns the new content of a length-delimited field, or null to drop the field. */
        byte[] apply(int field, byte[] value);
    }

    public static byte[] rewrite(byte[] message, Edit edit) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(message.length + 64);
        int[] position = {0};
        while (position[0] < message.length) {
            int start = position[0];
            long tag = readVarint(message, position);
            if ((tag & 7) == 2) {
                long length = readVarint(message, position);
                if (length < 0 || length > message.length - position[0]) throw new IllegalArgumentException("truncated");
                byte[] value = new byte[(int) length];
                System.arraycopy(message, position[0], value, 0, value.length);
                position[0] += value.length;
                byte[] edited = edit.apply((int) (tag >>> 3), value);
                if (edited == null) continue;
                writeVarint(out, tag);
                writeVarint(out, edited.length);
                out.write(edited, 0, edited.length);
            } else {
                switch ((int) (tag & 7)) {
                    case 0 -> readVarint(message, position);
                    case 1 -> position[0] += 8;
                    case 5 -> position[0] += 4;
                    default -> throw new IllegalArgumentException("wire type");
                }
                if (position[0] > message.length) throw new IllegalArgumentException("truncated");
                out.write(message, start, position[0] - start);
            }
        }
        return out.toByteArray();
    }

    /** Returns the last value of a varint field, or the fallback when it is absent. */
    static long varint(byte[] message, int field, long fallback) {
        long found = fallback;
        int[] position = {0};
        while (position[0] < message.length) {
            long tag = readVarint(message, position);
            if ((tag & 7) == 0) {
                long value = readVarint(message, position);
                if (tag >>> 3 == field) found = value;
            } else {
                skip(message, position, (int) (tag & 7));
            }
        }
        return found;
    }

    /** Returns the last value of a float field, or 0 when it is absent. */
    static float float32(byte[] message, int field) {
        float found = 0;
        int[] position = {0};
        while (position[0] < message.length) {
            long tag = readVarint(message, position);
            int start = position[0];
            skip(message, position, (int) (tag & 7));
            if (tag >>> 3 == field && (tag & 7) == 5) {
                found = ByteBuffer.wrap(message, start, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
            }
        }
        return found;
    }

    /** Returns the last content of a text field, or null when it is absent. */
    public static String text(byte[] message, int field) {
        String[] found = {null};
        rewrite(message, (number, value) -> {
            if (number == field) found[0] = new String(value, StandardCharsets.UTF_8);
            return value;
        });
        return found[0];
    }

    private static void skip(byte[] message, int[] position, int wireType) {
        switch (wireType) {
            case 0 -> readVarint(message, position);
            case 1 -> position[0] += 8;
            case 2 -> {
                long length = readVarint(message, position);
                if (length < 0 || length > message.length - position[0]) throw new IllegalArgumentException("truncated");
                position[0] += (int) length;
            }
            case 5 -> position[0] += 4;
            default -> throw new IllegalArgumentException("wire type");
        }
        if (position[0] > message.length) throw new IllegalArgumentException("truncated");
    }

    private static long readVarint(byte[] source, int[] position) {
        long value = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (position[0] >= source.length) throw new IllegalArgumentException("truncated");
            byte next = source[position[0]++];
            value |= (next & 0x7fL) << shift;
            if (next >= 0) return value;
        }
        throw new IllegalArgumentException("varint");
    }

    static void writeFloat32(ByteArrayOutputStream out, int field, float value) {
        writeVarint(out, (long) field << 3 | 5);
        out.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array());
    }

    static void writeNumber(ByteArrayOutputStream out, int field, long value) {
        writeVarint(out, (long) field << 3);
        writeVarint(out, value);
    }

    static void writeDouble(ByteArrayOutputStream out, int field, double value) {
        writeVarint(out, (long) field << 3 | 1);
        out.writeBytes(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(value).array());
    }

    static void writeBytes(ByteArrayOutputStream out, int field, byte[] value) {
        writeVarint(out, (long) field << 3 | 2);
        writeVarint(out, value.length);
        out.writeBytes(value);
    }

    static void writeText(ByteArrayOutputStream out, int field, String value) {
        if (value != null) writeBytes(out, field, value.getBytes(StandardCharsets.UTF_8));
    }

    static void writeVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) (value & 0x7f | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }
}

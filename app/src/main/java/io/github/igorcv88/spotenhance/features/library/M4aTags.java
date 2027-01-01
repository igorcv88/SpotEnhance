package io.github.igorcv88.spotenhance.features.library;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Title, artist, album and cover of an M4A file. The platform can read but not write them. */
record M4aTags(String title, String artist, String album, byte[] cover) {
    private static final int JPEG = 13;
    private static final int PNG = 14;
    private static final int TEXT = 1;
    private static final long MAX_HEADER = 32L << 20;

    /** Copies an M4A file without tags and adds these. */
    void write(File source, OutputStream out) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(source, "r")) {
            long audio = -1;
            long header = -1;
            for (long at = 0; at < in.length(); ) {
                long[] box = box(in, at);
                if (box[0] == type("mdat") && audio < 0) audio = at;
                if (box[0] == type("moov")) header = at;
                at += box[1];
            }
            if (audio < 0 || header < 0) throw new IOException("Incomplete M4A file");
            long size = box(in, header)[1];
            if (size > MAX_HEADER) throw new IOException("Unexpected M4A header");
            byte[] old = new byte[(int) size - 8];
            in.seek(header + 8);
            in.readFully(old);
            byte[] kept = without(old, type("udta"));
            byte[] tags = box("udta", box("meta", new byte[4], handler(), box("ilst", entries())));
            byte[] changed = box("moov", kept, tags);
            // The header lists where the audio is in the file.
            if (header < audio) shift(ByteBuffer.wrap(changed), 8, changed.length, changed.length - size);
            copy(in, 0, header, out);
            out.write(changed);
            copy(in, header + size, in.length(), out);
        }
    }

    private byte[] entries() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        text(out, "\u00a9nam", title);
        text(out, "\u00a9ART", artist);
        text(out, "\u00a9alb", album);
        if (cover != null && cover.length > 4) {
            out.writeBytes(box("covr", data(cover[0] == (byte) 0x89 ? PNG : JPEG, cover)));
        }
        return out.toByteArray();
    }

    private static void text(ByteArrayOutputStream out, String name, String value) {
        if (value != null && !value.isBlank()) {
            out.writeBytes(box(name, data(TEXT, value.getBytes(StandardCharsets.UTF_8))));
        }
    }

    private static byte[] data(int kind, byte[] value) {
        return box("data", ByteBuffer.allocate(8).putInt(kind).array(), value);
    }

    private static byte[] handler() {
        return box("hdlr", ByteBuffer.allocate(25).putInt(8, type("mdir")).putInt(12, type("appl")).array());
    }

    private static byte[] box(String name, byte[]... parts) {
        int size = 8;
        for (byte[] part : parts) size += part.length;
        ByteBuffer out = ByteBuffer.allocate(size).putInt(size).putInt(type(name));
        for (byte[] part : parts) out.put(part);
        return out.array();
    }

    private static int type(String name) {
        return ByteBuffer.wrap(name.getBytes(StandardCharsets.ISO_8859_1)).getInt();
    }

    private static byte[] without(byte[] boxes, int removed) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer in = ByteBuffer.wrap(boxes);
        for (int at = 0; at < boxes.length; ) {
            int size = size(in, at, boxes.length);
            if (in.getInt(at + 4) != removed) out.writeBytes(Arrays.copyOfRange(boxes, at, at + size));
            at += size;
        }
        return out.toByteArray();
    }

    /** Moves the chunk offsets of all tracks. */
    private static void shift(ByteBuffer boxes, int from, int to, long distance) throws IOException {
        for (int at = from; at < to; ) {
            int size = size(boxes, at, to);
            int name = boxes.getInt(at + 4);
            if (name == type("trak") || name == type("mdia") || name == type("minf") || name == type("stbl")) {
                shift(boxes, at + 8, at + size, distance);
            } else if (name == type("stco") || name == type("co64")) {
                int width = name == type("stco") ? 4 : 8;
                int count = boxes.getInt(at + 12);
                if (count < 0 || 16 + (long) count * width > size) throw new IOException("Damaged M4A header");
                for (int i = 0, entry = at + 16; i < count; i++, entry += width) {
                    if (width == 8) boxes.putLong(entry, boxes.getLong(entry) + distance);
                    else boxes.putInt(entry, Math.toIntExact(Integer.toUnsignedLong(boxes.getInt(entry)) + distance));
                }
            }
            at += size;
        }
    }

    private static int size(ByteBuffer boxes, int at, int end) throws IOException {
        int size = end - at < 8 ? 0 : boxes.getInt(at);
        if (size < 8 || size > end - at) throw new IOException("Damaged M4A header");
        return size;
    }

    /** Returns the type and the full size of a box of the file. */
    private static long[] box(RandomAccessFile in, long at) throws IOException {
        in.seek(at);
        long size = Integer.toUnsignedLong(in.readInt());
        int name = in.readInt();
        if (size == 1) size = in.readLong();
        else if (size == 0) size = in.length() - at;
        if (size < 8 || size > in.length() - at) throw new IOException("Damaged M4A file");
        return new long[]{name, size};
    }

    private static void copy(RandomAccessFile in, long from, long to, OutputStream out) throws IOException {
        byte[] buffer = new byte[1 << 16];
        in.seek(from);
        for (long left = to - from; left > 0; ) {
            int count = in.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (count < 0) throw new EOFException();
            out.write(buffer, 0, count);
            left -= count;
        }
    }
}

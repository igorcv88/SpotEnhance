package io.github.igorcv88.spotenhance.features.library;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class M4aTagsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static byte[] box(String name, byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] part : parts) body.writeBytes(part);
        return ByteBuffer.allocate(8 + body.size()).putInt(8 + body.size())
                .put(name.getBytes(StandardCharsets.ISO_8859_1)).put(body.toByteArray()).array();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.writeBytes(part);
        return all.toByteArray();
    }

    private static byte[] header(int offset) {
        byte[] chunks = box("stco", ByteBuffer.allocate(12).putInt(4, 1).putInt(8, offset).array());
        return box("moov", box("mvhd", new byte[20]), box("udta", new byte[9]),
                box("trak", box("mdia", box("minf", box("stbl", chunks)))));
    }

    private byte[] tag(byte[] file) throws IOException {
        File source = folder.newFile();
        Files.write(source.toPath(), file);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new M4aTags("T\u00edtulo", "Artist", null, new byte[]{(byte) 0xff, (byte) 0xd8, 1, 2, 3}).write(source, out);
        return out.toByteArray();
    }

    private static int find(byte[] file, String text) {
        return new String(file, StandardCharsets.ISO_8859_1).indexOf(text);
    }

    private static void assertAudioFound(byte[] file) {
        int offset = ByteBuffer.wrap(file).getInt(find(file, "stco") + 12);
        assertEquals("AUDIO", new String(file, offset, 5, StandardCharsets.ISO_8859_1));
        ByteBuffer boxes = ByteBuffer.wrap(file);
        int at = 0;
        while (at < file.length) at += boxes.getInt(at);
        assertEquals(file.length, at);
    }

    @Test
    public void addsTagsToAHeaderAfterTheAudio() throws IOException {
        byte[] type = box("ftyp", new byte[8]);
        byte[] result = tag(join(type, box("mdat", "AUDIO".getBytes()), header(type.length + 8)));
        assertAudioFound(result);
        byte[] title = box("data", new byte[]{0, 0, 0, 1, 0, 0, 0, 0}, "T\u00edtulo".getBytes(StandardCharsets.UTF_8));
        assertTrue(find(result, new String(title, StandardCharsets.ISO_8859_1)) > 0);
        assertTrue(find(result, "covr") > 0);
        assertEquals(-1, find(result, "\u00a9alb"));
        assertEquals(find(result, "udta"), new String(result, StandardCharsets.ISO_8859_1).lastIndexOf("udta"));
    }

    @Test
    public void movesTheAudioOffsetsWhenTheHeaderComesFirst() throws IOException {
        byte[] type = box("ftyp", new byte[8]);
        int offset = type.length + header(0).length + 8;
        assertAudioFound(tag(join(type, header(offset), box("mdat", "AUDIO".getBytes()))));
    }

    @Test
    public void refusesDamagedFiles() {
        assertThrows(IOException.class, () -> tag(box("ftyp", new byte[8])));
        assertThrows(IOException.class, () -> tag(new byte[]{0, 0, 1, 0, 1, 2, 3, 4}));
    }

    @Test
    public void namesCopiesAfterTheTitleOrTheFile() {
        assertEquals("Song 44k", LibraryCopier.title(" Song ", "x.mp3"));
        assertEquals("x.y 44k", LibraryCopier.title(" ", "x.y.mp3"));
        assertEquals("a_b_c 44k.m4a", LibraryCopier.fileName("a/b:c 44k"));
        assertEquals(124, LibraryCopier.fileName("x".repeat(300)).length());
    }
}

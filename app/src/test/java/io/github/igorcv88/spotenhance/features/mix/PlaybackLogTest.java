package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class PlaybackLogTest {
    private final List<String> lines = new ArrayList<>();
    private final PlaybackLog log = new PlaybackLog(lines::add);

    @Test
    public void showsMixValuesOnceAndNamesTheRest() {
        PlaybackLog.Track track = new PlaybackLog.Track("spotify:track:a", "u1", "context",
                Map.of("title", "Secret", "automix.auto_transition_recipe", "x".repeat(70)));
        for (int i = 0; i < 3; i++) log.onState("spotify:playlist:p", Map.of("mix", "true"), "r" + i, 9, List.of(track, track));
        log.onState("spotify:mixing:preview", Map.of(), "r", 0, List.of(track));
        log.onState("spotify:playlist:p", Map.of(), "r", 0, List.of(new PlaybackLog.Track("a", "u", "automix/preview", Map.of())));
        assertEquals(3, lines.size());
        assertTrue(lines.get(0), lines.get(0).contains("{mix=true} [] revision=r0 next=9"));
        assertTrue(lines.get(1), lines.get(1).contains("now spotify:track:a uid=u1 by=context"));
        assertTrue(lines.get(2), lines.get(2).contains("...(70)} [title]"));
    }

    @Test
    public void describesAPlayRequest() {
        byte[] entry = join(field(1, "item.speed"), field(2, "1.0"));
        byte[] track = join(field(1, "spotify:track:a"), field(2, "u1"), field(3, entry));
        byte[] context = join(field(1, field(1, track)), field(3, "spotify:playlist:p"), field(4, "context://p"));
        log.onPlay(field(1, field(1, context)));
        assertEquals(List.of("play request spotify:playlist:p url=context://p pages=1 tracks=1 {} []",
                "  asks spotify:track:a uid=u1 {item.speed=1.0} []"), lines);
    }

    private static byte[] field(int number, String value) {
        return field(number, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] field(int number, byte[] value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WireFormat.writeVarint(out, (long) number << 3 | 2);
        WireFormat.writeVarint(out, value.length);
        out.writeBytes(value);
        return out.toByteArray();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }
}

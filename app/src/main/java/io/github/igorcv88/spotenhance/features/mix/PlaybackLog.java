package io.github.igorcv88.spotenhance.features.mix;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

/** Shows how transitions reach the player in normal playback. Reads only. */
final class PlaybackLog {
    record Track(String uri, String uid, String provider, Map<?, ?> metadata) {
        /** Previews of the editor replace the queue for a moment. */
        boolean isPreview() {
            return provider != null && provider.startsWith(PREVIEW_PROVIDER);
        }
    }

    static final int SHOWN_TRACKS = 4;
    private static final int MAX_LINES = 60;
    private static final int MAX_VALUE = 60;
    private static final String PREVIEW_PROVIDER = "automix/";
    private static final String PREVIEW_CONTEXT = "spotify:mixing:preview";

    private final Consumer<String> log;
    private int remaining = MAX_LINES;
    private String last;

    PlaybackLog(Consumer<String> log) {
        this.log = log;
    }

    /** @param tracks the current track followed by the next ones */
    synchronized void onState(String contextUri, Map<?, ?> contextMetadata, String revision, int nextCount, List<Track> tracks) {
        if (remaining <= 0 || PREVIEW_CONTEXT.equals(contextUri)
                || tracks.get(0).isPreview()) return;
        List<String> lines = new ArrayList<>();
        lines.add("playing from " + contextUri + " " + mixValues(contextMetadata));
        for (Track track : tracks) {
            lines.add((lines.size() == 1 ? "  now " : "  next ") + track.uri() + " uid=" + track.uid() + " by="
                    + track.provider() + " " + mixValues(track.metadata()));
        }
        String state = String.join("\n", lines);
        if (state.equals(last)) return;
        last = state;
        remaining--;
        log.accept(lines.get(0) + " revision=" + revision + " next=" + nextCount);
        for (String line : lines.subList(1, lines.size())) log.accept(line);
    }

    /** Describes an encoded request to play. */
    synchronized void onPlay(byte[] request) {
        if (remaining <= 0) return;
        remaining--;
        WireFormat.rewrite(request, (field, prepare) -> {
            if (field == 1) {
                WireFormat.rewrite(prepare, (part, context) -> {
                    if (part == 1) describeContext(context);
                    return context;
                });
            }
            return prepare;
        });
    }

    private void describeContext(byte[] context) {
        Map<String, String> metadata = new TreeMap<>();
        List<String> tracks = new ArrayList<>();
        int[] counts = new int[2];
        WireFormat.rewrite(context, (field, value) -> {
            if (field == 2) metadata.put(WireFormat.text(value, 1), WireFormat.text(value, 2));
            if (field != 1) return value;
            counts[0]++;
            WireFormat.rewrite(value, (part, track) -> {
                if (part == 1 && counts[1]++ < SHOWN_TRACKS) tracks.add(describeTrack(track));
                return track;
            });
            return value;
        });
        log.accept("play request " + WireFormat.text(context, 3) + " url=" + WireFormat.text(context, 4)
                + " pages=" + counts[0] + " tracks=" + counts[1] + " " + mixValues(metadata));
        for (String track : tracks) log.accept("  asks " + track);
    }

    private static String describeTrack(byte[] track) {
        Map<String, String> metadata = new TreeMap<>();
        WireFormat.rewrite(track, (field, value) -> {
            if (field == 3) metadata.put(WireFormat.text(value, 1), WireFormat.text(value, 2));
            return value;
        });
        return WireFormat.text(track, 1) + " uid=" + WireFormat.text(track, 2) + " " + mixValues(metadata);
    }

    /** Values of playback and mix keys; other keys are only named, so titles stay out of the log. */
    private static String mixValues(Map<?, ?> metadata) {
        if (metadata == null) return "{}";
        Map<String, String> kept = new TreeMap<>();
        Set<String> others = new TreeSet<>();
        metadata.forEach((name, content) -> {
            String key = String.valueOf(name);
            String value = String.valueOf(content);
            if (key.contains("mix") || key.contains("transition") || key.startsWith("audio.") || key.contains("speed")) {
                kept.put(key, value.length() <= MAX_VALUE ? value
                        : value.substring(0, MAX_VALUE) + "...(" + value.length() + ")");
            } else {
                others.add(key);
            }
        });
        return kept + " " + others;
    }
}

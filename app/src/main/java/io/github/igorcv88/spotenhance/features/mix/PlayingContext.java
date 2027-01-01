package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Rebuilds the playlist that is playing from the player's state, and encodes an update of it. */
final class PlayingContext {
    private static final String CONTEXT = "context";
    /** Describe the moment of playback, not the track. */
    private static final Set<String> MOMENTARY = Set.of("position", "track_player", "playback_speed", "provider",
            "context_uri", "requested_uri");

    private PlayingContext() {}

    /**
     * Returns the tracks in playlist order, or null when they are not all known. An update replaces the whole
     * list, so a missing track would be lost for this playback. While the playlist repeats, the next tracks
     * already hold all others; the list then starts with the current track, which is the same circle.
     *
     * @param total the number of tracks in the playlist
     */
    static List<PlaybackLog.Track> order(PlaybackLog.Track current, List<PlaybackLog.Track> next,
            List<PlaybackLog.Track> previous, int total) {
        Set<String> seen = new HashSet<>();
        List<PlaybackLog.Track> fromCurrent = new ArrayList<>();
        if (!add(fromCurrent, seen, List.of(current)) || !add(fromCurrent, seen, next)) return null;
        List<PlaybackLog.Track> tracks = new ArrayList<>();
        if (!add(tracks, seen, previous)) return null;
        tracks.addAll(fromCurrent);
        return tracks.size() == total ? tracks : null;
    }

    private static boolean add(List<PlaybackLog.Track> target, Set<String> seen, List<PlaybackLog.Track> tracks) {
        for (PlaybackLog.Track track : tracks) {
            if (!CONTEXT.equals(track.provider()) || track.uid() == null || track.uid().isEmpty()) return false;
            if (seen.add(track.uid())) target.add(track);
        }
        return true;
    }

    /** Encodes an {@code UpdateContextRequest} with new metadata for the tracks at the given places. */
    static byte[] update(String session, String uri, String url, Map<?, ?> metadata, List<PlaybackLog.Track> tracks,
            Map<Integer, Map<Object, Object>> changes) {
        ByteArrayOutputStream page = new ByteArrayOutputStream();
        for (int i = 0; i < tracks.size(); i++) {
            PlaybackLog.Track track = tracks.get(i);
            ByteArrayOutputStream encoded = new ByteArrayOutputStream();
            WireFormat.writeText(encoded, 1, track.uri());
            WireFormat.writeText(encoded, 2, track.uid());
            writeEntries(encoded, 3, changes.containsKey(i) ? changes.get(i) : track.metadata());
            WireFormat.writeBytes(page, 1, encoded.toByteArray());
        }
        ByteArrayOutputStream context = new ByteArrayOutputStream();
        WireFormat.writeBytes(context, 1, page.toByteArray());
        writeEntries(context, 2, metadata);
        WireFormat.writeText(context, 3, uri);
        WireFormat.writeText(context, 4, url);
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        WireFormat.writeText(request, 1, session);
        WireFormat.writeBytes(request, 2, context.toByteArray());
        return request.toByteArray();
    }

    private static void writeEntries(ByteArrayOutputStream out, int field, Map<?, ?> metadata) {
        if (metadata == null) return;
        metadata.forEach((key, value) -> {
            String name = String.valueOf(key);
            if (MOMENTARY.contains(name) || name.startsWith("audio.") || value == null) return;
            ByteArrayOutputStream entry = new ByteArrayOutputStream();
            WireFormat.writeText(entry, 1, name);
            WireFormat.writeText(entry, 2, String.valueOf(value));
            WireFormat.writeBytes(out, field, entry.toByteArray());
        });
    }
}

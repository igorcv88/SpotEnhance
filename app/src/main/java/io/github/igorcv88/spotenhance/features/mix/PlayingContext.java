package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Rebuilds the playlist that is playing from the player's state, and encodes a request to play it. */
final class PlayingContext {
    /** Playlists always go to the list engine, which ignores track metadata, so ours needs another address. */
    static final String OWN = "spotify:internal:local-mix:";
    private static final String CONTEXT = "context";
    /** Describe the moment or the engine of playback, not the content. */
    private static final Set<String> MOMENTARY = Set.of("position", "track_player", "playback_speed", "provider",
            "context_uri", "requested_uri", "player.arch", "initiated_from_list_play_esperanto",
            "playlist_volatile_context_id");

    private PlayingContext() {}

    /**
     * Returns the tracks in playlist order, or null when they are not all known. A request replaces the whole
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

    /** Where playback goes on, and who started it. */
    record Start(String uid, String uri, long positionMs, boolean repeating, String feature, String featureVersion,
            String viewUri) {}

    /** Encodes a {@code PlayRequest} for the same playlist, with new metadata for the tracks at the given places. */
    static byte[] play(Start start, String uri, Map<?, ?> metadata, List<PlaybackLog.Track> tracks,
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
        WireFormat.writeText(context, 3, own(uri));

        ByteArrayOutputStream track = new ByteArrayOutputStream();
        WireFormat.writeText(track, 3, start.uid());
        WireFormat.writeText(track, 4, start.uri());
        ByteArrayOutputStream overrides = new ByteArrayOutputStream();
        WireFormat.writeBytes(overrides, 1, number(0));
        WireFormat.writeBytes(overrides, 2, number(start.repeating() ? 1 : 0));
        ByteArrayOutputStream options = new ByteArrayOutputStream();
        WireFormat.writeBytes(options, 3, track.toByteArray());
        WireFormat.writeBytes(options, 4, number(Math.max(0, start.positionMs())));
        WireFormat.writeBytes(options, 7, overrides.toByteArray());

        ByteArrayOutputStream origin = new ByteArrayOutputStream();
        WireFormat.writeText(origin, 1, start.feature());
        WireFormat.writeText(origin, 2, start.featureVersion());
        WireFormat.writeText(origin, 3, start.viewUri());

        ByteArrayOutputStream prepare = new ByteArrayOutputStream();
        WireFormat.writeBytes(prepare, 1, context.toByteArray());
        WireFormat.writeBytes(prepare, 2, options.toByteArray());
        WireFormat.writeBytes(prepare, 3, origin.toByteArray());
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        WireFormat.writeBytes(request, 1, prepare.toByteArray());
        return request.toByteArray();
    }

    static String own(String uri) {
        return uri.startsWith(OWN) ? uri : OWN + uri.substring(uri.lastIndexOf(':') + 1);
    }

    /** An {@code OptionalInt64} or {@code OptionalBoolean}. */
    private static byte[] number(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WireFormat.writeVarint(out, 1 << 3);
        WireFormat.writeVarint(out, value);
        return out.toByteArray();
    }

    private static void writeEntries(ByteArrayOutputStream out, int field, Map<?, ?> metadata) {
        if (metadata == null) return;
        metadata.forEach((key, value) -> {
            String name = String.valueOf(key);
            if (MOMENTARY.contains(name) || value == null) return;
            ByteArrayOutputStream entry = new ByteArrayOutputStream();
            WireFormat.writeText(entry, 1, name);
            WireFormat.writeText(entry, 2, String.valueOf(value));
            WireFormat.writeBytes(out, field, entry.toByteArray());
        });
    }
}

package io.github.igorcv88.spotenhance.features.mix;

import java.util.List;
import java.util.Locale;

/** Picks the audio file on the phone that a local URI stands for; the URI holds tags, not a path. */
final class LocalFileMatcher {
    /** Spotify rounds the length to seconds and decoders disagree by a little. */
    private static final long TOLERANCE_MS = 2000;

    private LocalFileMatcher() {}

    record Candidate(long id, String title, String artist, String fileName, long durationMs) {}

    /** Returns null when nothing matches or several files match equally well. */
    static Candidate find(String uri, List<Candidate> files) {
        String title = plain(LocalUris.title(uri));
        if (title.isEmpty()) return null;
        String artist = plain(LocalUris.artist(uri));
        long duration = LocalUris.durationMs(uri);
        Candidate best = null;
        int bestScore = 0;
        boolean tied = false;
        for (Candidate file : files) {
            if (duration > 0 && Math.abs(file.durationMs() - duration) > TOLERANCE_MS) continue;
            int score = title.equals(plain(file.title())) ? 2 : title.equals(plain(baseName(file.fileName()))) ? 1 : 0;
            if (score == 0) continue;
            if (!artist.isEmpty() && artist.equals(plain(file.artist()))) score += 2;
            tied = score == bestScore;
            if (score > bestScore) {
                best = file;
                bestScore = score;
            }
        }
        return tied ? null : best;
    }

    private static String baseName(String fileName) {
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String plain(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}

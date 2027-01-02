package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.List;

import io.github.igorcv88.spotenhance.features.mix.LocalFileMatcher.Candidate;

public final class LocalFileMatcherTest {
    private static final String UNTAGGED = "spotify:local:::Sentadinha+de+Mel+44k:165";

    @Test
    public void matchesTheTitleOrTheFileName() {
        Candidate other = new Candidate(1, "Sentadinha de Mel", "<unknown>", "Sentadinha de Mel.mp3", 165_100);
        Candidate titled = new Candidate(2, "Sentadinha de Mel 44k", "<unknown>", "x.mp3", 165_400);
        Candidate named = new Candidate(3, "Tag", null, "Sentadinha de Mel 44k.mp3", 165_400);
        assertEquals(titled, LocalFileMatcher.find(UNTAGGED, List.of(other, titled)));
        assertEquals(named, LocalFileMatcher.find(UNTAGGED, List.of(other, named)));
        assertEquals(titled, LocalFileMatcher.find(UNTAGGED, List.of(named, titled)));
    }

    @Test
    public void artistDecidesBetweenEqualTitles() {
        Candidate one = new Candidate(1, "Intro", "Ana", "1.mp3", 60_000);
        Candidate two = new Candidate(2, "Intro", "Bia", "2.mp3", 60_000);
        assertEquals(two, LocalFileMatcher.find("spotify:local:Bia::Intro:60", List.of(one, two)));
        assertNull(LocalFileMatcher.find("spotify:local:Caio::Intro:60", List.of(one, two)));
    }

    @Test
    public void otherLengthsAndTitlesDoNotMatch() {
        Candidate longer = new Candidate(1, "Sentadinha de Mel 44k", null, "a.mp3", 200_000);
        assertNull(LocalFileMatcher.find(UNTAGGED, List.of(longer)));
        assertNull(LocalFileMatcher.find(UNTAGGED, List.of()));
        assertNull(LocalFileMatcher.find("spotify:local::::165", List.of(new Candidate(1, "", null, null, 165_000))));
    }
}

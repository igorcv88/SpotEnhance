package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public final class StreamReplayTest {
    private final List<String> sent = new ArrayList<>();
    private final StreamReplay streams = new StreamReplay();

    private int replay() throws ReflectiveOperationException {
        return streams.replay((receiver, message) -> sent.add(receiver + "=" + message[0]));
    }

    @Test
    public void deliversTheLastMessageOfChosenStreamsAgain() throws Exception {
        Object chosen = new Object();
        Object silent = new Object();
        Object other = new Object();
        streams.opened(chosen);
        streams.opened(silent);
        String receiver = "screen";
        streams.received(chosen, receiver, new byte[] {1});
        streams.received(chosen, receiver, new byte[] {2});
        streams.received(other, receiver, new byte[] {3});
        assertEquals(1, replay());
        assertEquals(List.of("screen=2"), sent);
    }

    @Test
    public void aReplayThatIsFollowedAgainDoesNotLoop() throws Exception {
        Object chosen = new Object();
        String receiver = "screen";
        streams.opened(chosen);
        streams.received(chosen, receiver, new byte[] {1});
        assertEquals(1, streams.replay((to, message) -> streams.received(chosen, to, message)));
        assertEquals(1, replay());
    }
}

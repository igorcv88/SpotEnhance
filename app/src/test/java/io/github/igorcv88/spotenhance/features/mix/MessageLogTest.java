package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class MessageLogTest {
    private final List<String> log = new ArrayList<>();

    @Test
    public void splitsLongMessagesIntoPartsThatCanBeJoinedAgain() {
        byte[] message = new byte[9000];
        for (int i = 0; i < message.length; i++) message[i] = (byte) (i * 31);
        MessageLog.write(log::add, "answer", message);
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < log.size(); i++) {
            String line = log.get(i);
            assertTrue(line.length() < 3200);
            String prefix = "answer " + (i + 1) + "/" + log.size() + " ";
            assertTrue(line.startsWith(prefix));
            joined.append(line.substring(prefix.length()));
        }
        assertEquals(Base64.getEncoder().encodeToString(message), joined.toString());
    }

    @Test
    public void emptyMessagesAreVisible() {
        MessageLog.write(log::add, "answer", new byte[0]);
        assertEquals(List.of("answer empty"), log);
    }

    @Test
    public void hugeMessagesAreNamedButNotWritten() {
        MessageLog.write(log::add, "answer", new byte[MessageLog.MAX_BYTES + 1]);
        assertEquals(List.of("answer too long: " + (MessageLog.MAX_BYTES + 1) + " bytes"), log);
    }
}

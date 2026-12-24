package io.luna.util.parser.impl;

import engine.bot.coordinator.skill.ScriptFixtures;
import io.luna.game.model.def.ItemExchangeDefinition;
import io.luna.game.model.def.NoteDefinition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that a bad exchange list stops startup.
 *
 * @author cbartram
 */
final class ItemExchangeDefinitionFileParserTest {

    @TempDir
    Path directory;

    @BeforeAll
    static void items() {
        ScriptFixtures.INSTANCE.initialize();
    }

    @Test
    void unknownIdIsRefused() throws IOException {
        assertRefused("[{\"id\": 30000, \"limit\": 5}]", "Unknown exchange item ID: 30000");
        assertRefused("[{\"id\": -1, \"limit\": 5}]", "Unknown exchange item ID: -1");
    }

    @Test
    void entryThatIsNotAnObjectIsRefused() throws IOException {
        for (String entry : new String[] {"null", "5", "[]"}) {
            assertRefused("[{\"id\": 4151, \"limit\": 70}, " + entry + "]", "Exchange entry is not an object: " + entry);
        }
    }

    @Test
    void duplicateIsRefused() throws IOException {
        assertRefused("[{\"id\": 4151, \"limit\": 70}, {\"id\": 4151, \"limit\": 70}]",
                "Duplicate exchange item ID: 4151");
    }

    @Test
    void limitBelowOneIsRefused() throws IOException {
        assertRefused("[{\"id\": 4151, \"limit\": 0}]", "Exchange buy limit must be at least 1: 4151");
        assertRefused("[{\"id\": 4151, \"limit\": -3}]", "Exchange buy limit must be at least 1: 4151");
        assertRefused("[{\"id\": 4151}]", "Exchange item without a buy limit: 4151");
    }

    @Test
    void bankNoteIsRefused() throws Exception {
        try (var note = new NoteDefinition(4152, 4151)) {
            assertRefused("[{\"id\": 4152, \"limit\": 70}]", "Exchange items must not be bank notes: 4152");
        }
    }

    private void assertRefused(String json, String message) throws IOException {
        Path file = Files.writeString(directory.resolve("exchange.jsonc"), json);
        int before = ItemExchangeDefinition.ALL.getSize();
        var failure = assertThrows(RuntimeException.class, () -> new ItemExchangeDefinitionFileParser(file).run());
        assertTrue(failure.getCause() instanceof IllegalArgumentException, failure.toString());
        assertEquals(message, failure.getCause().getMessage());
        assertEquals(before, ItemExchangeDefinition.ALL.getSize());
    }
}

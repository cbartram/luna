package io.luna.game.model.def;

import engine.bot.coordinator.skill.ScriptFixtures;
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks which items the shipped list lets onto the Grand Exchange.
 *
 * @author cbartram
 */
final class ItemExchangeDefinitionTest {

    private static NoteDefinition whipNote;

    private static NoteDefinition teamCapeNote;

    @BeforeAll
    static void load() {
        ScriptFixtures.INSTANCE.initialize();
        whipNote = new NoteDefinition(4152, 4151);
        teamCapeNote = new NoteDefinition(4316, 4315);
        if (ItemExchangeDefinition.ALL.getSize() == 0) {
            new ItemExchangeDefinitionFileParser().run();
        }
    }

    @AfterAll
    static void removeNotes() throws ReflectiveOperationException {
        whipNote.close();
        teamCapeNote.close();
    }

    @Test
    void earnedItemsAndCoinsAreNeverListed() {
        // Fire cape, Barrows gloves, god capes, god staves, Iban's staff, god books, Dramen staff, Tokkul and coins.
        for (int id : new int[] {6570, 7462, 2412, 2413, 2414, 2415, 2416, 2417, 1409, 3840, 3842, 3844, 772, 6529,
                995}) {
            assertTrue(ItemExchangeDefinition.ALL.get(id).isEmpty(), "listed: " + id);
            assertFalse(ItemExchangeDefinition.canTrade(id), "can be traded: " + id);
        }
    }

    @Test
    void exchangeItemsPassWithTheirLimit() {
        assertLimit(4151, 70); // Abyssal whip
        assertLimit(385, 10_000); // Shark
        assertLimit(1511, 15_000); // Logs
        assertLimit(6585, 8); // Amulet of fury
        assertLimit(4708, 15); // Ahrim's hood
    }

    @Test
    void bankNoteAnswersAsItsItem() {
        assertTrue(ItemExchangeDefinition.canTrade(4152));
        assertEquals(ItemExchangeDefinition.find(4151), ItemExchangeDefinition.find(4152));
        assertFalse(ItemExchangeDefinition.canTrade(4315));
        assertFalse(ItemExchangeDefinition.canTrade(4316));
    }

    @Test
    void listedItemThatIsUntradeableIsRefused() {
        // Team-1 cape, elemental shield and silver sickle.
        for (int id : new int[] {4315, 2890, 2961}) {
            assertTrue(ItemExchangeDefinition.ALL.get(id).isPresent(), "not listed: " + id);
            assertFalse(ItemExchangeDefinition.canTrade(id), "can be traded: " + id);
        }
    }

    @Test
    void unknownIdIsRefused() {
        for (int id : new int[] {-1, ItemDefinition.SIZE, Integer.MAX_VALUE}) {
            assertFalse(ItemExchangeDefinition.canTrade(id), "can be traded: " + id);
        }
    }

    @Test
    void dosesOfOnePotionShareOneLimit() {
        Optional<String> prayer = Optional.of("Prayer potion");
        for (int id : new int[] {2434, 139, 141, 143}) {
            assertEquals(prayer, ItemExchangeDefinition.find(id).orElseThrow().group());
        }
        assertEquals(Optional.empty(), ItemExchangeDefinition.find(4151).orElseThrow().group());

        var groups = ItemExchangeDefinition.ALL.stream()
                .filter(definition -> definition.group().isPresent())
                .collect(Collectors.groupingBy(definition -> definition.group().orElseThrow()));
        for (List<ItemExchangeDefinition> doses : groups.values()) {
            assertEquals(4, doses.size(), doses.toString());
            assertEquals(1, doses.stream().map(ItemExchangeDefinition::limit).distinct().count(), doses.toString());
        }
    }

    @Test
    void cheapGoodsAreTaxFree() {
        assertTrue(ItemExchangeDefinition.find(379).orElseThrow().taxFree()); // Lobster
        assertTrue(ItemExchangeDefinition.find(2347).orElseThrow().taxFree()); // Hammer
        assertFalse(ItemExchangeDefinition.find(385).orElseThrow().taxFree()); // Shark
    }

    private static void assertLimit(int id, int limit) {
        assertTrue(ItemExchangeDefinition.canTrade(id), "cannot be traded: " + id);
        assertEquals(limit, ItemExchangeDefinition.find(id).orElseThrow().limit(), "limit of " + id);
    }
}

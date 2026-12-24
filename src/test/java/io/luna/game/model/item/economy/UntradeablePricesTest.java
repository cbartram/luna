package io.luna.game.model.item.economy;

import com.google.gson.reflect.TypeToken;
import engine.bot.coordinator.skill.ScriptFixtures;
import io.luna.game.model.World;
import io.luna.game.model.def.ItemDefinition;
import io.luna.game.model.def.ItemEconomyDefinition;
import io.luna.util.GsonUtils;
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * Tests saved prices of a world in which items have since become untradeable.
 *
 * @author cbartram
 */
class UntradeablePricesTest {

    private static final int LOBSTER = 379;
    private static final int HOLY_BOOK = 3840;

    @TempDir
    Path directory;

    @BeforeAll
    static void fixtures() {
        ScriptFixtures.INSTANCE.initialize();
        if (ItemEconomyDefinition.ALL.getSize() == 0) {
            new ItemEconomyDefinitionFileParser().run();
        }
    }

    @Test
    void noSeedIsOfAnUntradeableItem() {
        for (ItemEconomyDefinition definition : ItemEconomyDefinition.ALL) {
            assertTrue(ItemDefinition.ALL.retrieve(definition.id()).isTradeable(), "seed of " + definition.id());
        }
    }

    @Test
    void oldPricesOfUntradeableItemsAreDroppedWhenTheyLoad() {
        var economy = new WorldEconomy(mock(World.class, RETURNS_DEEP_STUBS));
        economy.prices.putAll(GsonUtils.GSON.fromJson("""
                {"379": {"id": 379, "price": 150.0, "last_price": 150.0, "samples": 3, "last_samples": 2},
                 "3840": {"id": 3840, "price": 25.0, "last_price": 25.0, "samples": 9, "last_samples": 8},
                 "30000": {"id": 30000, "price": 25.0, "last_price": 25.0, "samples": 0, "last_samples": 0}}""",
                new TypeToken<Map<Integer, ItemPriceData>>() {
                }.getType()));

        economy.dropUntradeablePrices();
        assertEquals(Set.of(LOBSTER), economy.getPrices().keySet());
        economy.initializeDefinitions();

        assertEquals(3, economy.getPrices().get(LOBSTER).samples);
        assertFalse(economy.getPrices().containsKey(HOLY_BOOK));
    }

    @Test
    void oldSeedEditsOfUntradeableItemsAreLeftOut() throws Exception {
        Path file = directory.resolve("seeds.json");
        Files.writeString(file, "{\"379\": 500, \"3840\": 500}");
        try {
            EconomySeedOverrides.load(file);
            assertEquals(500, EconomySeedOverrides.get(LOBSTER));
            assertNull(EconomySeedOverrides.get(HOLY_BOOK));
        } finally {
            EconomySeedOverrides.load(directory.resolve("absent.json"));
        }
    }
}

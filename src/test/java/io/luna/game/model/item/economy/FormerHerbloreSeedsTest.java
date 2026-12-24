package io.luna.game.model.item.economy;

import com.google.gson.reflect.TypeToken;
import engine.bot.coordinator.skill.ScriptFixtures;
import io.luna.game.model.World;
import io.luna.game.model.def.ItemEconomyDefinition;
import io.luna.util.GsonUtils;
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * Verifies which saved prices of a running world take over the new Herblore seeds.
 *
 * @author cbartram
 */
class FormerHerbloreSeedsTest {

    private static final int GRIMY_RANARR = 207;
    private static final int RANARR = 257;
    private static final int SNAPE_GRASS = 231;
    private static final int PRAYER_POTION = 2434;
    private static final int LOGS = 1511;

    private WorldEconomy economy;

    @BeforeAll
    static void fixtures() {
        ScriptFixtures.INSTANCE.initialize();
        if (ItemEconomyDefinition.ALL.getSize() == 0) {
            new ItemEconomyDefinitionFileParser().run();
        }
    }

    @BeforeEach
    void setup() {
        economy = new WorldEconomy(mock(World.class, RETURNS_DEEP_STUBS));
    }

    private static int seed(int id) {
        return ItemPriceData.computeInitialPrice(id);
    }

    private void load(String prices) {
        economy.prices.putAll(GsonUtils.GSON.fromJson(prices, new TypeToken<Map<Integer, ItemPriceData>>() {
        }.getType()));
        economy.initializeDefinitions();
    }

    @Test
    void untouchedPricesTakeTheNewSeed() {
        load("""
                {"207": {"id": 207, "price": 25.0, "last_price": 25.0, "samples": 0, "last_samples": 0},
                 "2434": {"id": 2434, "price": 190.0, "last_price": 190.0, "samples": 0, "last_samples": 0}}""");

        assertTrue(seed(GRIMY_RANARR) > 25);
        assertEquals(seed(GRIMY_RANARR), economy.getPrices().get(GRIMY_RANARR).price);
        assertEquals(seed(PRAYER_POTION), economy.getPrices().get(PRAYER_POTION).price);
        assertEquals(0, economy.getPrices().get(GRIMY_RANARR).samples);
    }

    @Test
    void tradedAndEditedPricesStay() {
        load("""
                {"257": {"id": 257, "price": 25.0, "last_price": 25.0, "samples": 33, "last_samples": 32},
                 "231": {"id": 231, "price": 90.0, "last_price": 90.0, "samples": 0, "last_samples": 0},
                 "1511": {"id": 1511, "price": 25.0, "last_price": 25.0, "samples": 0, "last_samples": 0}}""");

        assertEquals(25.0, economy.getPrices().get(RANARR).price);
        assertEquals(33, economy.getPrices().get(RANARR).samples);
        assertEquals(90.0, economy.getPrices().get(SNAPE_GRASS).price);
        assertEquals(25.0, economy.getPrices().get(LOGS).price);
    }

    @Test
    void everyListedItemHasADifferentSeedNow() {
        var ids = new HashSet<Integer>();
        for (int[] former : FormerHerbloreSeeds.PRICES) {
            assertTrue(ids.add(former[0]), "listed twice: " + former[0]);
            assertNotEquals(former[1], seed(former[0]), "item " + former[0]);
        }
    }
}

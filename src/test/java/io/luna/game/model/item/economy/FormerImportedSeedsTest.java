package io.luna.game.model.item.economy;

import com.google.gson.reflect.TypeToken;
import engine.bot.coordinator.skill.ScriptFixtures;
import io.luna.game.model.World;
import io.luna.game.model.def.ItemEconomyDefinition;
import io.luna.util.GsonUtils;
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * Checks the seed prices of the items of the newer cache, and which saved prices of a running world take them over.
 *
 * @author cbartram
 */
class FormerImportedSeedsTest {

    @BeforeAll
    static void fixtures() {
        ScriptFixtures.INSTANCE.initialize();
        if (ItemEconomyDefinition.ALL.getSize() == 0) {
            new ItemEconomyDefinitionFileParser().run();
        }
    }

    private static int seed(int id) {
        return ItemEconomyDefinition.ALL.get(id).orElseThrow(() -> new AssertionError("no seed for " + id))
                .getInitialPrice();
    }

    @Test
    void everyListedItemHasASeedThatDiffersFromItsFormerPrice() {
        for (int[] former : FormerImportedSeeds.PRICES) {
            assertNotEquals(former[1], seed(former[0]), "item " + former[0]);
        }
    }

    @Test
    void staminaAndSuperCombatAreWorthMoreThanTheirIngredients() {
        // Super energy and one amylase crystal for each dose.
        int[][] stamina = {{7985, 3016, 4}, {7987, 3018, 3}, {7989, 3020, 2}, {7991, 3022, 1}};
        for (int[] potion : stamina) {
            assertTrue(seed(potion[0]) >= (seed(potion[1]) + potion[2] * seed(7972)) * 1.15, "item " + potion[0]);
        }
        // Super attack, strength and defence of four doses, and torstol.
        assertTrue(seed(7993) >= (seed(2436) + seed(2440) + seed(2442) + seed(269)) * 1.15);
    }

    @Test
    void anUntouchedPriceTakesTheSeedAndATradedOneStays() {
        var economy = new WorldEconomy(mock(World.class, RETURNS_DEEP_STUBS));
        economy.prices.putAll(GsonUtils.GSON.fromJson("""
                {"7960": {"id": 7960, "price": 3000.0, "last_price": 3000.0, "samples": 0, "last_samples": 0},
                 "7985": {"id": 7985, "price": 400.0, "last_price": 400.0, "samples": 9, "last_samples": 8}}""",
                new TypeToken<Map<Integer, ItemPriceData>>() {
                }.getType()));
        economy.initializeDefinitions();

        assertEquals(seed(7960), economy.getPrices().get(7960).price);
        assertEquals(400.0, economy.getPrices().get(7985).price);
    }
}

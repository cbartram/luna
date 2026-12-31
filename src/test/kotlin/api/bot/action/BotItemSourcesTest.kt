package api.bot.action

import api.bot.action.BotItemSources.Recipe
import engine.exchange.Items
import api.drops.DropTable
import api.drops.DropTableHandler
import api.drops.NpcDropTables
import api.predef.*
import api.predef.ext.*
import api.shop.dsl.ShopHandler.PendingShopItem
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.Npc
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.`when`

/**
 * Which items have a source that repeats.
 *
 * @author cbartram
 */
internal class BotItemSourcesTest {

    companion object {
        private const val ACCURACY = 1478
        private const val DISK = 981
        private const val LOGS = Items.LOGS
        private const val LOGS_NOTE = Items.LOGS_NOTE
        private const val GLORY = 1704
        private const val GLORY_4 = 1712
        private const val DAGGER = 1215
        private const val POISONED_DAGGER = 1231
        private const val ATTACK_4 = 2428
        private const val ATTACK_1 = 125
        private const val GOBLIN = 100
        private const val OTHER_GOBLIN = 101
        private const val UNSPAWNED = 200

        private val names = mapOf(GOBLIN to "Goblin", OTHER_GOBLIN to "Goblin", UNSPAWNED to "Dragon")

        @JvmStatic
        @BeforeAll
        fun items() {
            Items.initialize()
        }

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @AfterEach
    fun forget() = BotItemSources.reset()

    private fun drop(npc: Int, id: Int): Pair<Int, DropTable> =
        npc to DropTableHandler.createSimple { id x 1 chance (1 of 10) }

    private fun shop(id: Int, start: Int, max: Int, restock: RestockPolicy? = RestockPolicy.DEFAULT): Shop {
        val shop = Shop(mock(World::class.java), "Shop", restock, BuyPolicy.ALL, Currency.COINS)
        shop.init(listOf(PendingShopItem(0, id, start, max)))
        return shop
    }

    private fun without(vararg items: Int, drops: List<Pair<Int, DropTable>> = emptyList(),
                        ground: Set<Int> = emptySet(), shops: List<Shop> = emptyList(),
                        recipes: List<Recipe> = emptyList()): Set<Int> =
        BotItemSources.withoutSource(items.toSet(), drops, listOf(GOBLIN to "Goblin"), { names.getValue(it) }, ground,
            shops, recipes)

    @Test
    fun theAmuletOfAccuracyIsReviewedAndHasNoSource() {
        assertTrue(ACCURACY in BotItemSources.REVIEWED)
        assertEquals(setOf(ACCURACY), without(ACCURACY))
    }

    @Test
    fun everyReviewedItemExistsAndCanBeTraded() {
        for (id in BotItemSources.REVIEWED) {
            assertTrue(ItemDefinition.ALL.retrieve(id).isTradeable, "$id")
        }
    }

    @Test
    fun aDropOfAMonsterThatSpawnsIsASource() {
        assertEquals(emptySet<Int>(), without(LOGS, drops = listOf(drop(GOBLIN, LOGS))))
        assertEquals(emptySet<Int>(), without(LOGS, drops = listOf(drop(GOBLIN, LOGS_NOTE))), "as a note")
        assertEquals(emptySet<Int>(), without(LOGS, drops = listOf(drop(OTHER_GOBLIN, LOGS))), "of the same name")
        assertEquals(setOf(LOGS), without(LOGS, drops = listOf(drop(UNSPAWNED, LOGS))))
    }

    @Test
    fun aShopThatRestocksIsASource() {
        assertEquals(emptySet<Int>(), without(LOGS, shops = listOf(shop(LOGS, 5, 5))))
        assertEquals(emptySet<Int>(), without(LOGS, shops = listOf(shop(LOGS, 0, 5))), "it starts empty and fills up")
        assertEquals(setOf(LOGS), without(LOGS, shops = listOf(shop(LOGS, 0, 0))), "it never has any")
        assertEquals(setOf(LOGS), without(LOGS, shops = listOf(shop(LOGS, 5, 5, null))), "it never fills up")
    }

    @Test
    fun aSpawnOnTheGroundIsASource() {
        assertEquals(emptySet<Int>(), without(LOGS, ground = setOf(LOGS)))
    }

    @Test
    fun aRecipeIsASourceWhileAllOfItsInputsHaveOne() {
        val recipe = Recipe(setOf(GLORY, ACCURACY), setOf(LOGS))
        assertEquals(emptySet<Int>(), without(LOGS, recipes = listOf(recipe)), "both inputs have one")
        assertEquals(setOf(LOGS, ACCURACY), without(LOGS, ACCURACY, recipes = listOf(recipe)))
    }

    @Test
    fun theFormsOfAnItemShareItsSource() {
        assertEquals(emptySet<Int>(), without(GLORY, GLORY_4, ground = setOf(GLORY)), "a glory is charged")
        assertEquals(emptySet<Int>(), without(ATTACK_1, ground = setOf(ATTACK_4)), "another dose")
        assertEquals(emptySet<Int>(), without(POISONED_DAGGER, ground = setOf(DAGGER)), "a plain one is poisoned")
        assertEquals(setOf(DAGGER), without(DAGGER, ground = setOf(POISONED_DAGGER)),
            "poison does not come off into a source")
        assertEquals(setOf(GLORY, GLORY_4), without(GLORY, GLORY_4))
    }

    @Test
    fun theAnswerIsWorkedOutAgainWhenTheDropTablesChange() {
        val world = mock(World::class.java, RETURNS_DEEP_STUBS)
        `when`(world.shops.values()).thenReturn(emptyList<Shop>())
        val goblin = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(goblin.id).thenReturn(GOBLIN)
        `when`(goblin.def().name).thenReturn("Goblin")
        fun tables(id: Int) = NpcDropTables(mapOf(GOBLIN to DropTableHandler.createMerged {
            tables += DropTableHandler.createSimple { id x 1 chance (1 of 10) }
        }), names = names::get)
        val half = tables(LOGS)
        val full = tables(ACCURACY)
        var loaded = half
        BotItemSources.dropTables = { loaded }
        BotItemSources.installNpcSpawns(listOf(goblin))
        assertTrue(BotItemSources.exists(world, ACCURACY), "the ground spawns are missing still")
        BotItemSources.installGroundSpawns(emptyList<GroundItem>())

        assertFalse(BotItemSources.exists(world, ACCURACY), "half of the tables are loaded")
        loaded = full
        assertTrue(BotItemSources.exists(world, ACCURACY))
        assertFalse(BotItemSources.exists(world, DISK))
    }

    @Test
    fun everyItemHasASourceUntilTheSpawnsHaveLoaded() {
        val world = mock(World::class.java)
        assertTrue(BotItemSources.exists(world, ACCURACY))
        BotItemSources.installGroundSpawns(emptyList<GroundItem>())
        assertTrue(BotItemSources.exists(world, ACCURACY), "the NPCs are missing still")
    }
}

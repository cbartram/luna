package game.item

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import com.google.common.collect.ImmutableList
import com.google.gson.JsonObject
import engine.bot.gear.BotGearSelector
import game.content.obor.OborLair
import game.content.warriorsGuild.Defender
import game.skill.fletching.bolts.FeatheredBolt
import game.skill.magic.BryophytasStaff
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.ItemDefinitionDecoder
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.combat.VoidKnightSet
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * The items of the newer cache that players can own, as `data/tools/maps/items.txt` lists them.
 *
 * @author cbartram
 */
class ImportedItemsTest {

    private companion object {
        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()

        /** The number of the first item behind the 377 ones. */
        const val FIRST = 7956

        /** The number of the first item of the second import, the Black mask. */
        const val BATCH = 7960

        const val RUNE_CROSSBOW = 8024
        const val DRAGON_ARROW = 8057
        const val DARK_BOW = 8116
        const val RING_OF_THE_GODS = 8160
        const val VOIDWAKER = 8162

        /** The Tyrannical and the Treasonous ring. */
        val WILDERNESS_RINGS = setOf(8174, 8176)

        /** The last item that every published cache with the second import holds. */
        const val PUBLISHED = 7999

        /** The newer numbers of the list, in its order, with what stands behind them. */
        fun listed(): List<Pair<Int, String>> = Files.readAllLines(Path.of("data", "tools", "maps", "items.txt"))
            .filter { it.isNotBlank() && it[0] != '#' }
            .map { it.substringBefore('#').trim().toInt() to it.substringAfter('#').trim() }

        /** The numbers of the notes, each of which follows its item. */
        fun notes(): Set<Int> = listed().withIndex()
            .filter { it.value.second == "noted" || it.value.second.endsWith(", noted") }
            .mapTo(mutableSetOf()) { FIRST + it.index }

        /** The items of the installed cache that are no notes, by item id. */
        fun items(): Map<Int, ItemDefinition> {
            val builder = ImmutableList.builder<ItemDefinition>()
            Cache().use {
                it.open()
                ItemDefinitionDecoder().decode(it, builder)
            }
            return builder.build().associateBy { it.id() }
        }

        /**
         * Whether the installed cache is old enough to lack {@code id}. A cache holds the numbers of the list up to
         * the length that the list had when the cache was built.
         */
        fun newerThanCache(id: Int, items: Map<Int, ItemDefinition>): Boolean {
            assertTrue(items.keys.max() >= PUBLISHED, "the installed cache lacks published items")
            return id > items.keys.max()
        }

        fun dataEntries(): Map<Int, JsonObject> =
            GsonUtils.readAsType(Path.of("data", "game", "def", "items.jsonc"), Array<JsonObject>::class.java)
                .associateBy { it["id"].asInt }
    }

    @Test
    fun `the list ends where the items of the server end`() {
        assertEquals(ItemDefinition.SIZE, FIRST + listed().size)
    }

    @Test
    fun `every listed item is in the cache with its name, and the notes are notes`() {
        TestCache.require377()
        val items = items()
        listed().forEachIndexed { index, (_, name) ->
            val id = FIRST + index
            if (newerThanCache(id, items)) {
                return@forEachIndexed
            }
            if (id in notes()) {
                assertTrue(id !in items, "item $id is a note")
            } else {
                assertEquals(name, items.getValue(id).name, "item $id")
            }
        }
    }

    @Test
    fun `every item has its weight and trade rule, and every worn one its equipment`() {
        TestCache.require377()
        val items = items()
        val data = dataEntries()
        for (id in (BATCH until ItemDefinition.SIZE) - notes()) {
            assertTrue(id in data, "items.jsonc has no entry for $id")
            if (newerThanCache(id, items)) {
                continue
            }
            val menu = items.getValue(id).inventoryActions
            val worn = "Wear" in menu || "Wield" in menu
            assertEquals(worn, EquipmentDefinition.ALL.get(id).isPresent, "equipment of $id")
        }
    }

    @Test
    fun `the Dragon pickaxe is a weapon that needs Attack`() {
        val pickaxe = EquipmentDefinition.ALL.get(7963).orElseThrow()
        assertEquals(Equipment.WEAPON, pickaxe.index)
        assertEquals(60, pickaxe.requirements.single().level)
    }

    @Test
    fun `bots only know the worn items that they can get and use`() {
        val botGear = FeatheredBolt.FINISHED + RUNE_CROSSBOW + DRAGON_ARROW + DARK_BOW + Defender.IDS +
            RING_OF_THE_GODS + VOIDWAKER + WILDERNESS_RINGS + BryophytasStaff.EMPTY + OborLair.CLUB
        val worn = (BATCH until ItemDefinition.SIZE).filter { EquipmentDefinition.ALL.get(it).isPresent }
        assertEquals(worn.toSet(), EquipmentDefinition.WITHOUT_SOURCE + EquipmentDefinition.NOT_BOT_GEAR +
            VoidKnightSet.PIECES + botGear)
        assertEquals(botGear, BotGearSelector.ALL_GEAR_IDS.value.keys.filter { it >= BATCH }.toSet())
    }
}

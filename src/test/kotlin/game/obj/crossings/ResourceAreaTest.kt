package game.obj.crossings

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.webwalk.generate.AreaPassageSpec
import api.predef.*
import engine.controllers.ResourceArea
import engine.controllers.WildernessLocatableController
import engine.spawn.NewerMap
import game.npc.spawn.resourceArea.Piles
import game.skill.smithing.Smithing
import com.google.common.collect.ImmutableList
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.OptionalInt

/**
 * Checks the walls, the gate, the stations and the fee of the Resource Area.
 *
 * @author cbartram
 */
class ResourceAreaTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(49 to 61))
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    private fun walk(starts: List<Position>): Set<Position> {
        val seen = starts.toHashSet()
        val open = ArrayDeque(starts)
        while (open.isNotEmpty()) {
            val from = open.removeFirst()
            for (direction in Direction.ALL_EXCEPT_NONE) {
                val to = from.translate(1, direction)
                if (to.x in 3160..3199 && to.y in 3910..3967 && to !in seen && map.canStep(from, direction)) {
                    seen += to
                    open += to
                }
            }
        }
        return seen
    }

    @Test
    fun nothingLeadsIntoTheAreaPastTheWalls() {
        val outside = walk(listOf(ResourceArea.OUTSIDE))
        assertEquals(emptyList<Position>(), outside.filter(ResourceArea::contains))
        // The walk went all the way around.
        assertTrue(outside.any { it.y < 3924 && it.x in 3174..3196 })
    }

    @Test
    fun theInsideIsOneRoomThatNothingLeadsOutOf() {
        val inside = walk(listOf(ResourceArea.INSIDE))
        assertEquals(emptyList<Position>(), inside.filterNot(ResourceArea::contains))
        assertTrue(listOf(Position(3185, 3933), Position(3178, 3938), Position(3191, 3934)).all { it in inside })
    }

    @Test
    fun theGateIsWildernessOnBothSides() {
        assertTrue(free(ResourceArea.OUTSIDE) && free(ResourceArea.INSIDE))
        assertTrue(WildernessLocatableController.levelAt(ResourceArea.INSIDE) > 50)
        assertEquals(ResourceArea.OUTSIDE, ResourceArea.exitFor(ResourceArea.INSIDE))
        assertEquals(ResourceArea.OUTSIDE, ResourceArea.exitFor(Position(3196, 3924)))
        assertEquals(Position(3197, 3924), ResourceArea.exitFor(Position(3197, 3924)))
    }

    @Test
    fun botsPayToGoInAndNotToComeOut() {
        val gate = AreaPassageSpec.ALL.filter { it.objectIds == setOf(ResourceAreaGate.id) }
        assertEquals(ResourceAreaGate.FEE, gate.single { it.to == ResourceArea.INSIDE }.requirements.coins)
        assertTrue(gate.single { it.to == ResourceArea.OUTSIDE }.requirements.isEmpty)
    }

    @Test
    fun theStationsAndResourcesAreKnown() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        cache.runDecoders(null, MapDecoder())
        cache.waitForDecoders()
        val decoded = ImmutableList.builder<GameObjectDefinition>()
        ObjectDefinitionDecoder().decode(cache, decoded)
        val definitions = decoded.build()
        cache.close()
        // Unnamed ground decorations share tiles with the trees.
        val placed = cache.mapIndexTable.objectSet
            .filter { ResourceArea.contains(it.position) && definitions[it.objectId].name !in listOf(null, "null") }
            .associate { (it.position.x to it.position.y) to definitions[it.objectId] }
        fun expect(tile: Pair<Int, Int>, name: String, action: String) {
            val definition = placed.getValue(tile)
            assertEquals(name, definition.name, "$tile")
            assertTrue(action in definition.actions, "$name at $tile has no $action")
        }

        // Scripts find the imported objects by these names and options.
        expect(3190 to 3938, "Anvil", "Smith")
        assertTrue(Smithing.smeltsAt(placed.getValue(3191 to 3936), "Furnace"))
        assertEquals(ImportedObjects.number(26185), placed.getValue(3188 to 3930).id())
        for ((name, tile) in listOf("Iron rocks" to (3175 to 3925), "Coal rocks" to (3175 to 3939),
                                    "Gold rocks" to (3182 to 3941), "Mithril rocks" to (3195 to 3935),
                                    "Adamantite rocks" to (3192 to 3925))) {
            expect(tile, name, "Mine")
        }
        expect(3174 to 3933, "Yew tree", "Chop down")
        expect(3174 to 3928, "Magic tree", "Chop down")
    }

    @Test
    fun pilesNotesWhatTheBotCanPayFor() {
        assertTrue(listOf(451, 1513, 1515, 2363).all { it in Piles.ITEMS })
        assertFalse(995 in Piles.ITEMS)
        // The fixture items have no notes, so the ore gets one for this test.
        val field = ItemDefinition::class.java.getDeclaredField("notedId").apply { isAccessible = true }
        val before = field.get(itemDef(451))
        field.set(itemDef(451), OptionalInt.of(452))
        if (ItemDefinition.ALL.get(452).isEmpty) {
            ItemDefinition.ALL.storeDefinition(ItemDefinition(452, "Runite ore", "", 0, 0, 0, 0, 0, 0, 0, true, 0,
                                                              false, emptyArray(), emptyArray(), OptionalInt.of(451),
                                                              0, 0, 0, OptionalInt.empty(), 0.0, true))
        }
        val bot = InventoryProductionFixtures.bot()
        bot.inventory.add(Item(995, 120))
        repeat(5) { bot.inventory.add(Item(451)) }
        Piles.note(bot, 451)
        field.set(itemDef(451), before)
        assertEquals(2, bot.inventory.computeAmountForId(452))
        assertEquals(3, bot.inventory.computeAmountForId(451))
        assertEquals(20, bot.inventory.computeAmountForId(995))
    }
}

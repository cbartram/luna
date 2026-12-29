package game.content.mosLeHarmless

import api.bot.script.InventoryProductionFixtures
import engine.bot.coordinator.skill.ScriptFixtures
import engine.spawn.NewerMap
import game.content.darkness.DarkArea
import game.obj.crossings.ImportedObjects
import game.skill.agility.shortcut.AgilityShortcut
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * The jungle and the cave of Mos Le'Harmless: what the scripts name by tile, the ways in and out, the Slayer task and
 * the black mask.
 *
 * @author cbartram
 */
class MosLeHarmlessTest {

    private companion object {
        @BeforeAll
        @JvmStatic
        fun initialize() {
            ScriptFixtures.initialize()
            InventoryProductionFixtures.initializeCombat()
        }

        private const val DROPS = "data/game/def/npcs/drops/d1_182_mos_le_harmless.jsonc"
        private const val BLACK_MASK = 7960
    }

    private val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK

    @Test
    fun `the objects that scripts name stand on their tiles`() {
        val map = NewerMap(setOf(57 to 46, 58 to 46, 59 to 47, 58 to 146, 59 to 147))
        val expected = listOf(
            MosLeHarmlessCave.ENTRANCE to Position(3748, 2973),
            5553 to Position(3749, 9373), 6702 to Position(3749, 9374),
            19042 to Position(3711, 2969), 62410 to Position(3810, 3050), 62411 to Position(3810, 3055))
        assertEquals(emptyList<Pair<Int, Position>>(),
            expected.filterNot { map.isPlaced(ImportedObjects.number(it.first), it.second) })
    }

    @Test
    fun `players can stand where the ways put them`() {
        val map = NewerMap(setOf(57 to 46, 58 to 46, 59 to 47, 58 to 146))
        val tiles = listOf(MosLeHarmlessCave.INSIDE, MosLeHarmlessCave.OUTSIDE) +
            AgilityShortcut.MOS_LE_HARMLESS_ESTUARY.ends + AgilityShortcut.MOS_LE_HARMLESS_ISLAND.ends
        assertEquals(emptyList<Position>(), tiles.filter { map.flags(it.x, it.y, it.z) and solid != 0 })
    }

    @Test
    fun `a person is warned, although their account may be a Bot, and a script is not`() {
        fun account(bot: Boolean, automated: Boolean) = mock(Bot::class.java).also {
            `when`(it.isBot).thenReturn(bot)
            `when`(it.isAutomationActive).thenReturn(automated)
        }
        assertTrue(!MosLeHarmlessCave.scripted(account(bot = false, automated = false)))
        assertTrue(!MosLeHarmlessCave.scripted(mock(Player::class.java)))
        assertTrue(MosLeHarmlessCave.scripted(account(bot = true, automated = false)))
        assertTrue(MosLeHarmlessCave.scripted(account(bot = false, automated = true)))
    }

    @Test
    fun `the whole cave is pitch dark and the island above is not`() {
        for (tile in listOf(MosLeHarmlessCave.INSIDE, Position(3814, 9462), Position(3720, 9457))) {
            assertEquals(DarkArea.PITCH_DARK, DarkArea.forPosition(tile)?.darkness, "$tile")
        }
        assertNull(DarkArea.forPosition(MosLeHarmlessCave.OUTSIDE))
        assertNull(DarkArea.forPosition(Position(3814, 3062)))
    }

    @Test
    fun `cave horrors are a task of level 58 from Chaeldar and Duradel`() {
        val task = SlayerTaskType.CAVE_HORROR
        assertEquals(58, task.level)
        assertEquals((1047..1051).map { ImportedNpcs.npc(it) }.toSet(), task.npcs)
        assertEquals(listOf(SlayerMaster.CHAELDAR, SlayerMaster.DURADEL),
            SlayerMaster.entries.filter { task in it.types })
    }

    @Test
    fun `the icon needs Slayer 35`() {
        val icon = EquipmentDefinition.ALL.get(MosLeHarmlessCave.WITCHWOOD_ICON).orElseThrow()
        assertEquals(35, icon.requirements.single().level)
    }

    @Test
    fun `every cave horror drops the black mask at 1 in 512, and bots do not wear it`() {
        val tables = AreaFiles.read(Path.of(DROPS)).map { it.asJsonObject }
        val masks = tables.flatMap { table ->
            table["drops"].asJsonArray.map { it.asJsonObject }.filter { it["id"].asInt == BLACK_MASK }
                .map { table["old_school_ids"].asJsonArray.map { id -> id.asInt } to it["rarity"].asDouble }
        }
        assertEquals(1, masks.size)
        assertEquals((1047..1051).toList(), masks.single().first)
        assertEquals(1.0 / 512, masks.single().second, 0.000001)
        assertTrue(BLACK_MASK !in EquipmentDefinition.WITHOUT_SOURCE)
        assertTrue(BLACK_MASK in EquipmentDefinition.NOT_BOT_GEAR)
    }
}

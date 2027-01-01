package game.combat.npcHooks.crazyArchaeologist

import com.google.gson.JsonObject
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path
import java.util.Random

/**
 * Tests the special attack of the Crazy archaeologist, and what he and the zombie pirates leave and where they stand.
 *
 * @author cbartram
 */
class CrazyArchaeologistTest {

    private companion object {
        val DEFINITIONS: Path = Path.of("data", "game", "def", "npcs", "drops", "w6_wilderness_npcs.jsonc")
        val SPAWNS: Path = Path.of("data", "game", "world", "npc_spawns", "w6_wilderness_npcs.jsonc")
        val PIRATES = 13489..13493
        const val ARCHAEOLOGIST = 6618
        const val RUNE_CROSSBOW = 8024
        const val ODIUM_SHARD = 8149
        const val MALEDICTION_SHARD = 8153
    }

    private fun read(path: Path) = GsonUtils.readAsType(path, Array<JsonObject>::class.java).toList()

    private fun drops(npc: Int) = read(DEFINITIONS)
        .single { table -> table["old_school_ids"].asJsonArray.any { it.asInt == npc } }["drops"].asJsonArray
        .map { it.asJsonObject }

    private fun spawns(npcs: IntRange) = read(SPAWNS)
        .filter { it.has("old_school_id") && it["old_school_id"].asInt in npcs }

    @Test
    fun `the other books land on different tiles near the target`() {
        val target = Position(2977, 3702)
        repeat(200) { seed ->
            val tiles = CrazyArchaeologistAttack.tilesAround(target, 2, Random(seed.toLong()))
            assertEquals(2, tiles.toSet().size)
            assertTrue(target !in tiles)
            assertTrue(tiles.all { it.isWithinDistance(target, 2) })
        }
    }

    @Test
    fun `a punch does not reach diagonally`() {
        val tile = Position(2977, 3702)
        assertTrue(CrazyArchaeologistAttack.isBeside(tile, tile.translate(0, 1)))
        assertTrue(CrazyArchaeologistAttack.isBeside(tile, tile.translate(-1, 0)))
        assertTrue(!CrazyArchaeologistAttack.isBeside(tile, tile.translate(1, 1)))
        assertTrue(!CrazyArchaeologistAttack.isBeside(tile, tile))
    }

    @Test
    fun `the archaeologist drops rune crossbows`() {
        val crossbow = drops(ARCHAEOLOGIST).single { it["id"].asInt == RUNE_CROSSBOW }
        assertEquals("2", crossbow["quantity"].asString)
        assertEquals(5 / 128.0, crossbow["rarity"].asDouble, 1e-6)
    }

    @Test
    fun `the archaeologist drops the second shard of both wards`() {
        for (shard in listOf(ODIUM_SHARD, MALEDICTION_SHARD)) {
            val drop = drops(ARCHAEOLOGIST).single { it["id"].asInt == shard }
            assertEquals(1 / 256.0, drop["rarity"].asDouble, 1e-9)
            assertEquals("1", drop["quantity"].asString)
        }
    }

    @Test
    fun `he is watched for punches only by who stands beside him`() {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        val target = mock(Player::class.java)
        val tile = Position(2977, 3702)
        `when`(npc.position).thenReturn(tile)
        assertEquals(CombatDamageType.RANGED, CrazyArchaeologistAttack.style(npc))
        `when`(npc.combat.target).thenReturn(target)
        `when`(target.position).thenReturn(tile.translate(0, 1))
        assertEquals(CombatDamageType.MELEE, CrazyArchaeologistAttack.style(npc))
        `when`(target.position).thenReturn(tile.translate(1, 1))
        assertEquals(CombatDamageType.RANGED, CrazyArchaeologistAttack.style(npc))
    }

    @Test
    fun `no roll is above one`() {
        for (npc in listOf(ARCHAEOLOGIST, PIRATES.first)) {
            drops(npc).filter { it["rarity"].asDouble < 1.0 }.groupBy { it["table"].asInt }.values.forEach { roll ->
                assertTrue(roll.sumOf { it["rarity"].asDouble } <= 1.0)
            }
        }
    }

    @Test
    fun `all pirates stand in the temple on tiles of their own`() {
        val tiles = spawns(PIRATES).map { it["position"].asJsonObject }.map { it["x"].asInt to it["y"].asInt }
        assertEquals(34, tiles.size)
        assertEquals(34, tiles.toSet().size)
        assertTrue(tiles.all { (x, y) -> x in 3225..3252 && y in 3598..3626 })
        assertEquals(1, spawns(ARCHAEOLOGIST..ARCHAEOLOGIST).size)
    }
}

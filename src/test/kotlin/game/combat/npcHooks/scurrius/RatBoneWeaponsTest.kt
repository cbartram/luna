package game.combat.npcHooks.scurrius

import api.bot.script.InventoryProductionFixtures
import engine.bot.gear.BotGearSelector
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks which monsters the rat bone weapons work against, and their numbers.
 *
 * @author cbartram
 */
class RatBoneWeaponsTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    private fun npc(id: Int): Npc = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }

    @Test
    fun scurriusAndEveryRatCount() {
        assertTrue(RatBoneWeapons.isRat(npc(Scurrius.ID)))
        assertTrue(RatBoneWeapons.isRat(npc(Scurrius.RAT)))
        assertTrue(RatBoneWeapons.isRat(npc(47)))
        assertFalse(RatBoneWeapons.isRat(npc(100)))
        assertFalse(RatBoneWeapons.isRat(mock(Player::class.java)))
    }

    @Test
    fun staffHitsWithTheMagicLevel() {
        assertEquals(21, RatBoneWeapons.staffMaxHit(50))
        assertEquals(38, RatBoneWeapons.staffMaxHit(99))
    }

    /**
     * Bots would want them, because they look better than what bots can buy.
     */
    @Test
    fun botsLeaveThemAlone() {
        assertTrue(RatBoneWeapons.WEAPONS.all { EquipmentDefinition.ALL.get(it).isPresent })
        assertEquals(emptySet<Int>(), BotGearSelector.ALL_GEAR_IDS.value.keys intersect RatBoneWeapons.WEAPONS)
    }

    /**
     * Saves of players hold the numbers, which follow from the order of the list that the cache is built from.
     */
    @Test
    fun numbersFollowTheListOfTheImporter() {
        val listed = Files.readAllLines(Path.of("data", "tools", "maps", "items.txt")).filter { it.isNotBlank() && it[0] != '#' }
        val first = ItemDefinition.SIZE - listed.size
        assertEquals(7956, first)
        val numbers = listed.withIndex().associate { (at, line) -> line.substringAfter("# ") to first + at }
        assertEquals(mapOf("Bone mace" to RatBoneWeapons.MACE, "Bone shortbow" to RatBoneWeapons.SHORTBOW,
                           "Bone staff" to RatBoneWeapons.STAFF, "Scurrius' spine" to RatBoneWeapons.SPINE), numbers)
    }
}

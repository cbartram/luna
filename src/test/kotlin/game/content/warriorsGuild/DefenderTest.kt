package game.content.warriorsGuild

import api.bot.script.InventoryProductionFixtures
import api.drops.DropTableHandler
import api.predef.*
import com.google.common.collect.ImmutableMultimap
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Checks that the cyclopes drop one defender after another, each only after the one before it was shown.
 *
 * @author cbartram
 */
class DefenderTest {

    companion object {

        /** Enough rolls that a chance of 1 in 40 fails about once in 10^21 runs. */
        private const val ROLLS = 2000

        private const val BIG_BONES = 532

        private const val CYCLOPS = 1
        private const val OTHER_NPC = 2
        private const val WITHOUT_TABLE = 3

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    private fun player(shown: Defender? = null): Bot = InventoryProductionFixtures.bot().also {
        if (shown != null) Defender.show(it, shown)
    }

    private fun drops(room: CyclopsRoom, player: Bot): Set<Int> {
        val table = DefenderDropTable(room)
        return (1..ROLLS).flatMap { table.roll(null, player) }.map { it.id }.toSet()
    }

    @Test
    fun theTopFloorStartsWithBronze() {
        assertEquals(setOf(Defender.BRONZE.id), drops(CyclopsRoom.TOP_FLOOR, player()))
        assertNull(Defender.shown(player()))
    }

    @Test
    fun aDefenderInThePackChangesNothingUntilItIsShown() {
        val player = player()
        InventoryProductionFixtures.inventory(player, Item(Defender.BRONZE.id))
        assertEquals(setOf(Defender.BRONZE.id), drops(CyclopsRoom.TOP_FLOOR, player))

        assertEquals(Defender.BRONZE, Defender.toShow(player))
        assertTrue(Defender.show(player, Defender.BRONZE))
        assertNull(Defender.toShow(player))
        assertEquals(setOf(Defender.IRON.id), drops(CyclopsRoom.TOP_FLOOR, player))
    }

    @Test
    fun everyDefenderOfTheTopFloorOpensTheNext() {
        for (defender in Defender.entries - Defender.RUNE - Defender.DRAGON) {
            assertEquals(setOf(defender.next!!.id), drops(CyclopsRoom.TOP_FLOOR, player(defender)))
        }
    }

    @Test
    fun theTopFloorGoesOnWithRune() {
        assertEquals(setOf(Defender.RUNE.id), drops(CyclopsRoom.TOP_FLOOR, player(Defender.RUNE)))
        assertEquals(setOf(Defender.RUNE.id), drops(CyclopsRoom.TOP_FLOOR, player(Defender.DRAGON)))
    }

    @Test
    fun theBasementOnlyDropsDragonAndOnlyAfterRuneWasShown() {
        assertEquals(emptySet<Int>(), drops(CyclopsRoom.BASEMENT, player()))
        assertEquals(emptySet<Int>(), drops(CyclopsRoom.BASEMENT, player(Defender.ADAMANT)))
        assertEquals(setOf(Defender.DRAGON.id), drops(CyclopsRoom.BASEMENT, player(Defender.RUNE)))
        assertEquals(setOf(Defender.DRAGON.id), drops(CyclopsRoom.BASEMENT, player(Defender.DRAGON)))
    }

    @Test
    fun aLowerDefenderNeverTakesProgressAway() {
        val player = player(Defender.MITHRIL)
        assertFalse(Defender.show(player, Defender.BRONZE))
        assertFalse(Defender.show(player, Defender.MITHRIL))
        assertEquals(Defender.MITHRIL, Defender.shown(player))
        InventoryProductionFixtures.inventory(player, Item(Defender.IRON.id))
        assertNull(Defender.toShow(player))
    }

    @Test
    fun nothingDropsWithoutAPlayer() {
        assertEquals(emptyList<Item>(), (1..ROLLS).flatMap { DefenderDropTable(CyclopsRoom.TOP_FLOOR).roll(null, null) })
        assertEquals(emptyList<Item>(), (1..ROLLS).flatMap {
            DefenderDropTable(CyclopsRoom.TOP_FLOOR).roll(null, mock(Npc::class.java))
        })
    }

    @Test
    fun theListsOfDropsNameEveryDefenderOfTheRoom() {
        for (room in CyclopsRoom.entries) {
            val listed = DefenderDropTable(room).computePossibleItems()
            assertEquals(room.defenders.map { it.id }, listed.map { it.id })
            assertTrue(listed.all { it.chance == room.chance })
        }
        assertEquals(Defender.entries.toList(), CyclopsRoom.entries.flatMap { it.defenders })
    }

    @Test
    fun theRollComesOnTopOfTheOtherDrops() {
        val player = player()
        val defenders = DefenderDropTable(CyclopsRoom.TOP_FLOOR)
        val bones = DropTableHandler.createMerged { table { BIG_BONES x 1 chance ALWAYS } }
        val tables = DropTableHandler.withAdditions(mapOf(CYCLOPS to bones, OTHER_NPC to bones),
                                                    ImmutableMultimap.of(CYCLOPS, defenders, WITHOUT_TABLE, defenders))

        val kills = (1..ROLLS).map { tables.getValue(CYCLOPS).roll(null, player).map { it.id } }
        assertTrue(kills.all { it.first() == BIG_BONES })
        assertTrue(kills.any { Defender.BRONZE.id in it })
        assertEquals(bones, tables.getValue(OTHER_NPC))
        assertEquals(listOf(defenders), tables.getValue(WITHOUT_TABLE).tableList)
    }
}

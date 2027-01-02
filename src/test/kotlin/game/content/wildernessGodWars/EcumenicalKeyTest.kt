package game.content.wildernessGodWars

import api.bot.action.BotLootActionHandler
import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks who gets an Ecumenical key from the monsters of the Wilderness God Wars Dungeon.
 *
 * @author cbartram
 */
class EcumenicalKeyTest {

    companion object {

        private val INSIDE = Position(3040, 10140)

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private fun player(isBot: Boolean = false): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.isBot).thenReturn(isBot)
    }

    private fun monster(position: Position = INSIDE): Npc = mock(Npc::class.java).also {
        `when`(it.position).thenReturn(position)
    }

    @Test
    fun oneRollInSixtyGivesAKeyInTheDungeon() {
        assertEquals(60, WildernessGodWars.KEY_CHANCE)
        assertEquals(Item(WildernessGodWars.KEY), WildernessGodWars.key(player(), monster(), roll = 0))
        assertNull(WildernessGodWars.key(player(), monster(), roll = 1))
        assertNull(WildernessGodWars.key(player(), monster(Position(3222, 3218)), roll = 0))
    }

    @Test
    fun threeKeysInInventoryAndBankAreEnough() {
        val plr = player()
        InventoryProductionFixtures.inventory(plr, Item(WildernessGodWars.KEY))
        InventoryProductionFixtures.bank(plr, Item(WildernessGodWars.KEY))
        assertEquals(Item(WildernessGodWars.KEY), WildernessGodWars.key(plr, monster(), roll = 0))

        InventoryProductionFixtures.inventory(plr, Item(WildernessGodWars.KEY))

        assertNull(WildernessGodWars.key(plr, monster(), roll = 0))
    }

    @Test
    fun botsGetNoKeyAndPickNoneUp() {
        assertNull(WildernessGodWars.key(player(isBot = true), monster(), roll = 0))
        assertTrue(WildernessGodWars.KEY in BotLootActionHandler.LEFT_ALONE)
    }
}

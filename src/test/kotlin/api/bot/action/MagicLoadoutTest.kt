package api.bot.action

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.bot.gear.BotGearPurpose
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks which staff a bot casts with when it owns several.
 *
 * @author cbartram
 */
class MagicLoadoutTest {

    companion object {

        private const val STAFF_OF_FIRE = 1387
        private const val DRAMEN_STAFF = 772
        private const val UNCHARGED_TRIDENT = 8128

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private fun mage(vararg staffs: Int): Bot {
        val bot = InventoryProductionFixtures.bot()
        InventoryProductionFixtures.bank(bot, *staffs.map { Item(it) }.toTypedArray(),
                                         Item(556, 5_000), Item(554, 5_000), Item(562, 5_000), Item(560, 5_000), Item(565, 5_000))
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        for (skill in listOf(bot.magic, bot.attack, bot.defence)) {
            `when`(skill.level).thenReturn(99)
            `when`(skill.staticLevel).thenReturn(99)
        }
        return bot
    }

    @Test
    fun aStaffThatIsNoBotGearDoesNotStandInTheWay() {
        for (other in listOf(DRAMEN_STAFF, UNCHARGED_TRIDENT)) {
            val loadout = CombatLoadout.find(mage(other, STAFF_OF_FIRE), BotGearPurpose.MAGIC)
            assertEquals(STAFF_OF_FIRE, loadout?.gear?.get(Equipment.WEAPON), "with $other")
            assertNotNull(loadout?.spell, "with $other")
        }
    }
}

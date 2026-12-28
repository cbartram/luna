package game.item.consumable

import api.bot.action.trading.BotPotionDemand
import api.bot.script.InventoryProductionFixtures
import game.player.item.consume.potion.Potion
import game.player.item.consume.potion.PotionFamily
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify

/**
 * Checks the run energy that the energy potions restore, and that bots plan with the same amounts.
 *
 * @author cbartram
 */
class EnergyPotionTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initialize()
    }

    @Test
    fun aDoseRestores15AndASuperDoseRestores20() {
        for ((potion, amount) in listOf(Potion.ENERGY_POTION to 15, Potion.SUPER_ENERGY to 20)) {
            val plr = mock(Player::class.java)
            potion.effect(plr)
            verify(plr).increaseRunEnergy(amount.toDouble())
            assertEquals(amount, BotPotionDemand.energyPerDose(PotionFamily.forPotion(potion)))
        }
    }
}

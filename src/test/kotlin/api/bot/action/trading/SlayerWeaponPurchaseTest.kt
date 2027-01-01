package api.bot.action.trading

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * A bot with a better weapon still buys the one that alone hurts a Slayer monster, which can't be traded.
 *
 * @author cbartram
 */
internal class SlayerWeaponPurchaseTest {

    companion object {

        private const val ABYSSAL_WHIP = 4151
        private const val LEAF_SPEAR = 4158

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private fun bot(vararg owned: Int): Bot {
        val bot = InventoryProductionFixtures.bot()
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_SLAYER)) {
            `when`(bot.skill(id).level).thenReturn(99)
            `when`(bot.skill(id).staticLevel).thenReturn(99)
        }
        InventoryProductionFixtures.bank(bot, *owned.map { Item(it) }.toTypedArray())
        return bot
    }

    @Test
    fun theLeafSpearIsBoughtBesideAWhip() {
        assertTrue(BotTradeBuyingPolicy.allowsEquipmentPurchase(bot(ABYSSAL_WHIP), LEAF_SPEAR, 1))
    }

    @Test
    fun aSecondLeafSpearIsNot() {
        assertFalse(BotTradeBuyingPolicy.allowsEquipmentPurchase(bot(LEAF_SPEAR), LEAF_SPEAR, 1))
    }
}

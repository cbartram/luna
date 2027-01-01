package game.bot.scripts

import api.bot.action.BotActionHandler
import api.bot.action.BotJungleCure
import api.bot.action.BotPotionActionHandler
import api.bot.action.BotPotionSupport
import api.bot.script.InventoryProductionFixtures
import api.predef.ext.*
import engine.combat.status.PotionStatusEffect
import engine.combat.status.StatusAction
import engine.combat.status.StatusEffectType
import engine.combat.status.hooks.PoisonStatusEffect
import engine.combat.status.hooks.PoisonStatusEffect.Companion.POISON_VARP
import engine.combat.status.hooks.VenomStatusEffect
import game.player.item.consume.potion.Potion
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Checks that bots notice venom, drink both doses it takes, fetch enough of them, and bring some to venomous monsters.
 *
 * @author cbartram
 */
class BotVenomCureTest {
    companion object {
        @JvmStatic @BeforeAll fun initialize() {
            InventoryProductionFixtures.initialize()
            if (VarpDefinition.ALL.get(POISON_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(POISON_VARP, 0))
            }
        }
    }

    private lateinit var bot: Bot
    private lateinit var handler: BotActionHandler

    @BeforeEach fun bot() {
        bot = InventoryProductionFixtures.bot()
        val status = StatusAction(bot)
        `when`(bot.status).thenReturn(status)
        // A bot of no intelligence forgets most of its potions.
        `when`(bot.personality.intelligence).thenReturn(0.0)
        handler = mock(BotActionHandler::class.java, RETURNS_DEEP_STUBS)
        val inventory = handler.inventory
        `when`(inventory.clickItem(anyInt(), anyInt(), anyInt())).thenAnswer {
            bot.status.add(PotionStatusEffect(bot, StatusEffectType.ANTIPOISON, 150.ticks, Potion.ANTIPOISON_POTION))
            true
        }
    }

    /** Drinks without the wait between two doses. */
    private fun BotPotionActionHandler.drinkNow(): Boolean {
        val last = BotPotionActionHandler::class.java.getDeclaredField("lastDrinkAt")
        last.isAccessible = true
        last.setLong(this, -10L)
        return drink(fighting = false, dragons = false)
    }

    @Test fun aBotNeverForgetsVenomOrTheDoseForThePoisonItBecomes() {
        InventoryProductionFixtures.inventory(bot, Item(Potion.ANTIPOISON_POTION.fourDose))
        repeat(50) {
            val potions = BotPotionActionHandler(bot, handler)
            bot.status.add(VenomStatusEffect(bot))
            assertTrue(potions.drinkNow(), "first dose, try $it")
            assertTrue(bot.status.isPoisoned())
            assertTrue(potions.drinkNow(), "second dose, try $it")
            assertFalse(bot.status.needsAntiPoison())
            assertTrue(bot.status.isAntiPoison())
            bot.status.remove(StatusEffectType.ANTIPOISON)
        }
    }

    @Test fun venomOutlastsAnyBot() {
        assertFalse(FetchCureBotScript.outlasts(bot))
        bot.status.add(PoisonStatusEffect(bot, 1))
        assertFalse(FetchCureBotScript.outlasts(bot))
        bot.status.add(VenomStatusEffect(bot))
        assertTrue(FetchCureBotScript.outlasts(bot))
    }

    @Test fun againstVenomABotTakesTwoDosesFromItsBank() {
        val antipoison = Potion.ANTIPOISON_POTION
        assertEquals(emptyList<Int>(), BotJungleCure.banked(bot, 2))
        InventoryProductionFixtures.bank(bot, Item(antipoison.oneDose, 1))
        assertEquals(listOf(antipoison.oneDose), BotJungleCure.banked(bot, 2), "one dose is better than none")
        InventoryProductionFixtures.bank(bot, Item(antipoison.oneDose, 5))
        assertEquals(listOf(antipoison.oneDose, antipoison.oneDose), BotJungleCure.banked(bot, 2))
        InventoryProductionFixtures.bank(bot, Item(Potion.SUPER_ANTIPOISON.threeDose, 1))
        assertEquals(listOf(Potion.SUPER_ANTIPOISON.threeDose), BotJungleCure.banked(bot, 2), "one potion is enough")
        assertEquals(listOf(antipoison.oneDose), BotJungleCure.banked(bot), "against poison the smallest one")
    }

    @Test fun aBotBringsDosesToAVenomousMonsterEvenWhileAntipoisonWorks() {
        val monster = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        assertFalse(BotPotionActionHandler.inflictsVenom(monster))
        `when`(monster.combatDef().isVenomous).thenReturn(true)
        assertTrue(BotPotionActionHandler.inflictsVenom(monster))
        assertFalse(BotPotionActionHandler.inflictsPoison(monster), "it drinks nothing before it has venom")

        bot.status.add(PotionStatusEffect(bot, StatusEffectType.ANTIPOISON, 1000.ticks, Potion.ANTIDOTE_PLUS))
        fun needs(venom: Boolean) = BotPotionSupport.combatNeeds(bot, 300, poison = false, dragonfire = false,
            prayers = emptySet(), maximumCoins = 2_000, prayerBonus = 0, restoreStats = false, venom = venom)
        assertTrue(needs(venom = false).none { Potion.ANTIPOISON_POTION in it.choices })
        assertEquals(4, needs(venom = true).single { Potion.ANTIPOISON_POTION in it.choices }.doses)
    }
}

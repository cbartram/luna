package game.bot.scripts.combat.arena

import api.bot.action.BotActionHandler
import api.bot.action.PkLoadoutPreparation
import api.bot.action.PkSpecial
import api.bot.action.PkSpecialWeapons
import api.bot.action.trading.BotTradeBuyingPolicy
import api.bot.action.trading.BotTradeIntentions
import api.predef.ext.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks which second weapon a player killer wants for special attacks, and that it keeps it and brings it along.
 *
 * @author cbartram
 */
internal class PkSecondWeaponTest : PkScene() {

    private fun hunter(build: Build, attack: Int, strength: Int, styles: Styles = Styles.MELEE, ranged: Int = 1, vararg bank: Item): Bot {
        val levels = PkBracket.HIGH.kit.levels + mapOf(Skill.ATTACK to attack, Skill.STRENGTH to strength, Skill.RANGED to ranged,
            Skill.DEFENCE to 1)
        val bot = fighter(PkArena.Kit(BotPkPreference(Purpose.VALUE, styles, build), levels, emptyMap(), emptyList()))
        PkArena.tick(2)
        bank.forEach { bot.bank.add(it) }
        return bot
    }

    @Test
    fun eachBuildWantsItsWeapon() {
        assertEquals(1215, PkSpecialWeapons.wanted(hunter(Build.DRAGON_PURE, attack = 60, strength = 60)))
        assertEquals(4153, PkSpecialWeapons.wanted(hunter(Build.GMAUL_PURE, attack = 50, strength = 50)))
        // One that cannot wield the dagger yet takes the maul.
        assertEquals(4153, PkSpecialWeapons.wanted(hunter(Build.DRAGON_PURE, attack = 50, strength = 50)))
        assertNull(PkSpecialWeapons.wanted(hunter(Build.DRAGON_PURE, attack = 49, strength = 99)))
        assertEquals(861, PkSpecialWeapons.wanted(hunter(Build.RANGER_PURE, attack = 1, strength = 1, styles = Styles.RANGED, ranged = 50)))
    }

    @Test
    fun everyVersionOfTheDaggerCounts() {
        for (dagger in PkSpecial.DRAGON_DAGGER.weapons) {
            val bot = hunter(Build.DRAGON_PURE, attack = 60, strength = 49, bank = arrayOf(Item(dagger)))
            assertNull(PkSpecialWeapons.wanted(bot), "Dagger $dagger")
            assertEquals(setOf(dagger), PkSpecialWeapons.kept(bot))
            assertEquals(1, BotTradeIntentions.retained(bot, dagger), "Dagger $dagger must not be sold.")
        }
    }

    @Test
    fun aRichHunterBuysIt() {
        val poor = hunter(Build.DRAGON_PURE, attack = 60, strength = 60, bank = arrayOf(Item(995, 2_000)))
        assertTrue(BotTradeIntentions.purchases(poor).none { it.id == 1215 })
        val rich = hunter(Build.DRAGON_PURE, attack = 60, strength = 60, bank = arrayOf(Item(995, 20_000_000)))
        assertTrue(BotTradeIntentions.purchases(rich).any { it.id == 1215 })
        // Its better main weapon must not make the buying code think that it has what it needs.
        rich.bank.add(Item(4151))
        assertTrue(BotTradeIntentions.purchases(rich).any { it.id == 1215 })
        assertEquals(false, BotTradeBuyingPolicy.satisfiedEquipment(rich, 1215))
    }

    @Test
    fun itGoesIntoThePack() {
        val bot = hunter(Build.DRAGON_PURE, attack = 60, strength = 60, bank = arrayOf(Item(995, 20_000_000), Item(4587, 2),
            Item(1215, 2), Item(4153, 2), Item(385, 200), Item(1129, 2), Item(1095, 2)))
        val plan = PkLoadoutPreparation(bot, bot.actionHandler).plan()
        val carried = plan!!.inventory.map { it.id } + plan.equipment.map { it.id }
        assertTrue(1215 in carried && 4153 in carried, "$carried")
        assertTrue(plan.equipment.any { it.id == 4587 }, "The main weapon stays the scimitar.")
        assertTrue(plan.inventory.filter { it.id == 385 }.sumOf { it.amount } >= 12)
    }
}

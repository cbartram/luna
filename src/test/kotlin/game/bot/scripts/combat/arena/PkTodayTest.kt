package game.bot.scripts.combat.arena

import game.bot.scripts.combat.PkCombatRecovery
import api.predef.*
import api.predef.ext.*
import engine.combat.status.hooks.ImmobilizedStatusEffect
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.PrayerIcon
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * What every player killer does in a fight, however good it is: it switches, prays, holds its distance and eats.
 *
 * @author cbartram
 */
internal class PkTodayTest : PkScene() {

    @Test
    fun praysAgainstTheLastHit() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(385, 20)), skill = LACKLUSTER)
        val archer = fighter(kit(Styles.RANGED, hide, Item(385, 20)), offset = 3)
        PkArena.tick(2)
        PkArena.fight(bot, archer)
        PkArena.fight(archer, bot)
        until(60, "a prayer against arrows") { bot.prayerIcon == PrayerIcon.PROTECT_FROM_MISSILES }
    }

    @Test
    fun choosesTheStyleThatArmourStopsLeast() {
        val bot = fighter(kit(Styles.MELEE_MAGIC, rune, *mage, Item(385, 12), magic = 75))
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 2)
        PkArena.tick(2)
        PkArena.fight(bot, knight)
        PkArena.fight(knight, bot)
        until(60, "magic against heavy armour") { bot.combat.magic.isAutocasting && bot.equipment.weapon?.id == 1387 }
    }

    @Test
    fun frozenBotUsesAStyleThatReaches() {
        val bot = fighter(kit(Styles.MELEE_RANGED, rune + (Equipment.AMMUNITION to Item(892, 100)), Item(861), Item(2503),
            Item(385, 15)))
        val archer = fighter(kit(Styles.RANGED, hide, Item(385, 20)), offset = 6)
        PkArena.tick(2)
        bot.status.add(ImmobilizedStatusEffect(bot, 60.seconds, archer))
        PkArena.fight(bot, archer)
        until(40, "a bow in the hands of a held bot") { bot.equipment.weapon?.id == 861 }
        assertEquals(stage, bot.position)
    }

    @Test
    fun stepsAwayFromAHeldOpponent() {
        val bot = fighter(kit(Styles.RANGED, hide, Item(385, 20)))
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
        PkArena.tick(2)
        PkArena.fight(bot, knight)
        PkArena.fight(knight, bot)
        until(30, "a first shot") { bot.combat.lastAttackSent != null }
        knight.status.add(ImmobilizedStatusEffect(knight, 60.seconds, bot))
        until(30, "distance to a held opponent") { bot.position.computeLongestDistance(knight.position) >= 3 }
    }

    @Test
    fun eatsWhenHealthIsLow() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(385, 5)))
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
        PkArena.tick(2)
        PkArena.fight(bot, knight)
        PkArena.tick(3)
        bot.health = 15
        until(8, "a meal") { bot.inventory.computeAmountForId(385) < 5 }
        assertTrue(bot.health > 15)
    }

    @Test
    fun leavesWithoutFood() {
        val bot = fighter(kit(Styles.MELEE, rune))
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
        PkArena.tick(2)
        val fight = PkArena.fight(bot, knight)
        PkArena.fight(knight, bot)
        PkArena.tick(3)
        bot.health = 20
        until(20, "a flight") { fight.leavesPlayer }
    }

    @Test
    fun eatsBeforeAHitThatCouldKill() {
        assertTrue(PkCombatRecovery.shouldEat(25, 99, incoming = 0, spaced = false))
        assertTrue(PkCombatRecovery.shouldEat(45, 99, incoming = 30, spaced = false))
        assertEquals(false, PkCombatRecovery.shouldEat(60, 99, incoming = 20, spaced = false))
        assertTrue(PkCombatRecovery.shouldEat(50, 99, incoming = 0, spaced = true))
        assertEquals(false, PkCombatRecovery.shouldEat(99, 99, incoming = 99, spaced = true))
    }
}

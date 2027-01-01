package game.bot.scripts.combat.arena

import api.bot.action.PkFightSkill
import api.bot.action.prayer.PkProtection
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import io.luna.game.model.mob.combat.damage.CombatDamageType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks what the hidden skill of a bot changes in its fights.
 *
 * @author cbartram
 */
internal class PkSkillInFightsTest : PkScene() {

    /**
     * Returns the share of [looks] in which [bot] prays against [type], while nobody attacks it.
     */
    private fun shareOfPrayers(bot: Bot, enemy: Bot, type: CombatDamageType, looks: Int): Double {
        val protection = PkProtection(bot, PkFightSkill(bot))
        var right = 0
        repeat(looks) {
            PkArena.tick()
            if (protection.select(enemy) == PkProtection.against(type)) right++
        }
        return right.toDouble() / looks
    }

    @Test
    fun aMasterPraysAgainstTheWeaponItSees() {
        val bot = fighter(kit(Styles.MELEE, rune))
        val archer = fighter(kit(Styles.RANGED, hide), offset = 3)
        PkArena.tick(2)
        assertEquals(0.9, shareOfPrayers(bot, archer, CombatDamageType.RANGED, 2_000), 0.06)
    }

    @Test
    fun aWeakBotWaitsForAHit() {
        val bot = fighter(kit(Styles.MELEE, rune), skill = LACKLUSTER)
        val archer = fighter(kit(Styles.RANGED, hide), offset = 3)
        PkArena.tick(2)
        assertEquals(0.0, shareOfPrayers(bot, archer, CombatDamageType.RANGED, 300))
    }

    @Test
    fun aPrayerComesAfterTheWeaponWasOnScreen() {
        val bot = fighter(kit(Styles.MELEE, rune))
        val enemy = fighter(kit(Styles.RANGED, hide, Item(4587)), offset = 3)
        PkArena.tick(2)
        val protection = PkProtection(bot, PkFightSkill(bot))
        repeat(40) { PkArena.tick(); protection.select(enemy) }
        val delays = ArrayList<Long>()
        repeat(60) { round ->
            val melee = round % 2 == 0
            val before = protection.select(enemy)
            val wanted = PkProtection.against(if (melee) CombatDamageType.MELEE else CombatDamageType.RANGED)
            enemy.equipment.set(Equipment.WEAPON, Item(if (melee) 4587 else 861))
            val drawn = world.currentTick
            assertEquals(before, protection.select(enemy), "A prayer changed in the tick of the switch.")
            for (i in 1..30) {
                PkArena.tick()
                if (protection.select(enemy) == wanted) {
                    if (before != wanted) delays += world.currentTick - drawn
                    break
                }
            }
        }
        assertTrue(delays.size > 30, "Only ${delays.size} switches were answered.")
        assertTrue(delays.min() >= 1)
        assertTrue(delays.count { it <= 3 } > delays.size * 0.7, "$delays")
    }

    @Test
    fun aGoodBotKeepsItsSpecialAttackForAKill() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(1215), Item(385, 20)))
        val enemy = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
        PkArena.tick(2)
        PkArena.fight(bot, enemy)
        repeat(60) {
            PkArena.tick()
            enemy.health = 80
            assertEquals(100, bot.combat.specialBar.energy, "A special attack at a healthy opponent.")
        }
        enemy.health = 12
        until(20, "a special attack with the plain dragon dagger") {
            if (enemy.isAlive && enemy.health > 12) enemy.health = 12
            bot.combat.specialBar.energy < 100 || !enemy.isAlive
        }
    }

    @Test
    fun aWeakBotWastesItsSpecialAttack() {
        var wasted = 0
        repeat(12) {
            val bot = fighter(kit(Styles.MELEE, rune, Item(5698), Item(385, 20)), skill = LACKLUSTER)
            val enemy = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
            PkArena.tick(2)
            PkArena.fight(bot, enemy)
            for (tick in 1..30) {
                PkArena.tick()
                enemy.health = 80
                if (bot.combat.specialBar.energy < 100) {
                    wasted++
                    break
                }
            }
            leave()
        }
        assertTrue(wasted in 2..11, "$wasted of 12 weak bots used it at full health.")
    }

    @Test
    fun everybodyEatsBySkill() {
        fun lowest(skill: Double): Double {
            val healths = ArrayList<Int>()
            repeat(6) {
                val bot = fighter(kit(Styles.MELEE, rune, Item(385, 12)), skill = skill)
                val enemy = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
                PkArena.tick(2)
                PkArena.fight(bot, enemy)
                PkArena.fight(enemy, bot)
                var food = 12
                var health = bot.health
                for (tick in 1..250) {
                    PkArena.tick()
                    if (!bot.isAlive || !enemy.isAlive) break
                    val left = bot.inventory.computeAmountForId(385)
                    if (left < food) healths += health
                    food = left
                    health = bot.health
                }
                leave()
            }
            return healths.map { (it - healths.average()) * (it - healths.average()) }.average()
        }
        assertTrue(lowest(LACKLUSTER) > lowest(MASTER), "A weak bot eats at more different moments than a master.")
    }
}

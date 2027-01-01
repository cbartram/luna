package game.bot.scripts.combat.arena

import api.bot.action.PkFightSkill
import api.bot.action.PkSpecialTiming
import api.predef.*
import api.predef.ext.*
import engine.combat.status.hooks.ImmobilizedStatusEffect
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.PrayerIcon
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Checks how good bots combine special attacks.
 *
 * @author cbartram
 */
internal class PkComboTest : PkScene() {

    /**
     * Lets [bot] fight an opponent that is kept at [health], and returns the ticks at which it used special attacks.
     */
    private val trace = ArrayList<String>()

    private fun specials(bot: Bot, enemy: Bot, health: Int, ticks: Int): List<Long> {
        PkArena.tick(2)
        PkArena.fight(bot, enemy)
        val used = ArrayList<Long>()
        var energy = bot.combat.specialBar.energy
        repeat(ticks) {
            if (enemy.isAlive) enemy.health = health
            PkArena.tick()
            val now = bot.combat.specialBar.energy
            trace += "${world.currentTick}:w${bot.equipment.weapon?.id} e$now d${bot.combat.attackDelay} on${bot.combat.specialBar.isActivated} ${enemy.look.healthPercent}%"
            if (now < energy) used += world.currentTick
            energy = now
        }
        return used
    }

    @Test
    fun twoDragonDaggerSpecialsInARow() {
        val gaps = ArrayList<Long>()
        repeat(10) {
            trace.clear()
            val bot = fighter(kit(Styles.MELEE, rune, Item(5698), Item(385, 20)))
            val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
            val used = specials(bot, enemy, health = 30, ticks = 60)
            if (used.size >= 2) {
                gaps += used[1] - used[0]
                if (gaps.last() > 5) println("SLOW " + trace.filter { it.substringBefore(':').toLong() in used[0] - 3..used[1] + 1 })
            }
            leave()
        }
        // The first one kills some of them.
        assertTrue(gaps.size >= 3, "Only ${gaps.size} of 10 fights saw two special attacks.")
        assertTrue(gaps.count { it <= 5 } >= gaps.size * 0.8, "Ticks between the first two: $gaps")
    }

    @Test
    fun theGraniteMaulFollowsAHitAtOnce() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(4153), Item(385, 20)))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        PkArena.tick(2)
        PkArena.fight(bot, enemy)
        var hit = -1L
        var maul = -1L
        for (tick in 1..80) {
            if (enemy.isAlive) enemy.health = 32
            val energy = bot.combat.specialBar.energy
            val weapon = bot.equipment.weapon?.id
            PkArena.tick()
            // Only an attack sets the full delay until the next one.
            if (weapon == 4587 && bot.combat.attackDelay == bot.combat.weapon.styleDef.speed) hit = world.currentTick - 1
            if (bot.combat.specialBar.energy < energy) {
                maul = world.currentTick - 1
                break
            }
        }
        assertTrue(hit >= 0 && maul >= 0, "hit at $hit, maul at $maul")
        assertTrue(maul - hit <= 3, "The maul came ${maul - hit} ticks after the scimitar.")
        // Both halves of the energy go into one combo.
        until(4, "a second strike of the maul") { bot.combat.specialBar.energy == 0 || !enemy.isAlive }
    }

    @Test
    fun aHeldOpponentAndAChangedPrayerAreOpenings() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(5698)))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        PkArena.tick(2)
        val timing = PkSpecialTiming(bot, PkFightSkill(bot))
        // The health at which the special attack is worth it, from high to low.
        fun from(): Int = (80 downTo 1).first { health ->
            enemy.health = health
            shown(enemy)
            timing.wants(enemy, 5698)
        }
        val closed = from()
        enemy.status.add(ImmobilizedStatusEffect(enemy, 60.seconds, bot))
        PkArena.tick()
        val held = from()
        assertTrue(held > closed, "At $held health while held, at $closed else.")
    }

    /**
     * Shows the health of [bot] to everybody, the way a hit for nothing does.
     */
    private fun shown(bot: Bot) {
        val look = bot.look
        look.javaClass.getDeclaredField("healthPercent").apply { isAccessible = true }.setInt(look, bot.healthPercent)
        look.javaClass.getDeclaredField("healthTick").apply { isAccessible = true }.setLong(look, world.currentTick)
    }

    @Test
    fun aPrayerAgainstMeleeMakesASpecialWorthLess() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(5698)))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        PkArena.tick(2)
        enemy.health = 40
        shown(enemy)
        val timing = PkSpecialTiming(bot, PkFightSkill(bot))
        val open = timing.killChance(enemy, 5698)
        enemy.prayerIcon = PrayerIcon.PROTECT_FROM_MELEE
        assertEquals(open, timing.killChance(enemy, 5698), "Nobody has seen that prayer yet.")
        PkArena.tick()
        shown(enemy)
        assertTrue(timing.killChance(enemy, 5698) < open * 0.8)
    }

    @Test
    fun aMaulThatIsPutAwayDoesNotStrikeWithTheNextWeapon() {
        val bot = fighter(kit(Styles.MELEE, rune + (Equipment.WEAPON to Item(4153)) - Equipment.SHIELD, Item(1333)))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        PkArena.tick(2)
        bot.combat.attack(enemy)
        PkArena.tick(3)
        assertTrue(bot.combat.specialBar.toggleOn())
        assertEquals(50, bot.combat.specialBar.energy)
        bot.equipment.set(Equipment.WEAPON, Item(1333))
        bot.combat.attack(enemy)
        PkArena.tick(12)
        assertEquals(io.luna.game.model.EntityState.ACTIVE, bot.state)
        assertTrue(world.players.any { it === bot }, "The server threw the player out.")
        assertEquals(50, bot.combat.specialBar.energy)
    }

    @Test
    fun aMaulIsPaidForOnce() {
        val bot = fighter(kit(Styles.MELEE, rune + (Equipment.WEAPON to Item(4153)) - Equipment.SHIELD))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        PkArena.tick(2)
        bot.combat.attack(enemy)
        PkArena.tick(3)
        bot.combat.specialBar.toggleOn()
        assertTrue(bot.combat.specialBar.isForced)
        assertEquals(50, bot.combat.specialBar.energy)
        PkArena.tick(3)
        assertEquals(false, bot.combat.specialBar.isForced, "The strike is spent.")
        assertEquals(50, bot.combat.specialBar.energy)
    }

    @Test
    fun theMainWeaponComesBackWithItsShield() {
        val bot = fighter(kit(Styles.MELEE, rune, Item(4153), Item(385, 15)))
        val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
        specials(bot, enemy, health = 28, ticks = 50)
        assertTrue(bot.combat.specialBar.energy < 100, "No maul strike.")
        if (!enemy.isAlive) return
        until(30, "the scimitar and the shield") { bot.equipment.weapon?.id == 4587 && bot.equipment.shield?.id == 1201 }
    }
}

package game.bot.scripts.combat.arena

import api.bot.action.PkFightSkill
import api.bot.action.PkFreezing
import api.bot.action.PkNerve
import api.bot.action.PkRiskBudget
import api.bot.action.PkSkillTuning
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.PrayerIcon
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import io.luna.game.model.mob.combat.CombatSpell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks how bots hold their opponents, change gear, set traps and choose what to risk.
 *
 * @author cbartram
 */
internal class PkFreezeTest : PkScene() {

    private val runes = arrayOf(Item(556, 900), Item(565, 300), Item(560, 300), Item(555, 200), Item(557, 200), Item(561, 200))

    /**
     * Lets an archer with spells fight a knight, and returns whether it held the knight, got away from it and shot.
     */
    private fun holdsAndShoots(magic: Int): Triple<Boolean, Boolean, Boolean> {
        val archer = fighter(kit(Styles.RANGED_MAGIC, hide, Item(1387), *runes, Item(385, 15), magic = magic))
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 1)
        PkArena.tick(2)
        PkArena.fight(archer, knight)
        PkArena.fight(knight, archer)
        var held = false
        var away = false
        var shot = false
        repeat(200) {
            if (archer.health < 50) archer.health = 80
            val arrows = archer.equipment.computeAmountForId(892)
            if (knight.health < 50) knight.health = 80
            PkArena.tick()
            if (!knight.look.isHeld) return@repeat
            held = true
            if (archer.position.computeLongestDistance(knight.position) >= 2) {
                if (archer.equipment.computeAmountForId(892) < arrows) shot = true
                away = true
            }
        }
        leave()
        return Triple(held, away, shot)
    }

    @Test
    fun aMasterHoldsItsOpponentAndShootsFromAfar() {
        for (magic in listOf(20, 50, 79)) {
            val (held, away, shot) = holdsAndShoots(magic)
            assertTrue(held, "Nothing held the knight at Magic $magic.")
            assertTrue(away && shot, "Magic $magic: got away $away, shot $shot")
        }
    }

    @Test
    fun aMasterKnowsWhenNothingHoldsItsOpponent() {
        val mage = fighter(kit(Styles.RANGED_MAGIC, hide, Item(1387), *runes, magic = 79))
        val knight = fighter(kit(Styles.MELEE, hide + (Equipment.WEAPON to Item(4587)) - Equipment.AMMUNITION), offset = 1)
        PkArena.tick(2)
        val freezing = PkFreezing(mage, PkFightSkill(mage))
        fun castsWithin(ticks: Int): Int? = (1..ticks).firstOrNull {
            PkArena.tick()
            freezing.cast(knight)
        }.also { mage.combat.magic.selectedSpell = io.luna.game.model.def.CombatSpellDefinition.NONE }
        assertTrue(castsWithin(20) != null)
        knight.status.add(engine.combat.status.hooks.ImmobilizedStatusEffect(knight, kotlin.time.Duration.parse("3s"), mage))
        PkArena.tick()
        assertEquals(null, castsWithin(4), "The knight is held already.")
        until(10, "the end of the spell") { !knight.look.isHeld }
        assertTrue(castsWithin(30)!! >= 4, "A master waits until a spell can hold again.")
    }

    @Test
    fun ancientCastersChooseIceOnPurpose() {
        val kit = PkArena.Kit(BotPkPreference(Purpose.VALUE, Styles.MAGIC, Build.MAIN),
            // At this level another spell hits harder than the best ice.
            PkBracket.TOP.kits[1].levels + (Skill.MAGIC to 80),
            mapOf(Equipment.WEAPON to Item(4675), Equipment.CHEST to Item(4091), Equipment.LEGS to Item(4093)),
            listOf(Item(555, 900), Item(560, 600), Item(562, 600), Item(565, 300), Item(385, 18)), Spellbook.ANCIENT)
        val mage = fighter(kit)
        val knight = fighter(kit(Styles.MELEE, rune, Item(385, 20)), offset = 4)
        PkArena.tick(2)
        PkArena.fight(mage, knight)
        PkArena.fight(knight, mage)
        until(60, "ice") { knight.look.isHeld }
        assertTrue(mage.logManager.recentEntries().any { "Holding" in it.text && "ice" in it.text })
    }

    private fun ticksToChange(skill: Double): Int {
        val bot = fighter(kit(Styles.MELEE_RANGED, rune + (Equipment.AMMUNITION to Item(892, 100)), Item(861), Item(2503), Item(2497),
            Item(2491), Item(385, 10)), 0, io.luna.game.model.mob.bot.brain.BotPkSkill.uniform(skill))
        val enemy = fighter(kit(Styles.RANGED, hide, Item(385, 10)), offset = 6)
        PkArena.tick(2)
        bot.status.add(engine.combat.status.hooks.ImmobilizedStatusEffect(bot, kotlin.time.Duration.parse("60s"), enemy))
        PkArena.fight(bot, enemy)
        until(60, "a bow") { bot.equipment.weapon?.id == 861 }
        val first = world.currentTick
        for (i in 1..12) {
            if (listOf(2503, 2497, 2491).all { id -> bot.equipment.any { it?.id == id } }) break
            PkArena.tick()
        }
        val ticks = (world.currentTick - first).toInt()
        leave()
        return ticks
    }

    @Test
    fun aMasterChangesSeveralPiecesAtOnce() {
        val master = List(5) { ticksToChange(MASTER) }
        val weak = List(5) { ticksToChange(LACKLUSTER) }
        assertTrue(master.average() <= 1.5, "A master took $master ticks after the bow.")
        assertTrue(weak.average() >= 3, "A weak bot took $weak ticks after the bow.")
    }

    @Test
    fun aMasterAttacksAroundThePrayer() {
        val bot = fighter(kit(Styles.MELEE_RANGED, hide + (Equipment.WEAPON to Item(4587)), Item(861), Item(385, 20)))
        val enemy = fighter(kit(Styles.MELEE, hide + (Equipment.WEAPON to Item(4587)) - Equipment.AMMUNITION), offset = 1)
        PkArena.tick(2)
        PkArena.fight(bot, enemy)
        fun ranged(icon: PrayerIcon): Int {
            var ranged = 0
            repeat(150) {
                enemy.prayerIcon = icon
                if (enemy.isAlive) enemy.health = 80
                PkArena.tick()
                if (bot.combat.weapon.isRanged) ranged++
            }
            return ranged
        }
        val againstMelee = ranged(PrayerIcon.PROTECT_FROM_MELEE)
        val againstRanged = ranged(PrayerIcon.PROTECT_FROM_MISSILES)
        assertTrue(againstMelee > againstRanged + 50, "With a bow $againstMelee and $againstRanged of 150 ticks")
    }

    @Test
    fun skillAndConfidenceRiskMoreAndLossesLess() {
        val usual = PkSkillTuning.nerve(0.45, 0.5, 0)
        assertEquals(1.25, usual, 0.03)
        assertTrue(PkSkillTuning.nerve(0.925, 0.9, 0) > usual)
        assertTrue(PkSkillTuning.nerve(0.45, 0.5, 2) < usual - 0.25)
        assertTrue(PkSkillTuning.nerve(0.0, 0.0, 50) >= 0.5, "It never stops.")
    }

    @Test
    fun aLostFightMakesABotCarefulForAWhile() {
        val bot = fighter(kit(Styles.MELEE, rune))
        PkArena.tick(2)
        bot.bank.add(Item(995, 1_000_000))
        val before = PkRiskBudget.assess(bot, losesItems = true, hunting = true).basisPoints
        val other = PkRiskBudget.assess(bot, losesItems = true).basisPoints
        repeat(3) { PkNerve.lost(bot) }
        val after = PkRiskBudget.assess(bot, losesItems = true, hunting = true).basisPoints
        assertEquals(other, PkRiskBudget.assess(bot, losesItems = true).basisPoints, "Its other trips do not change.")
        assertTrue(after < before && after > before / 3, "$before before, $after after")
        // A limit that somebody else set does not move, such as that of the boss lairs.
        assertEquals(1000, PkRiskBudget.assessor(bot, true, shareOverride = 1000)(emptyList(), emptyList(), false).basisPoints)
    }

    @Test
    fun aHunterWantsRunesToHoldSomebody() {
        val bot = fighter(kit(Styles.MELEE_MAGIC, rune, magic = 55))
        PkArena.tick(2)
        PkFreezing.wantRunes(bot)
        val wanted = api.bot.action.trading.BotTradeIntentions.purchases(bot).map { it.id }
        assertTrue(CombatSpell.SNARE.def.required.filterIsInstance<game.skill.magic.RuneRequirement>().all { it.rune.id in wanted }, "$wanted")
        val soldier = fighter(kit(Styles.MELEE, rune, magic = 55), offset = 5)
        PkArena.tick(2)
        PkFreezing.wantRunes(soldier)
        assertTrue(api.bot.action.trading.BotTradeIntentions.purchases(soldier).none { it.id == 561 })
    }

    @Test
    fun aFeintEndsWithTheOwnWeaponAndShield() {
        var feints = 0
        repeat(8) {
            val bot = fighter(kit(Styles.MELEE_RANGED, rune + (Equipment.AMMUNITION to Item(882, 100)), Item(841), Item(385, 15)))
            val enemy = fighter(kit(Styles.MELEE, rune), offset = 1)
            PkArena.tick(2)
            PkArena.fight(bot, enemy)
            // A bow this weak is only good for a feint.
            repeat(60) {
                enemy.prayerIcon = PrayerIcon.PROTECT_FROM_MELEE
                if (enemy.isAlive) enemy.health = 80
                PkArena.tick()
            }
            feints += bot.logManager.recentEntries().count { "Feint" in it.text }
            enemy.prayerIcon = PrayerIcon.NONE
            until(40, "the own weapon") {
                if (enemy.isAlive) enemy.health = 80
                bot.equipment.weapon?.id == 4587 && bot.equipment.shield?.id == 1201
            }
            leave()
        }
        assertTrue(feints >= 2, "Only $feints feints in 480 ticks.")
    }
}

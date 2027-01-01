package api.bot.action

import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

/**
 * Checks who gets which hidden skill at fighting players, and what it does.
 *
 * @author cbartram
 */
class BotPkSkillTest {

    private val random = Random(267)

    private fun shares(hunter: Boolean): Map<Kind, Double> {
        val drawn = List(20_000) { BotPkSkill.draw(hunter, random).kind() }
        return Kind.entries.associateWith { kind -> drawn.count { it == kind } / 20_000.0 }
    }

    @Test
    fun huntersAreOfAllKinds() {
        val shares = shares(hunter = true)
        assertEquals(0.30, shares.getValue(Kind.LACKLUSTER), 0.02)
        assertEquals(0.40, shares.getValue(Kind.ORDINARY), 0.02)
        assertEquals(0.22, shares.getValue(Kind.GOOD), 0.02)
        assertEquals(0.08, shares.getValue(Kind.MASTER), 0.01)
    }

    @Test
    fun botsThatDoNotHuntNeverBecomeMasters() {
        repeat(20_000) {
            val skill = BotPkSkill.draw(false, random)
            repeat(3) { skill.learn() }
            val veteran = BotPkSkill.load(skill.save().apply { addProperty("fights", 100_000) })
            assertTrue(veteran.kind() != Kind.MASTER)
            assertTrue(Area.entries.none { PkSkillTuning.kindOf(veteran.level(it)) == Kind.MASTER })
        }
        assertTrue(shares(hunter = false).let { it.getValue(Kind.LACKLUSTER) + it.getValue(Kind.ORDINARY) } > 0.95)
    }

    @Test
    fun areasAreDrawnOneByOne() {
        val apart = List(5_000) { BotPkSkill.draw(true, random) }.count { skill ->
            val kinds = Area.entries.map { PkSkillTuning.kindOf(skill.level(it)).ordinal }
            kinds.max() - kinds.min() >= 2
        }
        assertTrue(apart > 1_000, "Only $apart of 5000 bots are good at one thing and bad at another.")
    }

    @Test
    fun fightsTeachALittle() {
        val skill = BotPkSkill.uniform(0.40)
        repeat(200) { skill.learn() }
        val after = skill.level(Area.PRAYER)
        assertTrue(after > 0.44 && after < 0.48, "Level $after")
        repeat(100_000) { skill.learn() }
        assertTrue(skill.level(Area.PRAYER) < 0.4801)
    }

    @Test
    fun aSavedSkillComesBack() {
        val skill = BotPkSkill.draw(true, random)
        repeat(7) { skill.learn() }
        val loaded = BotPkSkill.load(skill.save())
        assertEquals(7, loaded.fights())
        for (area in Area.entries) assertEquals(skill.level(area), loaded.level(area), 1e-12)
        assertEquals(skill.kind(), loaded.kind())
    }

    @Test
    fun aSaveWithoutAnAreaUsesTheOverallTalent() {
        val saved = BotPkSkill.uniform(0.7).save().apply { remove("FREEZING") }
        assertEquals(0.7, BotPkSkill.load(saved).level(Area.FREEZING), 1e-9)
    }

    @Test
    fun reactionsFollowTheKind() {
        val expected = mapOf(Kind.LACKLUSTER to 4..6, Kind.ORDINARY to 3..4, Kind.GOOD to 2..3, Kind.MASTER to 1..2)
        for ((kind, ticks) in expected) {
            val rolls = List(2_000) { PkSkillTuning.reaction(PkSkillTuning.middleOf(kind), 0, random) }
            assertEquals(ticks, rolls.min()..rolls.max(), kind.name)
        }
    }

    @Test
    fun nobodyReactsInTheSameTickOrIsPerfect() {
        for (level in listOf(0.0, 0.5, 1.0)) for (stress in 0..3) {
            assertTrue(List(2_000) { PkSkillTuning.reaction(level, stress, random) }.min() >= 1)
            assertTrue(PkSkillTuning.right(level, stress) < 0.96)
        }
    }

    @Test
    fun pressureMakesEverybodyWorse() {
        for (kind in Kind.entries) {
            val level = PkSkillTuning.middleOf(kind)
            assertTrue(PkSkillTuning.right(level, 2) < PkSkillTuning.right(level, 0))
            val calm = List(4_000) { PkSkillTuning.reaction(level, 0, random) }.average()
            assertTrue(List(4_000) { PkSkillTuning.reaction(level, 2, random) }.average() > calm + 0.2)
        }
    }

    @Test
    fun killChancesAddUp() {
        val sure = PkSpecialTiming.Hit(9, 1.0)
        assertEquals(1.0, PkSpecialTiming.chanceOfAtLeast(0, listOf(sure)), 1e-9)
        assertEquals(0.5, PkSpecialTiming.chanceOfAtLeast(5, listOf(sure)), 1e-9)
        assertEquals(0.0, PkSpecialTiming.chanceOfAtLeast(10, listOf(sure)), 1e-9)
        assertEquals(0.01, PkSpecialTiming.chanceOfAtLeast(18, listOf(sure, sure)), 1e-9)
        assertEquals(0.25, PkSpecialTiming.chanceOfAtLeast(5, listOf(PkSpecialTiming.Hit(9, 0.5))), 1e-9)
    }
}

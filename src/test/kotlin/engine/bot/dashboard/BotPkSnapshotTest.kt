package engine.bot.dashboard

import api.bot.script.InventoryProductionFixtures
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * Checks what the dashboard tells about the hidden skill of player killers.
 *
 * @author cbartram
 */
class BotPkSnapshotTest {

    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val pk = BotPkPreference(BotPkPreference.Purpose.VALUE, BotPkPreference.Styles.MELEE_RANGED,
        BotPkPreference.Build.DRAGON_PURE)

    private fun saved(skill: BotPkSkill?) = JsonObject().apply {
        add("pk", pk.save())
        skill?.let { add("pkSkill", it.save()) }
    }

    @Test fun aHunterShowsItsSkill() {
        val fixture = BotDetailFixture()
        fixture.bot.preferences.load(fixture.bot.preferences.save().apply {
            add("pk", pk.save())
            add("pkSkill", BotPkSkill.uniform(0.7).save())
        })
        val shown = BotPkSnapshot.of(fixture.bot)!!
        assertEquals("DRAGON_PURE", shown.build)
        assertEquals(Kind.GOOD, shown.skill!!.kind)
        assertEquals(Area.entries.toList(), shown.skill!!.areas.map { it.name })
        assertEquals(0.7, shown.skill!!.areas.first().level, 1e-9)
    }

    @Test fun aSaveShowsTheSame() {
        val skill = BotPkSkill.uniform(0.95)
        repeat(3) { skill.learn() }
        val shown = BotPkSnapshot.of(saved(skill))!!
        assertEquals(Kind.MASTER, shown.skill!!.kind)
        assertEquals(3, shown.skill!!.fights)
        assertEquals("MELEE_RANGED", shown.styles)
    }

    @Test fun anOldSaveHasNoSkillYet() {
        val shown = BotPkSnapshot.of(saved(null))!!
        assertEquals("VALUE", shown.purpose)
        assertNull(shown.skill)
    }

    @Test fun otherBotsShowNothing() {
        assertNull(BotPkSnapshot.of(BotDetailFixture().bot))
        assertNull(BotPkSnapshot.of(null))
        assertNull(BotPkSnapshot.of(JsonObject().apply { add("pk", JsonNull.INSTANCE) }))
    }
}

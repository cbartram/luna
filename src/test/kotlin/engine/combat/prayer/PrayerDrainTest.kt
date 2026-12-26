package engine.combat.prayer

import api.bot.script.InventoryProductionFixtures
import api.predef.SKILL_PRAYER
import io.luna.game.action.Action
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import kotlin.math.abs

/**
 * Runs the prayer drain action through a real action queue, one world tick at a time, and compares what it takes with
 * the drain rate and resistance of each prayer set.
 *
 * @author cbartram
 */
class PrayerDrainTest {

    companion object {
        @JvmStatic @BeforeAll fun definitions() {
            InventoryProductionFixtures.initializeCombat()
            for (prayer in CombatPrayer.VALUES) {
                if (VarpDefinition.ALL.get(prayer.varp).isEmpty) {
                    VarpDefinition.ALL.storeDefinition(VarpDefinition(prayer.varp, 0))
                }
            }
        }

        private const val POINTS = 1_000_000
    }

    private lateinit var bot: Bot
    private lateinit var prayers: CombatPrayerSet
    private var tick = 0L
    private var points = POINTS
    private var bonus = 0

    @BeforeEach fun player() {
        points = POINTS
        bot = InventoryProductionFixtures.bot()
        val world = bot.world
        `when`(world.currentTick).thenAnswer { tick }
        val prayer = bot.skill(SKILL_PRAYER)
        `when`(prayer.staticLevel).thenReturn(99)
        `when`(prayer.level).thenAnswer { points }
        org.mockito.Mockito.doAnswer { points = it.getArgument(0); null }.`when`(prayer).level =
            org.mockito.ArgumentMatchers.anyInt()
        val equipment = bot.equipment
        // The fixture bot is a mock, so actions are handed to its real queue here.
        org.mockito.Mockito.doAnswer { bot.actions.submit(it.getArgument(0)); null }.`when`(bot)
            .submitAction(org.mockito.ArgumentMatchers.any(Action::class.java))
        `when`(equipment.getBonus(EquipmentBonus.PRAYER)).thenAnswer { bonus }
        prayers = CombatPrayerSet(bot)
        val combat = bot.combat
        `when`(combat.prayers).thenReturn(prayers)
    }

    @AfterEach fun resetTheTick() {
        val world = bot.world
        `when`(world.currentTick).thenReturn(0)
    }

    /** Runs [ticks] ticks: the clicks of a tick come before the actions of that tick, as in the game loop. */
    private fun run(ticks: Int, clicks: (Int) -> Unit = {}) {
        for (index in 0 until ticks) {
            clicks(index)
            bot.actions.process()
            tick++
        }
    }

    private val taken get() = POINTS - points

    @Test fun heldPrayersDrainAtTheSameRateAsBefore() {
        val sets = listOf(listOf(CombatPrayer.THICK_SKIN),
                          listOf(CombatPrayer.PROTECT_FROM_MELEE),
                          listOf(CombatPrayer.BURST_OF_STRENGTH, CombatPrayer.CLARITY_OF_THOUGHT,
                                 CombatPrayer.THICK_SKIN),
                          listOf(CombatPrayer.PROTECT_FROM_MAGIC, CombatPrayer.RAPID_HEAL))
        for (set in sets) {
            for (prayerBonus in listOf(0, 7, 29)) {
                player()
                bonus = prayerBonus
                set.forEach(prayers::activate)
                val ticks = 3000
                run(ticks + 1)
                // The points the five tick timer took over the same time: the whole resistances in the drain.
                val before = ticks * set.sumOf { it.drain } / (60 + 2 * prayerBonus)
                assertTrue(abs(taken - before) <= 1, "$set bonus $prayerBonus took $taken, before $before")
                bot.actions.interruptAll()
            }
        }
    }

    @Test fun aPointGoesOnlyWhenTheCounterPassesTheResistance() {
        prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
        // The tick of the click adds nothing, then 12 a tick: 60 is reached on the fifth, and passed on the sixth.
        run(6)
        assertEquals(0, taken)
        run(1)
        assertEquals(1, taken)
    }

    @Test fun turningPrayersOffAndOnWithinEveryTickIsFree() {
        run(500) {
            prayers.deactivateAll()
            prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
        }
        assertEquals(0, taken)
    }

    @Test fun turningPrayersOffForAWholeTickNowAndThenStillDrains() {
        // On for four ticks and off for one: three of the five ticks count.
        run(500) {
            if (it % 5 == 0) prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
            if (it % 5 == 4) prayers.deactivateAll()
        }
        assertEquals((100 * 3 * 12 - 1) / 60, taken)
    }

    @Test fun theCounterSurvivesEveryPrayerGoingOffUntilItIsReset() {
        prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
        run(5)
        prayers.deactivateAll()
        run(3)
        prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
        run(3)
        assertEquals(1, taken)

        prayers.deactivateAll()
        prayers.resetDrain()
        points = POINTS
        prayers.activate(CombatPrayer.PROTECT_FROM_MELEE)
        run(6)
        assertEquals(0, taken)
    }
}

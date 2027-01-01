package engine.bot.coordinator.skill

import api.bot.action.food.BotFood
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.coordinator.skill.SlayerValue.Value
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.combat.npc.SlayerKit
import game.skill.slayer.ActiveSlayerTask
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerRewards.slayerPoints
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.`when`
import java.util.EnumSet
import kotlin.time.Duration.Companion.minutes

/**
 * Which tasks bots do before other combat, pay to drop or have replaced.
 *
 * @author cbartram
 */
internal class SlayerTaskChoiceTest {

    companion object {

        private const val BRONZE_SCIMITAR = 1321
        private const val SHARK = 385

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private val original = SlayerValue.appraise

    @AfterEach
    fun restore() {
        SlayerValue.appraise = original
    }

    private var byPurpose = emptyMap<BotGearPurpose, Value>()

    private fun judge(task: Value?, average: Double = 0.0, ordinary: Double? = null) {
        SlayerValue.appraise = {
            object : SlayerValue.Appraisal {
                override fun task(type: SlayerTaskType) = task
                override fun task(type: SlayerTaskType, purpose: BotGearPurpose) = byPurpose[purpose]
                override fun master(master: SlayerMaster) = average
                override fun ordinaryCoins() = ordinary
            }
        }
    }

    private fun bot(combat: Int, task: SlayerTaskType? = SlayerTaskType.SCORPION,
                    master: SlayerMaster = SlayerMaster.TURAEL): Bot {
        val bot = InventoryProductionFixtures.bot()
        // The wilderness check asks the bot as a player.
        `when`(bot.asPlr()).thenReturn(bot)
        // Deep stubs can not make the set of places that the camp checks read.
        doReturn(EnumSet.noneOf(SubZone::class.java)).`when`(bot).subZones
        `when`(bot.combatLevel).thenReturn(combat)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_SLAYER)) {
            `when`(bot.skill(id).level).thenReturn(70)
            `when`(bot.skill(id).staticLevel).thenReturn(70)
        }
        `when`(bot.attack.level).thenReturn(70)
        `when`(bot.attack.staticLevel).thenReturn(70)
        `when`(bot.strength.level).thenReturn(70)
        `when`(bot.strength.staticLevel).thenReturn(70)
        `when`(bot.slayer.level).thenReturn(70)
        `when`(bot.slayer.staticLevel).thenReturn(70)
        InventoryProductionFixtures.inventory(bot, Item(BRONZE_SCIMITAR))
        if (task != null) bot.activeSlayerTask = ActiveSlayerTask(task, master, 40)
        return bot
    }

    @Test
    fun aStrongBotDoesItsTaskBeforeOtherCombat() {
        judge(Value(0.0, 0.0, true), ordinary = 100_000.0)

        assertNotNull(SlayerScriptFactory.combatOuting(bot(100), 30.minutes, training = false))
    }

    @Test
    fun anotherBotLeavesATaskThatPaysNothingForLater() {
        judge(Value(0.0, 0.0, true), ordinary = 100_000.0)
        val bot = bot(60)

        assertNull(SlayerScriptFactory.combatOuting(bot, 30.minutes, training = false))
        assertNotNull(bot.activeSlayerTask)
    }

    @Test
    fun anotherBotDoesATaskFirstThatPaysAsWellAsAnyPlace() {
        judge(Value(100_000.0, 0.0, true), ordinary = 100_000.0)

        assertNotNull(SlayerScriptFactory.combatOuting(bot(60), 30.minutes, training = false))
    }

    @Test
    fun aTaskThatWouldKillTheBotIsReplacedAtTurael() {
        judge(Value(0.0, 0.0, false))
        val bot = bot(60)

        assertTrue(SlayerScriptFactory.shouldReplaceAtTurael(bot, bot.activeSlayerTask!!))
    }

    @Test
    fun aWildernessTaskIsNotJudged() {
        judge(Value(0.0, 0.0, false), ordinary = 100_000.0)
        val bot = bot(100, SlayerTaskType.SCORPION, SlayerMaster.KRYSTILIA)
        bot.slayerPoints = 100

        assertFalse(SlayerScriptFactory.worthSkipping(bot, bot.activeSlayerTask!!))
    }

    @Test
    fun aStrongBotPaysToDropAPoorTaskWhenItHasThePoints() {
        judge(Value(1_000.0, 0.0, true), average = 100_000.0)
        val bot = bot(100)

        assertFalse(SlayerScriptFactory.worthSkipping(bot, bot.activeSlayerTask!!))
        bot.slayerPoints = 30
        // It does not drop every poor task, but decides each time a new one comes.
        val dropped = (1..60).count {
            bot.activeSlayerTask = ActiveSlayerTask(SlayerTaskType.SCORPION, SlayerMaster.TURAEL, 40)
            SlayerScriptFactory.worthSkipping(bot, bot.activeSlayerTask!!)
        }
        assertTrue(dropped > 20, "$dropped")
    }

    @Test
    fun aTaskTheBotKeptIsNotWeighedAgain() {
        judge(Value(1_000.0, 0.0, true), average = 100_000.0)
        val bot = bot(100)
        bot.slayerPoints = 30
        bot.activeSlayerTask!!.weighed = true

        assertFalse(SlayerScriptFactory.worthSkipping(bot, bot.activeSlayerTask!!))
    }

    @Test
    fun aBotThatDoesNotTrainSlayerKeepsItsPoints() {
        judge(Value(1_000.0, 0.0, true), average = 100_000.0)
        val bot = bot(60)
        bot.slayerPoints = 30

        assertFalse(SlayerScriptFactory.worthSkipping(bot, bot.activeSlayerTask!!))
    }

    @Test
    fun aWeakBotGetsNoNewTaskFromOrdinaryCombat() {
        assertNull(SlayerScriptFactory.combatOuting(bot(60, task = null), 30.minutes, training = false))
    }

    @Test
    fun aTaskThatRulesOutAStyleHasNoPlaceForIt() {
        assertFalse(SlayerKit.suits(SlayerTaskType.WATERFIEND, BotGearPurpose.RANGED))
        assertTrue(SlayerKit.suits(SlayerTaskType.CAVE_KRAKEN, BotGearPurpose.MAGIC))
        assertTrue(SlayerScriptFactory.valueCamps(bot(126), SlayerTaskType.CAVE_KRAKEN, BotGearPurpose.MELEE,
            hasDragonShield = false, wilderness = false).isEmpty())
    }

    @Test
    fun theMonstersThatPayAreOpenToTheStrongBotsThereAre() {
        for (name in listOf("Kurask", "Gargoyle", "Nechryael", "Abyssal demon")) {
            val zone = if (name == "Kurask") SubZone.FREMENNIK_SLAYER_DUNGEON else SubZone.SLAYER_TOWER_SECOND_FLOOR
            assertTrue(SlayerScriptFactory.campMinimum(zone, name)!! <= 85, name)
        }
        assertTrue(SlayerScriptFactory.campMinimum(SubZone.SMOKE_DUNGEON)!! <= 80)
    }

    @Test
    fun aHuntStartsWithFoodAsAnyFightDoes() {
        val bot = bot(100, task = null)
        `when`(bot.slayer.level).thenReturn(85)

        assertFalse(SlayerScriptFactory.mayHunt(bot))
        InventoryProductionFixtures.bank(bot, Item(SHARK, BotFood.MONSTER_TRIP))
        assertTrue(SlayerScriptFactory.mayHunt(bot))
    }

    @Test
    fun aTaskIsFoughtWithTheDisciplineItPaysMostWith() {
        byPurpose = mapOf(BotGearPurpose.MAGIC to Value(1_000.0, 0.0, true),
            BotGearPurpose.MELEE to Value(90_000.0, 0.0, true), BotGearPurpose.RANGED to Value(0.0, 0.0, false))
        judge(Value(90_000.0, 0.0, true))
        val bot = bot(100)

        assertEquals(listOf(BotGearPurpose.MELEE, BotGearPurpose.MAGIC, BotGearPurpose.RANGED),
            SlayerScriptFactory.disciplineOrder(bot, bot.activeSlayerTask!!))
    }

    @Test
    fun aTasksPlacesAreThoseTheBotIsStrongEnoughFor() {
        fun zones(combat: Int) = SlayerScriptFactory.valueCamps(bot(combat), SlayerTaskType.SCORPION,
            BotGearPurpose.MELEE, hasDragonShield = false, wilderness = false).map { it.first }

        assertTrue(SubZone.DWARVEN_MINE in zones(60))
        assertTrue(zones(20).isEmpty())
    }
}

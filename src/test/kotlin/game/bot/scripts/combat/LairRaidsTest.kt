package game.bot.scripts.combat

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.bot.scripts.combat.LairRaid.Phase
import game.content.wildernessLairs.LairFee
import game.content.wildernessLairs.WildernessLair
import game.content.wildernessLairs.WildernessLair.*
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.LairRaidSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Checks what attracts raids to the lairs of the Wilderness bosses, who goes, and how a raid runs.
 *
 * @author cbartram
 */
class LairRaidsTest {

    companion object {
        private const val START = 1_000_000_000L
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initializeCombat()
    }

    private var frequency = 1.0
    private var clanShare = 1.0
    private var ambushShare = 0.0
    private val hunting = HashSet<Bot>()
    private val clans = HashMap<Bot, Int>()

    private val raids = LairRaids(settings = { LairRaidSettings(frequency, 20, clanShare, ambushShare) },
                                  roll = { 0.0 },
                                  onTrip = { bot, _ -> bot in hunting },
                                  available = { _, _, _ -> true },
                                  send = { bot, _, _ -> hunting.add(bot); true },
                                  clanOf = { clans[it] ?: 1 })

    @BeforeEach
    fun open() {
        WildernessLair.allOpen = true
    }

    @AfterEach
    fun close() {
        WildernessLair.allOpen = false
    }

    private fun bot(level: Int, coins: Int = 1_000_000): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.isBot).thenReturn(true)
        `when`(it.isAlive).thenReturn(true)
        `when`(it.state).thenReturn(EntityState.ACTIVE)
        `when`(it.combatLevel).thenReturn(level)
        `when`(it.combat.inCombat()).thenReturn(false)
        InventoryProductionFixtures.bank(it, Item(COINS, coins))
        at(it, Position(3200, 3200))
    }

    private fun at(bot: Bot, position: Position) {
        `when`(bot.position).thenReturn(position)
    }

    private fun minute(count: Int) = START + count.minutes.inWholeMilliseconds

    /** Makes [lair] worth a raid and lets [bots] hear of it. */
    private fun raid(lair: WildernessLair, bots: List<Bot>): LairRaid? {
        raids.review(bots, START)
        repeat(3) { raids.heat.killed(lair, START) }
        raids.review(bots, minute(1))
        return raids.raidOn(lair)
    }

    @Test
    fun killsDropsAndVisitorsHeatALairUntilItCoolsDown() {
        val heat = LairHeat()
        heat.killed(VETION, START)
        heat.dropped(VETION, LairHeat.LARGE_DROP - 1, START)
        assertEquals(LairHeat.KILL, heat.of(VETION, START), 0.001)
        heat.dropped(VETION, LairHeat.LARGE_DROP, START)
        heat.visited(VETION, 3, 1.minutes, START)
        val hot = LairHeat.KILL + LairHeat.DROP + 3 * LairHeat.VISITOR_PER_MINUTE
        assertEquals(hot, heat.of(VETION, START), 0.001)
        assertEquals(hot / 2, heat.of(VETION, START + LairHeat.HALF_LIFE.inWholeMilliseconds), 0.001)
        assertEquals(0.0, heat.of(CALLISTO, START))
        repeat(50) { heat.killed(VETION, START) }
        assertEquals(LairHeat.MOST, heat.of(VETION, START), 0.001)
    }

    @Test
    fun aRaidNeedsAKillSinceTheLastOneAndAPause() {
        val heat = LairHeat()
        heat.visited(VETION, 5, 1.minutes, START)
        assertFalse(heat.allowsRaid(VETION, START))
        heat.killed(VETION, START)
        assertTrue(heat.allowsRaid(VETION, START))
        heat.raided(VETION, 20.minutes, START)
        assertFalse(heat.allowsRaid(VETION, minute(21)))
        heat.killed(VETION, minute(5))
        assertFalse(heat.allowsRaid(VETION, minute(19)))
        assertTrue(heat.allowsRaid(VETION, minute(20)))
    }

    @Test
    fun raidsComeSoonerToAHotLairAndNeverWhenSwitchedOff() {
        raids.heat.killed(VETION, START)
        val cool = raids.chance(VETION, 1.minutes, START)
        repeat(5) { raids.heat.killed(VETION, START) }
        assertTrue(raids.chance(VETION, 1.minutes, START) > cool)
        assertTrue(cool > 0)
        frequency = 0.0
        assertEquals(0.0, raids.chance(VETION, 1.minutes, START))
    }

    @Test
    fun aClanGathersGoesInTogetherAndLeaves() {
        val clan = List(4) { bot(75) }
        val raid = raid(VETION, clan)!!
        assertTrue(raid.isClan)
        assertEquals(clan.toSet(), raid.members.toSet())
        assertTrue(raids.together(clan[0], clan[1]))
        assertEquals(VETION.outside, raid.goal())

        clan.drop(1).forEach { at(it, VETION.outside) }
        raids.review(clan, minute(2))
        assertEquals(Phase.GATHERING, raid.phase)
        at(clan[0], VETION.outside)
        raids.review(clan, minute(3))
        assertEquals(Phase.RAIDING, raid.phase)

        val below = Position(3295, 10200, 1)
        assertTrue(raid.goal() in VETION.area)
        assertTrue(raid.covers(below))
        assertTrue(raid.covers(Position(3346, 10290)))
        assertFalse(raid.covers(Position(3100, 3600)))
        clan.forEach { at(it, below) }
        raids.review(clan, minute(4))
        assertSame(raid, raids.raidOn(VETION))
        raids.heat.killed(VETION, minute(4))
        raids.review(clan, minute(9))
        assertNull(raids.raidOf(clan[0]))
        assertFalse(raids.heat.allowsRaid(VETION, minute(28)))
    }

    @Test
    fun alliesOfOtherClansFillTheParty() {
        val bots = List(5) { bot(75) }
        bots.drop(3).forEachIndexed { index, bot -> clans[bot] = index + 2 }
        val raid = raid(VENENATIS, bots)!!
        assertEquals(bots.toSet(), raid.members.toSet())
    }

    @Test
    fun aRaidWithoutEnoughMembersAtTheDoorIsOff() {
        val clan = List(3) { bot(75) }
        val raid = raid(CALLISTO, clan)!!
        at(clan[0], CALLISTO.outside)
        raids.review(clan, minute(10))
        assertEquals(Phase.GATHERING, raid.phase)
        assertNull(raids.raidOn(CALLISTO))
        assertNull(raids.raidOf(clan[0]))
    }

    @Test
    fun theWeakAndThePoorStayAtHome() {
        assertNull(raid(VETION, List(6) { bot(LairRaids.GROUP_LEVEL - 1) }))
        assertNull(raid(CALLISTO, List(6) { bot(100, coins = LairFee.FEE) }))
    }

    @Test
    fun onlyASinglePkerOfAHigherLevelComesToASmallDen() {
        assertNull(raid(ARTIO, List(6) { bot(LairRaids.SINGLE_LEVEL - 1) }))
        val raid = raid(SPINDEL, List(6) { bot(LairRaids.SINGLE_LEVEL) })!!
        assertFalse(raid.isClan)
        assertEquals(1, raid.members.size)
    }

    @Test
    fun raidsNeverTakeMoreThanTheirShareOfPkers() {
        val bots = List(12) { bot(90) }
        for (lair in listOf(VETION, CALLISTO, VENENATIS)) repeat(3) { raids.heat.killed(lair, minute(1)) }
        raids.review(bots, START)
        raids.review(bots, minute(1))
        assertEquals(LairRaids.PARTY.last, bots.count { raids.raidOf(it) != null })
    }

    @Test
    fun noRaidStartsWhileOthersHaveTooManyPkers() {
        val bots = List(30) { bot(90) }
        hunting += bots
        for (lair in listOf(VETION, CALLISTO)) repeat(3) { raids.heat.killed(lair, minute(1)) }
        raids.review(bots, START)
        raids.review(bots, minute(1))
        assertEquals(10, bots.count { raids.raidOf(it) != null })
        hunting -= bots.filter { raids.raidOf(it) == null }.toSet()
        repeat(3) { raids.heat.killed(VENENATIS, minute(2)) }
        raids.review(bots, minute(2))
        assertNull(raids.raidOn(VENENATIS))
    }

    @Test
    fun anAmbushWaitsOnTheWayOut() {
        ambushShare = 1.0
        clanShare = 0.0
        val raid = raid(ARTIO, listOf(bot(90)))!!
        assertEquals(ARTIO.outside, raid.ambush)
        assertEquals(ARTIO.outside, raid.meeting)
        assertNull(raid.entrance)
        assertTrue(LairRaid.ambushes(VETION, clan = true).all { it in ESCAPE_CAVES.area })
    }

    @Test
    fun calmBotsAndStrongPartiesStayMoreOften() {
        assertTrue(LairLookout.chanceToLeave(0.2, canTake = false) > LairLookout.chanceToLeave(0.9, canTake = false))
        assertTrue(LairLookout.chanceToLeave(0.5, canTake = true) < LairLookout.chanceToLeave(0.5, canTake = false))
        assertNotNull(LairLookout.chanceToLeave(Double.NaN, canTake = true))
    }
}

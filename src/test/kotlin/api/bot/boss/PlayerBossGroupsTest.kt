package api.bot.boss

import api.bot.boss.PlayerBossGroup.Status
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import engine.bot.gear.BotGearPurpose
import game.content.bossGroup.BossGroupMenu
import game.obj.entrances.ScurriusLair
import io.luna.game.model.EntityState
import io.luna.game.model.Locatable
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Checks the groups that players call together: who is in them, when they set off, and what happens to the bots when the
 * player leaves.
 *
 * @author cbartram
 */
class PlayerBossGroupsTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private var now = 1_000_000L
    private val bank = SubZone.VARROCK_EAST_BANK
    private val place = BossMeetingPlace.of(bank)
    private val lair = SubZone.SCURRIUS_LAIR.inside
    private lateinit var player: Player

    @BeforeEach
    fun setUp() {
        BossOutings.clock = { now }
        player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.username).thenReturn("leader")
        `when`(player.isAlive).thenReturn(true)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.position).thenReturn(bank.inside)
    }

    @AfterEach
    fun tearDown() {
        PlayerBossGroups.clear()
        BossOutings.clear()
        BossOutings.clock = System::currentTimeMillis
    }

    private fun bot(name: String, position: Position = bank.inside): Bot {
        val bot = mock(Bot::class.java, RETURNS_DEEP_STUBS)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.isAlive).thenReturn(true)
        `when`(bot.state).thenReturn(EntityState.ACTIVE)
        `when`(bot.username).thenReturn(name)
        `when`(bot.attributes()).thenReturn(AttributeMap())
        `when`(bot.preferences.dislikesPlayer(anyString())).thenReturn(false)
        `when`(bot.position).thenReturn(position)
        `when`(bot.isWithinDistance(any(Locatable::class.java), anyInt())).thenReturn(true)
        `when`(bot.scriptStack.scripts).thenReturn(emptyList())
        return bot
    }

    private fun call(size: Int = 2) = PlayerBossGroups.create(player, BossTarget.SCURRIUS, size, place)!!

    /**
     * Lets a bot join and gives it the script of the trip, as [BossCalls] does.
     */
    private fun join(group: PlayerBossGroup, bot: Bot): BossOutings.Member {
        val member = BossOutings.join(bot, group.session)!!
        val script = BossRecruitment.script(bot, group.target, BotGearPurpose.MELEE, 90.minutes, true)
        script.outingMembership = member
        `when`(bot.scriptStack.scripts).thenReturn(listOf(script))
        return member
    }

    private fun moveTo(player: Player, position: Position) = `when`(player.position).thenReturn(position)

    private fun messages(): List<String> = mockingDetails(player).invocations
        .filter { it.method.name == "sendMessage" }.map { it.arguments[0].toString() }

    @Test
    fun aFullGroupWaitsForThePlayer() {
        val group = call()
        val members = listOf(join(group, bot("one")), join(group, bot("two")))
        members.forEach { BossOutings.markPrepared(it.bot) }
        now += BossOutings.MAX_RECRUITMENT_MILLIS - 1
        assertTrue(members.none { BossOutings.travelling(it.bot) })
        assertEquals(listOf(Status.WAITING, Status.WAITING), members.map(group::statusOf))

        assertTrue(PlayerBossGroups.setOff(player))
        assertTrue(members.all { BossOutings.travelling(it.bot) })
        assertFalse(PlayerBossGroups.setOff(player), "It set off twice.")
    }

    @Test
    fun aGroupKeepsRecruitingWithoutMembersUntilItsTimeIsUp() {
        val group = call()
        assertFalse(PlayerBossGroups.setOff(player), "Nobody is there.")
        val member = join(group, bot("one"))
        BossOutings.cancel(member)
        `when`(member.bot.scriptStack.scripts).thenReturn(emptyList())
        assertEquals(listOf(group.session), BossOutings.recruiting())

        now += BossOutings.MAX_RECRUITMENT_MILLIS
        assertTrue(BossOutings.recruiting().isEmpty())
        PlayerBossGroups.review()
        assertNull(PlayerBossGroups.of(player))
        assertTrue(messages().last().contains("waited long enough"))
    }

    @Test
    fun botsAnswerAPlayerBeforeOtherBots() {
        val hosted = BossOutings.joinOrCreate(bot("host"), BossTarget.MOLE, SubZone.FALADOR_EAST_BANK)!!.session
        now += 1_000
        val group = call()
        assertEquals(listOf(group.session, hosted), BossOutings.recruiting())
        // A bot on its way to the same boss from the same bank comes along instead of hosting a party.
        assertSame(group.session, BossOutings.joinOrCreate(bot("loner"), BossTarget.SCURRIUS, bank)!!.session)
        assertEquals(1, group.members.size)
    }

    @Test
    fun onlyTheAskedNumberOfBotsComesAndOnlyThoseWithoutAGrudge() {
        val group = call(size = 1)
        val grudge = bot("grudge")
        `when`(grudge.preferences.dislikesPlayer("leader")).thenReturn(true)
        assertNull(BossOutings.join(grudge, group.session))
        join(group, bot("one"))
        assertNull(BossOutings.join(bot("two"), group.session))
        assertNull(PlayerBossGroups.create(player, BossTarget.SCURRIUS, 1, place), "A player leads one group.")
    }

    @Test
    fun theBotsNearThePlayerFormATrainAndTheOthersHeadForThePlayer() {
        val group = call(size = 3)
        val (first, late, third) = listOf(bot("first"), bot("late", Position(3000, 3360)), bot("third"))
        listOf(first, late, third).forEach { join(group, it) }
        PlayerBossGroups.setOff(player)
        assertSame(player, BossOutings.predecessor(first))
        assertSame(player, BossOutings.predecessor(late))
        assertSame(first, BossOutings.predecessor(third))
        // Nobody has to stay in formation, so the straggler does not end the trip.
        now += BossOutings.STRAGGLER_MILLIS * 2
        assertTrue(BossOutings.canTravel(third))

        // Down the ladder, everybody goes for the player instead of for a bot that is still upstairs.
        moveTo(player, ScurriusLair.OUTSIDE)
        assertSame(player, BossOutings.predecessor(third))
    }

    @Test
    fun theGroupLastsThroughTheFightAndTheBankTrips() {
        val group = call()
        val member = join(group, bot("one"))
        PlayerBossGroups.setOff(player)
        moveTo(member.bot, lair)
        BossOutings.arrived(member.bot)
        assertNull(BossOutings.member(member.bot))
        assertEquals(listOf(member), group.members)
        assertEquals(Status.FIGHTING, group.statusOf(member))

        moveTo(member.bot, bank.inside)
        assertEquals(Status.RESTOCKING, group.statusOf(member))
        PlayerBossGroups.review()
        assertSame(group, PlayerBossGroups.of(player))

        `when`(member.bot.scriptStack.scripts).thenReturn(emptyList())
        PlayerBossGroups.review()
        assertNull(PlayerBossGroups.of(player))
        assertEquals(listOf("one has left your group.", "Nobody is left in your group."), messages().takeLast(2))
    }

    @Test
    fun theBotsFightOnWhenThePlayerLeaves() {
        val group = call()
        val (fighter, walker) = listOf(join(group, bot("fighter")), join(group, bot("walker")))
        PlayerBossGroups.setOff(player)
        moveTo(fighter.bot, lair)
        BossOutings.arrived(fighter.bot)

        PlayerBossGroups.leave(player)
        assertNull(PlayerBossGroups.of(player))
        assertFalse(group.disbanded)
        assertEquals(listOf(fighter, walker), group.members)
        // The one on its way no longer follows anybody, and still goes there.
        assertTrue(BossOutings.travelling(walker.bot))
        assertNull(BossOutings.predecessor(walker.bot))
        assertTrue(BossOutings.canTravel(walker.bot))
    }

    @Test
    fun aPlayerWaitsAWhileBetweenGroupsThatBotsCameTo() {
        call()
        PlayerBossGroups.disband(player)
        val group = call()
        join(group, bot("one"))
        PlayerBossGroups.disband(player)
        assertNull(PlayerBossGroups.create(player, BossTarget.SCURRIUS, 1, place))
        assertEquals(PlayerBossGroups.CALL_SPACING_MILLIS / 1000, PlayerBossGroups.secondsToWait(player).toLong())
        val again = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(again.username).thenReturn("leader")
        assertTrue(PlayerBossGroups.secondsToWait(again) > 0, "Logging in again does not end the wait.")
        now += PlayerBossGroups.CALL_SPACING_MILLIS
        assertNotNull(PlayerBossGroups.create(player, BossTarget.SCURRIUS, 1, place))
    }

    @Test
    fun nobodyFollowsThePlayerIntoTheWilderness() {
        val group = call()
        val member = join(group, bot("one"))
        PlayerBossGroups.setOff(player)
        assertSame(player, BossOutings.predecessor(member.bot))
        moveTo(player, Position(3250, 3560))
        assertNull(BossOutings.predecessor(member.bot))
        assertTrue(BossOutings.travelling(member.bot), "It goes to the boss by itself.")
        assertNull(PlayerBossGroups.here(player))
        moveTo(player, Position(3250, 3517))
        assertNull(BossOutings.predecessor(member.bot), "A bot runs a few more tiles before it notices.")
        assertNull(PlayerBossGroups.here(player), "The place would reach into the Wilderness.")
        moveTo(player, Position(3250, 3500))
        assertSame(player, BossOutings.predecessor(member.bot))
    }

    @Test
    fun `the menu knows a bank for every boss that it offers`() =
        assertEquals(PlayerBossGroups.targets.toSet(), BossGroupMenu.nearestBank.keys)

    @Test
    fun aGroupForVetionMeetsOutsideOfTheWildernessAndIsLargeEnoughWithoutThePlayer() {
        assertTrue(BossTarget.VETION in PlayerBossGroups.targets)
        assertNull(PlayerBossGroups.entrance(BossTarget.VETION))
        assertNotNull(PlayerBossGroups.entrance(BossTarget.SCURRIUS))
        assertEquals(1..PlayerBossGroups.MAX_SIZE, PlayerBossGroups.sizes(BossTarget.SCURRIUS))
        assertEquals(3..PlayerBossGroups.MAX_SIZE, PlayerBossGroups.sizes(BossTarget.VETION))
        assertThrows(IllegalArgumentException::class.java) {
            PlayerBossGroups.create(player, BossTarget.VETION, 2, BossMeetingPlace.of(SubZone.EDGEVILLE_MAIN))
        }
        assertNotNull(PlayerBossGroups.create(player, BossTarget.VETION, 3, BossMeetingPlace.of(SubZone.EDGEVILLE_MAIN)))
    }

    @Test
    fun theSmallestGroupForVetionIsCompanyEnoughForTheMostCarefulBot() {
        val careful = bot("careful")
        `when`(careful.personality.confidence).thenReturn(0.0)
        val others = PlayerBossGroups.sizes(BossTarget.VETION).first - 1
        assertTrue(BossReadiness.fightCompanions(careful, BossTarget.VETION) <= others)
    }

    @Test
    fun aPlaceThatNobodyCanGetToEndsTheGroup() {
        val group = PlayerBossGroups.create(player, BossTarget.SCURRIUS, 2, PlayerBossGroups.here(player)!!)!!
        val first = join(group, bot("one")).bot
        repeat(2) { group.lost += first }
        PlayerBossGroups.review()
        assertSame(group, PlayerBossGroups.of(player), "One bot that is stuck somewhere does not end the group.")
        group.lost += bot("two")
        PlayerBossGroups.review()
        assertTrue(group.disbanded)
        assertNull(PlayerBossGroups.of(player))
        assertTrue(messages().last().startsWith("Nobody finds a way"))
    }

    @Test
    fun aPlayerWhoLogsOutLeaves() {
        val group = call()
        join(group, bot("one"))
        PlayerBossGroups.setOff(player)
        `when`(player.state).thenReturn(EntityState.INACTIVE)
        PlayerBossGroups.review()
        assertNull(group.leader)
        assertFalse(group.disbanded)
        assertNull(PlayerBossGroups.of(player))
    }

    @Test
    fun disbandingOrLeavingTooEarlySendsEverybodyHome() {
        for (end in listOf(PlayerBossGroups::disband, PlayerBossGroups::leave)) {
            now += PlayerBossGroups.CALL_SPACING_MILLIS
            val group = call()
            val member = join(group, bot("one"))
            end(player)
            assertTrue(group.disbanded)
            assertNull(BossOutings.member(member.bot))
            assertTrue(BossOutings.recruiting().isEmpty())
            assertNull(PlayerBossGroups.of(player))
        }
    }

    @Test
    fun walkingIntoTheLairSetsOff() {
        val group = call()
        val member = join(group, bot("one"))
        moveTo(player, lair)
        PlayerBossGroups.review()
        assertFalse(group.started, "The player called from inside, and waits for the others.")
        moveTo(player, ScurriusLair.OUTSIDE)
        PlayerBossGroups.review()
        moveTo(player, lair)
        PlayerBossGroups.review()
        assertTrue(group.started)
        assertEquals(Status.TRAVELLING, group.statusOf(member))
    }

    @Test
    fun thePlayerHearsOfEveryChangeOnce() {
        val group = call()
        val members = listOf(join(group, bot("one")), join(group, bot("two")))
        repeat(2) { PlayerBossGroups.review() }
        assertEquals(2, messages().count { "joins your group" in it })
        members.forEach { BossOutings.markPrepared(it.bot) }
        repeat(2) { PlayerBossGroups.review() }
        assertEquals(2, messages().count { "is waiting at Varrock east bank" in it })
        assertEquals(1, messages().count { "Your group is complete" in it })
    }

    @Test
    fun aMeetingPlaceIsOnTheFloorOfItsTile() {
        val upstairs = BossMeetingPlace.around(Position(3200, 3200, 2), "here")
        assertTrue(upstairs.area.contains(Position(3203, 3200, 2)))
        assertFalse(upstairs.area.contains(Position(3203, 3200, 0)))
        moveTo(player, lair)
        assertNull(PlayerBossGroups.here(player), "Nobody can gather in the lair.")
    }

    @Test
    fun everyGreetingAndFarewellFitsTheChatAndNamesThePlayer() {
        BossOutingSpeechPool.load()
        val bot = bot("one")
        for (speech in listOf(BossOutingSpeechPool.Speech.GREETING, BossOutingSpeechPool.Speech.FAREWELL)) {
            val phrases = generateSequence { BossOutingSpeechPool.take(bot, speech) }.take(100).toSet()
            assertTrue(phrases.size > 1)
            for (phrase in phrases) for (target in BossTarget.entries) {
                val text = phrase.replace("{leader}", "abcdefghijkl").replace("{boss}", target.displayName)
                assertFalse('{' in text) { text }
                assertTrue(text.length <= 80) { text }
            }
        }
    }
}

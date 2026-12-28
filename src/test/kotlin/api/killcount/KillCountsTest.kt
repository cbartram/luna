package api.killcount

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageStack
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.util.Optional

/**
 * Checks which deaths are counted, who gets the count, what players are told and what is saved.
 *
 * @author cbartram
 */
class KillCountsTest {

    companion object {
        private val LAIR = Position(2273, 4698)

        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private fun <T : Player> player(type: Class<T>): T {
        val player = mock(type)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.position).thenReturn(LAIR)
        return player
    }

    private fun human() = player(Player::class.java)

    private fun npc(id: Int, fighters: List<Player> = emptyList()): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(npc.id).thenReturn(id)
        `when`(npc.attributes()).thenReturn(AttributeMap())
        `when`(npc.position).thenReturn(LAIR)
        `when`(npc.combat.damageStack.contributors).thenReturn(fighters)
        return npc
    }

    private fun messages(player: Player) = mockingDetails(player).invocations.filter { it.method.name == "sendMessage" }
        .map { it.arguments[0].toString() }

    @Test fun killsAreCountedAndToldToPlayers() {
        val player = human()
        KillCounts.killed(npc(50), player)
        KillCounts.killed(npc(50), player)
        assertEquals(2, KillCounts.get(player, CountedBoss.KING_BLACK_DRAGON))
        assertEquals("Your King Black Dragon kill count is: @red@2@bla@.", messages(player).last())
    }

    @Test fun theBarrowsCountIsOfChests() {
        val player = human()
        KillCounts.record(player, CountedBoss.BARROWS)
        assertEquals(listOf("Your Barrows chest count is: @red@1@bla@."), messages(player))
    }

    @Test fun ordinaryMonstersAndFirstFormsAreNotCounted() {
        val player = human()
        KillCounts.killed(npc(1), player)
        KillCounts.killed(npc(1158), player)
        KillCounts.killed(npc(2025), player)
        assertTrue(messages(player).isEmpty())
        KillCounts.killed(npc(1160), player)
        assertEquals(1, KillCounts.get(player, CountedBoss.KALPHITE_QUEEN))
    }

    @Test fun botsAreCountedQuietlyAndEventBotsNotAtAll() {
        val bot = player(Bot::class.java)
        `when`(bot.isBot).thenReturn(true)
        KillCounts.killed(npc(3340), bot)
        assertEquals(1, KillCounts.get(bot, CountedBoss.GIANT_MOLE))
        assertTrue(messages(bot).isEmpty())

        val eventBot = player(Bot::class.java)
        `when`(eventBot.isEventBot).thenReturn(true)
        KillCounts.killed(npc(3340), eventBot)
        assertEquals(0, KillCounts.get(eventBot, CountedBoss.GIANT_MOLE))
    }

    @Test fun countsSurviveASaveByBossName() {
        val player = human()
        KillCounts.record(player, CountedBoss.DAGANNOTH_REX)
        val gson = Attribute.getGsonInstance()
        val written = gson.toJson(player.attributes().save())
        assertTrue("dagannoth_rex" in written, written)

        val loaded = human()
        val read = gson.fromJson(written, Map::class.java).entries.associate { it.key as String to it.value as Any }
        loaded.attributes().load(read)
        assertEquals(1, KillCounts.get(loaded, CountedBoss.DAGANNOTH_REX))
        KillCounts.record(loaded, CountedBoss.DAGANNOTH_REX)
        assertEquals(2, KillCounts.get(loaded, CountedBoss.DAGANNOTH_REX))
    }

    @Test fun everyFighterOfScurriusGetsOneCount() {
        val killer = human()
        val helper = human()
        val gone = human()
        `when`(gone.position).thenReturn(Position(3200, 3200))
        val scurrius = npc(ImportedNpcs.npc(7221), listOf(helper, killer, gone))

        KillCounts.noteFighters(scurrius)
        KillCounts.killed(scurrius, killer)

        assertEquals(1, KillCounts.get(killer, CountedBoss.SCURRIUS))
        assertEquals(1, KillCounts.get(helper, CountedBoss.SCURRIUS))
        assertEquals(0, KillCounts.get(gone, CountedBoss.SCURRIUS))
    }

    @Test fun theOthersWhoFoughtAreKnownUntilTheDeathIsOver() {
        val killer = human()
        val helper = human()
        val loggedOut = human()
        val scurrius = npc(ImportedNpcs.npc(7221), listOf(helper, killer, loggedOut))
        KillCounts.noteFighters(scurrius)
        `when`(loggedOut.state).thenReturn(EntityState.INACTIVE)

        KillCounts.killed(scurrius, killer)
        assertEquals(listOf(helper), KillCounts.othersWhoFought(scurrius, killer))
        assertEquals(listOf(helper, killer), KillCounts.othersWhoFought(scurrius, null))

        KillCounts.forgetFighters(scurrius)
        assertTrue(KillCounts.othersWhoFought(scurrius, killer).isEmpty())
    }

    @Test fun fightersOfScurriusAreCountedWithoutAnOwnerOfTheLoot() {
        val helper = human()
        val scurrius = npc(ImportedNpcs.npc(7221), listOf(helper))
        KillCounts.noteFighters(scurrius)
        KillCounts.killed(scurrius, null)
        assertEquals(1, KillCounts.get(helper, CountedBoss.SCURRIUS))
    }

    @Test fun otherBossesOnlyCountForTheOwnerOfTheLoot() {
        val killer = human()
        val helper = human()
        val dragon = npc(50, listOf(killer, helper))
        KillCounts.noteFighters(dragon)
        KillCounts.killed(dragon, killer)
        assertEquals(0, KillCounts.get(helper, CountedBoss.KING_BLACK_DRAGON))
    }

    @Test fun contributorsAreTheOnlinePlayersWhoDealtDamage() {
        val online = human()
        `when`(online.usernameHash).thenReturn(1L)
        val offline = human()
        `when`(offline.usernameHash).thenReturn(2L)
        for (player in listOf(online, offline)) `when`(player.asPlr()).thenReturn(player)
        val world = mock(World::class.java)
        `when`(world.getPlayer(1L)).thenReturn(Optional.of(online))
        `when`(world.getPlayer(2L)).thenReturn(Optional.empty())
        val victim = mock(Npc::class.java)
        `when`(victim.world).thenReturn(world)
        `when`(victim.health).thenReturn(100)

        val stack = CombatDamageStack(victim)
        for (player in listOf(online, offline)) {
            val damage = mock(CombatDamage::class.java)
            `when`(damage.attacker).thenReturn(player)
            `when`(damage.rawAmount).thenReturn(10)
            stack.push(damage)
        }
        assertEquals(listOf(online), stack.contributors)
    }
}

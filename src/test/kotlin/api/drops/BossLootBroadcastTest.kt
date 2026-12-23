package api.drops

import api.bot.script.InventoryProductionFixtures
import api.bot.social.BotNoticeLines
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.WorldLocator
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.util.function.Predicate

/**
 * Checks who hears of a boss's loot and what the message says.
 *
 * @author cbartram
 */
class BossLootBroadcastTest {

    companion object {
        private const val COINS = 995
        private const val RUNE_SCIMITAR = 1333
        private const val LOBSTER = 379
        private val LAIR = Position(2273, 4698)

        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val killer = mock(Player::class.java).also { `when`(it.username).thenReturn("Killer") }
    private val witness = mock(Player::class.java)
    private val bot = mock(Bot::class.java).also { `when`(it.isBot).thenReturn(true) }

    private fun npc(boss: Boolean): Npc {
        val locator = mock(WorldLocator::class.java) { call ->
            if (call.method.name != "findPlayers") return@mock null
            assertEquals(LAIR, call.arguments[0])
            assertEquals(BossLootBroadcast.RADIUS, call.arguments[1])
            val filter = call.getArgument<Predicate<Player>>(2)
            setOf(killer, witness, bot).filter { filter.test(it) }.toSet()
        }
        val world = mock(World::class.java)
        `when`(world.locator).thenReturn(locator)
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(npc.isBoss).thenReturn(boss)
        `when`(npc.world).thenReturn(world)
        `when`(npc.position).thenReturn(LAIR)
        `when`(npc.def().name).thenReturn("King Black Dragon")
        return npc
    }

    private fun messages(player: Player) = mockingDetails(player).invocations.filter { it.method.name == "sendMessage" }
        .map { it.arguments[0].toString() }

    @Test fun onlyOtherHumansHearOfTheLoot() {
        BossLootBroadcast.announce(killer, npc(boss = true), listOf(Item(RUNE_SCIMITAR)))
        assertEquals(listOf("@dre@Killer received loot from King Black Dragon: Rune scimitar."), messages(witness))
        assertTrue(messages(killer).isEmpty())
        assertTrue(messages(bot).isEmpty())
    }

    @Test fun ordinaryMonstersAndEmptyDropsStayQuiet() {
        BossLootBroadcast.announce(killer, npc(boss = false), listOf(Item(RUNE_SCIMITAR)))
        BossLootBroadcast.announce(killer, npc(boss = true), emptyList())
        assertTrue(messages(witness).isEmpty())
    }

    @Test fun equalDropsAreAddedUp() {
        val loot = listOf(Item(COINS, 1_000), Item(LOBSTER), Item(COINS, 500))
        assertEquals("@dre@Killer received loot from Mole: 1,500 x Coins, Lobster.",
                     BossLootBroadcast.lines("Killer", "Mole", loot).single())
    }

    @Test fun longLootWrapsWithoutLosingItems() {
        val ids = listOf(1127, 1163, 1333, 1215, 379, 995, 552, 1079, 1201, 1303)
        val lines = BossLootBroadcast.lines("Killer", "King Black Dragon", ids.map { Item(it, 100) })
        assertTrue(lines.size > 1)
        val text = lines.map { it.removePrefix("@dre@") }
        assertTrue(text.all { BotNoticeLines.width(it) <= 456 })
        assertEquals(ids.size, text.joinToString(" ").split("100 x ").size - 1)
    }
}

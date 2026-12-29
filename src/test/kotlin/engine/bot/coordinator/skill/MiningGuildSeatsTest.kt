package engine.bot.coordinator.skill

import api.bot.zone.SubZone
import api.predef.*
import game.bot.scripts.skills.MineBotScript
import game.skill.mining.Ore
import io.luna.game.model.mob.MobList
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.script.BotScriptStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Optional

/**
 * Checks how many bots at once hunt the high ores of the Mining Guild.
 *
 * @author cbartram
 */
class MiningGuildSeatsTest {

    private fun miner(ore: Ore, zone: SubZone): Bot {
        val script = mock(MineBotScript::class.java)
        `when`(script.ores).thenReturn(setOf(ore))
        `when`(script.originalZones).thenReturn(listOf(zone))
        val stack = mock(BotScriptStack::class.java)
        `when`(stack.findActive(MineBotScript::class.java)).thenReturn(Optional.of(script))
        val bot = mock(Bot::class.java)
        `when`(bot.scriptStack).thenReturn(stack)
        return bot
    }

    private fun online(vararg players: Player) {
        @Suppress("UNCHECKED_CAST")
        val list = mock(MobList::class.java) as MobList<Player>
        `when`(list.iterator()).thenAnswer { players.toMutableList().iterator() }
        `when`(world.players).thenReturn(list)
    }

    @AfterEach
    fun tearDown() = online()

    @Test
    fun oneBotHuntsRuniteAndTwoAdamantite() {
        ScriptFixtures.initialize()
        val bot = mock(Bot::class.java)
        val runite = miner(Ore.RUNE, SubZone.MINING_GUILD)
        val adamant = miner(Ore.ADAMANT, SubZone.MINING_GUILD)

        online(miner(Ore.RUNE, SubZone.DEEP_WILDERNESS_RUNITE_ROCKS), adamant)
        assertFalse(MiningScriptFactory.guildFull(bot, Ore.RUNE))
        assertFalse(MiningScriptFactory.guildFull(bot, Ore.ADAMANT))

        online(runite, adamant, miner(Ore.ADAMANT, SubZone.MINING_GUILD))
        assertTrue(MiningScriptFactory.guildFull(bot, Ore.RUNE))
        assertTrue(MiningScriptFactory.guildFull(bot, Ore.ADAMANT))
        assertFalse(MiningScriptFactory.guildFull(runite, Ore.RUNE))
        assertFalse(MiningScriptFactory.guildFull(bot, Ore.COAL))
    }
}

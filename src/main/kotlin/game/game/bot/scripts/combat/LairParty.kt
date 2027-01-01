package game.bot.scripts.combat

import api.bot.boss.BossTarget
import api.predef.*
import engine.controllers.Controllers.inMultiArea
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.CombatBotScript.InitialState
import game.bot.scripts.combat.npc.LairTrips
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot

/**
 * Bots that are after the same boss of a Wilderness lair, from the walk there until they are home. They stand together
 * against player killers: they fight when they are stronger, and all get away when they are not.
 *
 * @author cbartram
 */
object LairParty {

    /** How near the others have to be to count, in tiles. */
    private const val RADIUS = 16

    /**
     * The lair boss that [player] is after, or `null` if it is no bot on such a trip.
     */
    fun targetOf(player: Player): BossTarget? = (player as? Bot)?.scriptStack?.scripts?.firstNotNullOfOrNull { script ->
        (script as? NpcCombatScript)?.takeIf { !it.isTerminated() && !it.isFinished() }?.bossTarget
    }?.takeIf { it.zone in LairTrips.ZONES }

    /**
     * Whether [first] and [second] are two bots after the same boss.
     */
    fun together(first: Player, second: Player): Boolean =
        first !== second && targetOf(first).let { it != null && it == targetOf(second) }

    /**
     * How [bot] and the others of its party answer [attacker], or `null` if it is on its own. That is also a bot in single
     * combat, where nobody can help it.
     */
    fun answer(bot: Bot, attacker: Player): InitialState? {
        if (!bot.inMultiArea()) return null
        val mates = near(bot).filter { together(bot, it) }
        if (mates.isEmpty()) return null
        if (bot.emotions.isNervousAboutHp && !bot.actionHandler.inventory.hasAnyFood()) return InitialState.RUN
        val party = mates + bot
        val enemies = (near(bot).filter { it.combat.target in party && it !in party } + attacker).distinct()
        return if (isStronger(party, enemies, bot.personality.confidence)) InitialState.ATTACK else InitialState.RUN
    }

    /**
     * Whether [bot], with the others of its party where they can help it, takes a fight against [enemies].
     */
    fun canTake(bot: Bot, enemies: Collection<Player>): Boolean {
        val mates = if (bot.inMultiArea()) near(bot).filter { together(bot, it) } else emptyList()
        return isStronger(mates + bot, enemies, bot.personality.confidence)
    }

    /**
     * Whether [party] takes a fight against [enemies]. With full [confidence] it takes one that is a little uneven, and with
     * none it wants to be sure.
     */
    internal fun isStronger(party: Collection<Player>, enemies: Collection<Player>, confidence: Double): Boolean =
        strength(party) * (0.85 + 0.3 * confidence) >= strength(enemies)

    private fun near(bot: Bot): List<Player> = world.locator.findPlayers(bot.position, RADIUS) { it !== bot && it.isAlive }.toList()

    /**
     * What [players] can do in a fight, by their combat levels and the health that they have left.
     */
    private fun strength(players: Collection<Player>): Double = players.sumOf {
        it.combatLevel * it.health.toDouble() / it.skill(SKILL_HITPOINTS).staticLevel.coerceAtLeast(1)
    }
}

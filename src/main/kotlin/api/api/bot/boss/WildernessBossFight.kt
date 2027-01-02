package api.bot.boss

import api.bot.action.CombatLoadout
import api.bot.bank.Supply
import api.bot.zone.SubZone
import game.combat.npcHooks.WarnedTiles
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot

/**
 * How a bot fights the Crazy archaeologist or the Chaos Fanatic alone: it steps off the tiles where his books or orbs
 * land, puts its weapon back into its hands after the Fanatic took it, and leaves the boss to whoever comes along.
 * It is out in the Wilderness, so the bot also fights back when something else attacks it.
 *
 * @property bot The bot in the fight.
 * @property target Which of the two it is.
 * @author cbartram
 */
internal class WildernessBossFight(private val bot: Bot, private val target: BossTarget) : BossFight {

    companion object {

        /**
         * How long a fight has been over, in ticks, before a bot makes way. Its loot has appeared by then.
         */
        const val YIELD_TICKS = 8
    }

    private val boss = if (target == BossTarget.CHAOS_FANATIC) ChaosFanaticAttack.CHAOS_FANATIC
        else CrazyArchaeologistAttack.CRAZY_ARCHAEOLOGIST

    private val outfit = BossRedress(bot)

    private val dodge = BossDodge(bot, { WarnedTiles.near(bot.position, bot.world.currentTick) }, { tiles, npc ->
        BossDodge.refuge(bot.position, tiles, npc?.position, npc?.size() ?: 1, reach(npc), BossDodge::isOpen)
    })

    /**
     * The last tick on which the bot fought the boss.
     */
    private var foughtAt = Long.MIN_VALUE

    override val onlyBoss: Boolean get() = false

    override val answersBoss: Boolean get() = true

    override val disarms: Boolean get() = target == BossTarget.CHAOS_FANATIC

    override fun canHelp(loadout: CombatLoadout): Boolean = canContinue()

    override fun supplies(): List<Supply> = WildernessBossTrip.supplies

    override fun canContinue(): Boolean =
        BossFood.carriedHealing(bot, target, false) > BossFood.reserveHealing(target, false) &&
            WildernessBossTrip.canPray(bot)

    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = npc.id == boss

    override suspend fun react(allowed: () -> Boolean): Boolean = dodge.dodge(allowed)

    override fun gearLost(loadout: CombatLoadout): Boolean = disarms && outfit.gearLost(loadout)

    override suspend fun redress(loadout: CombatLoadout, allowed: () -> Boolean): Boolean =
        !disarms || outfit.redress(loadout, allowed)

    private fun reach(npc: Npc?): Int = npc?.let { bot.combat.getDefaultAttack(it).interactionPolicy.distance } ?: 1

    override fun makesWay(): Boolean {
        val now = bot.world.currentTick
        val foe = bot.combat.target as? Npc ?: bot.combat.lastCombatWith as? Npc
        if (foe != null && foe.id == boss && foe.isAlive && bot.combat.inCombat()) foughtAt = now
        return bot.position in target.zone.area && (foughtAt == Long.MIN_VALUE || now - foughtAt > YIELD_TICKS) &&
            WildernessBossTrip.isWanted(bot, target)
    }
}

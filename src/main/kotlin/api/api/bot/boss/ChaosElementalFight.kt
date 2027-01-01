package api.bot.boss

import api.bot.action.CombatLoadout
import api.bot.zone.SubZone
import game.combat.npcHooks.chaosElemental.ChaosElementalAttack
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot

/**
 * How a bot fights the Chaos Elemental, whose Madness takes its gear off: it dresses again where it stands and fights
 * on. It is out in the deep Wilderness, so the bot also fights back when something else attacks it. What the trip needs
 * is in [ChaosElementalTrip].
 *
 * @property bot The bot in the fight.
 * @author lare96
 */
internal class ChaosElementalFight(private val bot: Bot) : BossFight {

    private val outfit = BossRedress(bot)

    override val onlyBoss: Boolean get() = false

    override val disarms: Boolean get() = true

    override fun canHelp(loadout: CombatLoadout): Boolean = outfit.slotsOff(loadout).isEmpty()

    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = npc.id == ChaosElementalAttack.CHAOS_ELEMENTAL

    override fun gearLost(loadout: CombatLoadout): Boolean = outfit.gearLost(loadout)

    override suspend fun redress(loadout: CombatLoadout, allowed: () -> Boolean): Boolean =
        outfit.redress(loadout, allowed)
}

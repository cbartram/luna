package game.content.camdozaal

import api.predef.*
import api.predef.ext.contains
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.combat.CombatAction
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The golems of the Ruins of Camdozaal. They lie as heaps of rubble until a player awakens one, which then fights that
 * player. A golem that has been out of combat for a while walks back to its spawn and falls back into rubble.
 *
 * @author cbartram
 */
object CamdozaalGolems {

    /**
     * The heaps of rubble, mapped to the golems they wake up as: chaos, body, mind and flawed.
     */
    val FORMS: Map<Int, Int> = mapOf(10690 to 10689, 10692 to 10691, 10694 to 10693, 10696 to 10695)
        .entries.associate { ImportedNpcs.npc(it.key) to ImportedNpcs.npc(it.value) }

    /**
     * How long a golem that can't get back to its spawn keeps trying, after its last fight.
     */
    private const val GIVE_UP_HOMING_TICKS = 100

    /**
     * Turns the heap of rubble [npc] into its golem, which attacks [player].
     */
    fun awaken(player: Player, npc: Npc) {
        val golem = FORMS[npc.id] ?: return
        if (!npc.isAlive) {
            return
        }
        if (!npc.combat.checkMultiCombat(player)) {
            player.sendMessage("You are already fighting something.")
            return
        }
        npc.transform(golem)
        npc.animation(Animation(ImportedNpcs.animation(8944)))
        npc.combat.attack(player)
    }

    /**
     * Sends every idle golem home and turns it back into rubble. Called once per tick.
     */
    fun process() {
        for (npc in world.npcs.byBaseNpcIds(FORMS.keys)) {
            if (npc.state != EntityState.ACTIVE || npc.id in FORMS || !npc.isAlive || npc.isLocked ||
                npc.combat.isRetreating || npc.combat.target != null || npc.actions.contains(CombatAction::class) ||
                npc.combat.inCombat()) {
                continue
            }
            val timer = npc.combat.timer
            val idleTicks = if (timer.isRunning) timer.durationTicks else Long.MAX_VALUE
            if (npc.position == npc.basePosition || idleTicks >= GIVE_UP_HOMING_TICKS) {
                rest(npc)
            } else if (!npc.navigator.isActive && npc.walking.isEmpty) {
                npc.navigator.navigate(npc.basePosition, false)
            }
        }
    }

    /**
     * Turns [golem] back into rubble, forgetting who damaged it.
     */
    private fun rest(golem: Npc) {
        golem.navigator.cancel()
        golem.walking.clear()
        golem.interact(null)
        golem.combat.damageStack.clear()
        golem.resetTransform()
    }
}

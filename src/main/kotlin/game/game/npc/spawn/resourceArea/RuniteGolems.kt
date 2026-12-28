package game.npc.spawn.resourceArea

import api.predef.*
import api.predef.ext.*
import game.skill.Skills
import game.skill.mining.Ore
import game.skill.mining.Pickaxe
import io.luna.game.action.Action
import io.luna.game.action.ActionType
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Animation
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The runite golems of the Resource Area. A killed golem leaves its head behind as runite rocks, which anybody with the
 * Mining level may mine for one ore.
 *
 * @author cbartram
 */
internal object RuniteGolems {

    /**
     * The Old School numbers of the golem and of its rocks.
     */
    private const val GOLEM = 6600
    private const val ROCKS = 6601

    /**
     * How long the rocks stay, in ticks.
     */
    const val ROCKS_TICKS = 100

    val golem: Int by lazy { ImportedNpcs.npc(GOLEM) }
    val rocks: Int by lazy { ImportedNpcs.npc(ROCKS) }

    /**
     * Puts the rocks of a killed golem on [position].
     */
    fun leaveRocks(golem: Npc, position: Position) {
        val head = Npc(golem.context, rocks, position)
        head.respawnTicks = -1
        if (world.npcs.add(head)) {
            world.scheduleOnce(ROCKS_TICKS) { remove(head) }
        }
    }

    private fun remove(head: Npc) {
        if (head.state == EntityState.ACTIVE) {
            world.npcs.remove(head)
        }
    }

    /**
     * Starts mining [head].
     */
    fun mine(plr: Player, head: Npc) {
        if (plr.mining.level < Ore.RUNE.level) {
            plr.sendMessage("You need a Mining level of ${Ore.RUNE.level} to mine this rock.")
            return
        }
        val pick = Pickaxe.computePickType(plr)
        if (pick == null) {
            Pickaxe.sendNoPickaxeMessage(plr)
            return
        }
        if (plr.inventory.isFull) {
            plr.sendMessage("Your inventory is too full to hold any more ore.")
            return
        }
        plr.sendMessage("You swing your pick at the rock.")
        plr.animation(pick.animation)
        plr.submitAction(MineHead(plr, head, pick))
    }

    /**
     * One roll of the runite rocks every swing, until it gives the ore or the rocks are gone.
     */
    private class MineHead(plr: Player, private val head: Npc, private val pick: Pickaxe) :
        Action<Player>(plr, ActionType.WEAK, false, pick.speed) {

        override fun run(): Boolean {
            if (head.state != EntityState.ACTIVE || !Pickaxe.hasPick(mob, pick) || mob.inventory.isFull) {
                return true
            }
            val (low, high) = Ore.RUNE.chance
            if (!Skills.success(low, high, mob.mining.level)) {
                delay = pick.rollDelay()
                mob.animation(pick.animation)
                return false
            }
            remove(head)
            mob.inventory.add(Item(Ore.RUNE.item))
            mob.skill(Skill.MINING).addExperience(Ore.RUNE.exp)
            mob.sendMessage("You manage to mine some runite ore.")
            return true
        }

        override fun onFinished() {
            mob.animation(Animation(-1))
        }
    }
}

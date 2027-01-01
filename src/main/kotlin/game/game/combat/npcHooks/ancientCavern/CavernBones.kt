package game.combat.npcHooks.ancientCavern

import api.predef.*
import api.predef.ext.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.`object`.GameObject
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The piles of barbarian bones in the Ancient Cavern. Who rummages in one often gets hurt, sometimes finds something,
 * and half of the time raises a skeleton. The shares are those of the Old School RuneScape wiki, where the ancient pages
 * that Luna lacks count as nothing.
 *
 * @author cbartram
 */
object CavernBones {

    val PILE = ImportedObjects.number(25362)
    val SKELETON_HEAVY = ImportedNpcs.npc(1540)
    val SKELETON_HERO = ImportedNpcs.npc(1537)

    const val BONES = 526
    const val MANGLED_BONES = 8134

    /**
     * How long a pile is gone, and a skeleton that nobody kills stays, in ticks.
     */
    const val RETURN_TICKS = 200

    /**
     * How long somebody searches, in ticks.
     */
    private const val SEARCH_TICKS = 2

    private val SEARCH = Animation(827)

    /**
     * What a rummage leads to, with its share of [SHARES].
     */
    enum class Outcome(val share: Int) {
        SKELETON(101), BONES(24), MANGLED_BONES(11), NOTHING(66)
    }

    /**
     * The sum of the shares.
     */
    val SHARES = Outcome.entries.sumOf { it.share }

    /**
     * The outcome at [roll], from 0 to one below [SHARES].
     */
    fun outcome(roll: Int): Outcome {
        var left = roll
        return Outcome.entries.first { left -= it.share; left < 0 }
    }

    /**
     * How much the bones hurt somebody with [hitpoints] left, who loses 4 and [percent] of the rest, and never dies.
     */
    fun damage(hitpoints: Int, percent: Int): Int = (4 + hitpoints * percent / 100).coerceAtMost(hitpoints - 1).coerceAtLeast(0)

    /**
     * Lets [plr] search [pile], which is gone for a while then.
     */
    fun rummage(plr: Player, pile: GameObject) {
        if (!world.removeObject(pile)) return
        world.scheduleOnce(RETURN_TICKS) { world.addObject(pile.id, pile.position, pile.objectType, pile.direction) }
        plr.animation(SEARCH)
        plr.sendMessage("You rummage in the sharp, slimy pile of bones in search of something useful...")
        world.scheduleOnce(SEARCH_TICKS) { find(plr, pile) }
    }

    /**
     * Gives [plr] what the search in [pile] leads to, if they are still there.
     */
    private fun find(plr: Player, pile: GameObject) {
        if (!plr.isAlive || !plr.position.isWithinDistance(pile.position, 3)) return
        if (rand(1, 11) <= 8) {
            plr.damage(damage(plr.hitpoints.level, rand(0, 19)))
        }
        when (outcome(rand(0, SHARES - 1))) {
            Outcome.SKELETON -> raise(plr, pile)
            Outcome.BONES -> give(plr, BONES)
            Outcome.MANGLED_BONES -> give(plr, MANGLED_BONES)
            Outcome.NOTHING -> plr.sendMessage("...but there's nothing remotely valuable.")
        }
    }

    private fun give(plr: Player, id: Int) {
        if (plr.inventory.hasSpaceFor(Item(id))) {
            plr.inventory.add(Item(id))
            plr.sendMessage("...you find something and stow it in your pack.")
        } else {
            world.addItem(id, 1, plr.position, plr)
            plr.sendMessage("...you find something, but it drops to the floor.")
        }
    }

    /**
     * Raises a skeleton from [pile] against [plr], which is gone again when the bones return.
     */
    private fun raise(plr: Player, pile: GameObject) {
        plr.sendMessage("...the bones object.")
        val skeleton = Npc(ctx, if (rand(1, 11) <= 8) SKELETON_HEAVY else SKELETON_HERO, pile.position)
        skeleton.respawnTicks = -1
        world.addNpc(skeleton)
        skeleton.combat.attack(plr)
        world.scheduleOnce(RETURN_TICKS - SEARCH_TICKS) { world.removeNpc(skeleton) }
    }
}

package game.combat.npcHooks.bryophyta

import game.skill.woodcutting.cutTree.Axe
import io.luna.game.action.impl.LockedAction
import io.luna.game.model.EntityState
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy

/**
 * How growthlings die. Weapons hurt them, but only an axe for trees or secateurs can finish them. Whoever wields such a
 * tool cuts one down with a single hit, and a tool out of the inventory does the same when it is used on one.
 *
 * @author cbartram
 */
object GrowthlingCut {

    private const val SECATEURS = 5329
    private const val MAGIC_SECATEURS = 7409

    /**
     * How long a player is busy with a tool out of the inventory, in ticks.
     */
    private const val CUT_TICKS = 1

    /**
     * Everything that finishes a growthling.
     */
    val TOOLS: Set<Int> = Axe.VALUES.keys + setOf(SECATEURS, MAGIC_SECATEURS)

    /**
     * Whether [player] wields a tool that finishes growthlings.
     */
    fun wieldsTool(player: Player): Boolean = player.equipment.computeIdForIndex(Equipment.WEAPON) in TOOLS

    /**
     * Whether [player] has such a tool in the hand or in the inventory.
     */
    fun hasTool(player: Player): Boolean = wieldsTool(player) || TOOLS.any { player.inventory.contains(it) }

    /**
     * Returns what is left of the hit [damage] of [attacker] on [growthling]: all of its health for somebody with a tool in
     * the hand, and never the last hitpoint for anybody else.
     */
    fun hit(attacker: Mob, growthling: Npc, damage: CombatDamage?): CombatDamage? {
        if (damage == null) return null
        if (attacker is Player && wieldsTool(attacker)) return lethal(attacker, growthling, damage.type)
        return damage.cappedAt((growthling.health - 1).coerceAtLeast(0))
    }

    private fun lethal(attacker: Mob, growthling: Npc, type: CombatDamageType): CombatDamage =
        CombatDamageRequest.builder(attacker, growthling, type)
            .setBaseAccuracy(1.0).setBaseMaxHit(0).setFlatBonusDamage(growthling.health).build().resolve()

    /**
     * Lets [player] cut [growthling] down with the item [tool] in the inventory.
     */
    fun cut(player: Player, growthling: Npc, tool: Int) {
        if (growthling.combat.isExecutionPending || !canCut(player, growthling, tool)) return
        val action = object : LockedAction(player, false, CUT_TICKS) {
            override fun beforeLock(): Boolean = canCut(player, growthling, tool)

            override fun onLock() {
                growthling.combat.prepareForExecution()
                player.animation(Animation(Axe.VALUES[tool]?.animation?.id ?: PRUNE, AnimationPriority.HIGH))
            }

            override fun onUnlock() {
                growthling.combat.clearExecution(this)
            }

            override fun run(): Boolean {
                if (isThere(growthling)) growthling.combat.finishExecution(Cut(player, growthling))
                return true
            }
        }
        growthling.combat.trackExecution(action)
        player.submitAction(action)
    }

    private fun canCut(player: Player, growthling: Npc, tool: Int): Boolean =
        tool in TOOLS && player.inventory.contains(tool) && player.isAlive && isThere(growthling)

    private fun isThere(growthling: Npc) = growthling.isAlive && growthling.state == EntityState.ACTIVE

    /**
     * The movement of secateurs.
     */
    private const val PRUNE = 2273

    /**
     * The blow that gets the credit for a growthling that was cut down.
     */
    private class Cut(player: Player, growthling: Npc) :
        CombatAttack<Player>(player, growthling, InteractionPolicy.STANDARD_SIZE, 1) {
        override fun attack() = Unit
        override fun calculateDamage(other: Mob): CombatDamage =
            CombatDamageRequest.effect(attacker, other).resolve()
    }
}

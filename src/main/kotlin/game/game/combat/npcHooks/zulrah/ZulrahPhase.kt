package game.combat.npcHooks.zulrah

import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * One thing that Zulrah does in a phase.
 */
enum class ZulrahAct {

    /**
     * A ranged or magic attack on the player.
     */
    SHOOT,

    /**
     * The tail comes down where the player stood.
     */
    TAIL,

    /**
     * Two orbs that leave a venom cloud each.
     */
    CLOUDS,

    /**
     * One orb that a snakeling hatches from.
     */
    SNAKELING
}

/**
 * What Zulrah does between coming up and diving.
 *
 * @property place Where she comes up.
 * @property form Which form she has there.
 * @property acts What she does, in order.
 * @property alternatesFrom The style of the first attack of the phase that changes between Ranged and Magic with every
 *                          attack, or null for all others.
 * @author cbartram
 */
data class ZulrahPhase(val place: ZulrahPlace,
                       val form: ZulrahForm,
                       val acts: List<ZulrahAct>,
                       val alternatesFrom: CombatDamageType? = null) {

    /**
     * How many times she attacks the player.
     */
    val shots: Int
        get() = acts.count { it == ZulrahAct.SHOOT }
}

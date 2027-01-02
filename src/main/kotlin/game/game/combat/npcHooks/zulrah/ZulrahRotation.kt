package game.combat.npcHooks.zulrah

import game.combat.npcHooks.zulrah.ZulrahAct.CLOUDS
import game.combat.npcHooks.zulrah.ZulrahAct.SHOOT
import game.combat.npcHooks.zulrah.ZulrahAct.SNAKELING
import game.combat.npcHooks.zulrah.ZulrahAct.TAIL
import game.combat.npcHooks.zulrah.ZulrahForm.MAGMA
import game.combat.npcHooks.zulrah.ZulrahForm.SERPENTINE
import game.combat.npcHooks.zulrah.ZulrahForm.TANZANITE
import game.combat.npcHooks.zulrah.ZulrahPlace.EAST
import game.combat.npcHooks.zulrah.ZulrahPlace.MIDDLE
import game.combat.npcHooks.zulrah.ZulrahPlace.SOUTH
import game.combat.npcHooks.zulrah.ZulrahPlace.WEST
import io.luna.game.model.mob.combat.damage.CombatDamageType.MAGIC
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED

/**
 * The four orders of phases, of which Zulrah follows one from start to end. They are those of
 * https://oldschool.runescape.wiki/w/Zulrah/Strategies.
 *
 * The last phase of each is the first one of the next rotation, which therefore goes on with its second phase.
 *
 * @property phases The phases in order.
 * @author cbartram
 */
enum class ZulrahRotation(vararg phases: ZulrahPhase) {
    CRIMSON_A(
        OPENING,
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        ZulrahPhase(MIDDLE, TANZANITE, SHOOT * 4),
        ZulrahPhase(SOUTH, SERPENTINE, SHOOT * 5 + SNAKELING * 2 + CLOUDS * 2 + SNAKELING * 2),
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        ZulrahPhase(WEST, TANZANITE, SHOOT * 5),
        ZulrahPhase(SOUTH, SERPENTINE, CLOUDS * 3 + SNAKELING * 4),
        ZulrahPhase(SOUTH, TANZANITE, SHOOT * 5 + listOf(SNAKELING, CLOUDS, SNAKELING, CLOUDS, SNAKELING)),
        ZulrahPhase(WEST, SERPENTINE, SHOOT * 10 + CLOUDS * 4, alternatesFrom = RANGED),
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        CLOSING),

    CRIMSON_B(
        OPENING,
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        ZulrahPhase(MIDDLE, TANZANITE, SHOOT * 4),
        ZulrahPhase(WEST, SERPENTINE, CLOUDS * 3 + SNAKELING * 4),
        ZulrahPhase(SOUTH, TANZANITE, SHOOT * 5 + SNAKELING * 2 + CLOUDS * 2 + SNAKELING * 2),
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        ZulrahPhase(EAST, SERPENTINE, SHOOT * 5),
        ZulrahPhase(SOUTH, TANZANITE, SHOOT * 5 + listOf(SNAKELING, CLOUDS, SNAKELING, CLOUDS, SNAKELING)),
        ZulrahPhase(WEST, SERPENTINE, SHOOT * 10 + CLOUDS * 4, alternatesFrom = RANGED),
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2),
        CLOSING),

    SERPENTINE_FIRST(
        OPENING,
        ZulrahPhase(EAST, SERPENTINE, SHOOT * 5 + SNAKELING * 3),
        ZulrahPhase(MIDDLE, MAGMA,
                    listOf(CLOUDS, SNAKELING, CLOUDS, SNAKELING, CLOUDS, SNAKELING) + TAIL * 2),
        ZulrahPhase(WEST, TANZANITE, SHOOT * 5),
        ZulrahPhase(SOUTH, SERPENTINE, SHOOT * 5),
        ZulrahPhase(EAST, TANZANITE, SHOOT * 5),
        ZulrahPhase(MIDDLE, SERPENTINE, CLOUDS * 3 + SNAKELING * 3),
        ZulrahPhase(WEST, SERPENTINE, SHOOT * 5),
        ZulrahPhase(MIDDLE, TANZANITE, SHOOT * 5 + CLOUDS * 2 + SNAKELING * 3),
        ZulrahPhase(EAST, SERPENTINE, SHOOT * 10, alternatesFrom = MAGIC),
        ZulrahPhase(MIDDLE, TANZANITE, SNAKELING * 4),
        CLOSING),

    TANZANITE_FIRST(
        OPENING,
        ZulrahPhase(EAST, TANZANITE, SNAKELING * 4 + SHOOT * 6),
        ZulrahPhase(SOUTH, SERPENTINE, SHOOT * 4 + CLOUDS * 2),
        ZulrahPhase(WEST, TANZANITE, SNAKELING * 4 + SHOOT * 4),
        ZulrahPhase(MIDDLE, MAGMA, TAIL * 2 + CLOUDS * 2),
        ZulrahPhase(EAST, SERPENTINE, SHOOT * 4),
        ZulrahPhase(SOUTH, SERPENTINE, SNAKELING * 6 + CLOUDS * 3),
        ZulrahPhase(WEST, TANZANITE, SHOOT * 5 + SNAKELING * 4),
        ZulrahPhase(MIDDLE, SERPENTINE, SHOOT * 4),
        ZulrahPhase(MIDDLE, TANZANITE, SHOOT * 4 + CLOUDS * 3),
        ZulrahPhase(EAST, SERPENTINE, SHOOT * 8, alternatesFrom = MAGIC),
        ZulrahPhase(MIDDLE, TANZANITE, SNAKELING * 4),
        CLOSING);

    val phases: List<ZulrahPhase> = phases.toList()
}

/**
 * How every fight starts.
 */
private val OPENING = ZulrahPhase(MIDDLE, SERPENTINE, CLOUDS * 4)

/**
 * How every rotation ends.
 */
private val CLOSING = ZulrahPhase(MIDDLE, SERPENTINE, SHOOT * 5 + CLOUDS * 4)

private operator fun ZulrahAct.times(amount: Int): List<ZulrahAct> = List(amount) { this }

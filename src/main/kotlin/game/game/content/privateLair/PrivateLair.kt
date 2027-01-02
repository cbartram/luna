package game.content.privateLair

import io.luna.game.model.Position
import io.luna.game.model.mob.Player

/**
 * A lair of which everybody who enters gets a private copy, alone or with a group.
 *
 * An object of this class describes the lair in tiles of the real map, and [open] builds a copy of it. The copy stays
 * until the last player is out, however they leave: by the door, a teleport, death, a logout, a lost connection or a
 * restart of the server. What only one lair does goes into the functions [opened], [entered], [left] and [closed].
 *
 * A player who dies in a copy gets the same grave as everywhere else. It stands at [outside], because the copy is gone
 * by then. A lair with other rules for a death returns its own [controller] and adds a hook for that class to
 * [api.combat.death.DeathHookHandler].
 *
 * ```
 * object Cave : PrivateLair() {
 *     override val southWest = Position(3080, 9792)
 *     override val northEast = Position(3103, 9823)
 *     override val arrival = Position(3091, 9815)
 *     override val outside = Position(3095, 9832)
 *     override fun opened(copy: LairCopy) { copy.spawn(BOSS, Position(3091, 9800)) }
 * }
 *
 * object1(ENTRANCE) { Cave.open(plr) }
 * object1(EXIT) { LairCopy.of(plr)?.leave(plr) }
 * ```
 *
 * @author cbartram
 */
abstract class PrivateLair {

    /**
     * The south western corner of what is copied. A copy is made of whole chunks of 8 by 8 tiles.
     */
    abstract val southWest: Position

    /**
     * The north eastern corner of what is copied, at most 13 chunks away from [southWest].
     */
    abstract val northEast: Position

    /**
     * The planes that are copied. Most caves have rock on the planes above the floor.
     */
    open val planes: IntRange get() = 0..0

    /**
     * Where players stand when they come in.
     */
    abstract val arrival: Position

    /**
     * Where players stand who leave by the door, and where those log in again who left the game inside of a copy.
     */
    abstract val outside: Position

    /**
     * How many players fit in one copy.
     */
    open val capacity: Int get() = 1

    /**
     * Called for a new [copy] before the first player enters.
     */
    open fun opened(copy: LairCopy) {}

    /**
     * Called once [player] stands in [copy].
     */
    open fun entered(copy: LairCopy, player: Player) {}

    /**
     * Called when [player] has left [copy] in any way.
     */
    open fun left(copy: LairCopy, player: Player) {}

    /**
     * Called after the last player has left [copy]. Everything that stands or lies in the copy vanishes by itself, so
     * only what runs beside it has to end here, such as tasks.
     */
    open fun closed(copy: LairCopy) {}

    /**
     * Returns what controls [player] inside of [copy].
     */
    open fun controller(player: Player, copy: LairCopy): LairController = LairController(player, copy)

    /**
     * Builds a copy of this lair and takes [player] in. Others can come in with [LairCopy.join].
     */
    fun open(player: Player): LairCopy {
        val copy = LairCopy(player.context, this)
        try {
            opened(copy)
            copy.join(player)
        } finally {
            // A copy that nobody got into would never close.
            if (copy.players.isEmpty()) copy.map.delete()
        }
        return copy
    }
}

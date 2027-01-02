package game.content.privateLair

import api.predef.ext.scheduleOnce
import io.luna.LunaContext
import io.luna.game.model.Position
import io.luna.game.model.map.DynamicMap
import io.luna.game.model.map.DynamicMapController
import io.luna.game.model.map.builder.DynamicMapChunk
import io.luna.game.model.map.builder.DynamicMapPalette
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import java.util.function.Function

/**
 * One private copy of a [lair], from [PrivateLair.open] until its last player has left.
 *
 * @author cbartram
 */
class LairCopy internal constructor(private val context: LunaContext, val lair: PrivateLair) {

    companion object {

        /**
         * How many chunks a copy can be wide and long, which is what the client shows at once.
         */
        private const val MOST_CHUNKS = 13

        /**
         * Returns the copy in which [player] is, or `null` if they are not in one.
         */
        fun of(player: Player): LairCopy? = (player.controllers.primary as? LairController)?.copy

        /**
         * Lays out the chunks of [lair], with its middle in the middle of the copy.
         */
        fun palette(lair: PrivateLair): DynamicMapPalette {
            val fromX = lair.southWest.x / 8
            val fromY = lair.southWest.y / 8
            val width = lair.northEast.x / 8 - fromX + 1
            val length = lair.northEast.y / 8 - fromY + 1
            require(width in 1..MOST_CHUNKS && length in 1..MOST_CHUNKS) { "A copy cannot have $width by $length chunks." }
            val palette = DynamicMapPalette()
            for (plane in lair.planes) {
                for (x in 0 until width) {
                    for (y in 0 until length) {
                        val source = Position((fromX + x) * 8, (fromY + y) * 8).chunk
                        palette.setChunk((MOST_CHUNKS - width) / 2 + x, (MOST_CHUNKS - length) / 2 + y, plane,
                                         DynamicMapChunk(source, plane))
                    }
                }
            }
            return palette
        }
    }

    private val inside = LinkedHashSet<Player>()

    /**
     * Everybody who is in this copy, in the order in which they came.
     */
    val players: Set<Player> get() = inside

    /**
     * Whether the last player has left. Nobody can enter any more.
     */
    var isClosed = false
        private set

    val map = DynamicMap(context, lair.southWest.chunk, palette(lair),
                         Function<Player, DynamicMapController> { lair.controller(it, this) })

    init {
        map.create()
    }

    /**
     * Returns the tile of this copy that stands for the tile [real] of the lair.
     */
    fun inside(real: Position): Position = map.getInstancePosition(real)

    /**
     * Returns the tile of the lair that [position] is a copy of, or `null` if it is not in this copy.
     */
    fun real(position: Position): Position? = map.getRealPosition(position)

    fun contains(position: Position): Boolean = map.contains(position)

    /**
     * Takes [player] in, unless this copy is full or closed.
     */
    fun join(player: Player): Boolean =
        !isClosed && inside.size < lair.capacity && map.add(player, inside(lair.arrival))

    /**
     * Takes [player] out by the door.
     */
    fun leave(player: Player) {
        map.remove(player)
    }

    /**
     * Puts an NPC of the number [id] on the copy of the tile [real]. It does not come back after its death.
     */
    fun spawn(id: Int, real: Position): Npc {
        val npc = Npc(context, id, inside(real))
        npc.respawnTicks = -1
        context.world.npcs.add(npc)
        return npc
    }

    internal fun entered(player: Player) {
        inside += player
        lair.entered(this, player)
    }

    internal fun left(player: Player) {
        if (!inside.remove(player)) return
        lair.left(this, player)
        if (inside.isNotEmpty() || isClosed) return
        isClosed = true
        lair.closed(this)
        // The map counts the player until this returns, and the NPCs of this tick may still have their turn.
        context.world.scheduleOnce(1) { map.delete() }
    }
}

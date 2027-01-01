package game.content.warriorsGuild

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import io.luna.game.model.mob.Player

/**
 * The defenders that the cyclopes of the Warriors' Guild drop, from the lowest to the highest. A player gets them one
 * after another: the next one only drops after they showed the one before it to somebody outside the cyclops rooms.
 *
 * @property id The id of the item.
 * @author cbartram
 */
enum class Defender(val id: Int) {
    BRONZE(8139),
    IRON(8140),
    STEEL(8141),
    BLACK(8142),
    MITHRIL(8143),
    ADAMANT(8144),
    RUNE(8145),
    DRAGON(8146);

    /**
     * The name of the item in a sentence, without an article.
     */
    val label = "${name.lowercase()} defender"

    /**
     * The defender that drops once this one was shown, or `null` if this is the last one.
     */
    val next: Defender? get() = entries.getOrNull(ordinal + 1)

    companion object {

        /**
         * How many defenders a player has shown, which is the place of the highest one plus one.
         */
        private var Player.defendersShown by Attr.int().persist("warriors_guild_defenders_shown")

        private val BY_ID = entries.associateBy { it.id }

        /**
         * The items of all defenders.
         */
        val IDS: Set<Int> get() = BY_ID.keys

        fun of(id: Int): Defender? = BY_ID[id]

        /**
         * The highest defender that [plr] has shown, or `null` if they never showed one.
         */
        fun shown(plr: Player): Defender? = entries.getOrNull(plr.defendersShown - 1)

        /**
         * The defender that the cyclopes of [room] drop for [plr], or `null` if they have none for them yet. A room goes
         * on dropping its last defender, so that a lost one can be replaced.
         */
        fun droppedFor(plr: Player, room: CyclopsRoom): Defender? {
            val next = entries[minOf(plr.defendersShown, entries.size - 1)]
            return if (next < room.defenders.first()) null else minOf(next, room.defenders.last())
        }

        /**
         * The highest defender that [plr] wears or has in the inventory.
         */
        fun carried(plr: Player): Defender? =
            (plr.inventory + plr.equipment).filterNotNull().mapNotNull { of(it.id) }.maxOrNull()

        /**
         * The highest defender that [plr] carries, if they have not shown it or a higher one yet.
         */
        fun toShow(plr: Player): Defender? = carried(plr)?.takeIf { it.ordinal >= plr.defendersShown }

        /**
         * Shows [defender] for [plr], so that the next one can drop. They keep the item.
         *
         * @return Whether it is higher than everything they showed before.
         */
        fun show(plr: Player, defender: Defender): Boolean {
            if (defender.ordinal < plr.defendersShown) return false
            plr.defendersShown = defender.ordinal + 1
            return true
        }
    }
}

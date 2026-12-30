package game.skill.slayer

import api.predef.*
import io.luna.game.model.mob.Npc
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.game.model.mob.Player

/**
 * The Slayer level a player needs to damage each Slayer monster, taken from [SlayerTaskType].
 *
 * @author TheLining
 */
object SlayerLevels {

    /**
     * The assignment with the highest Slayer level for each NPC id that needs one.
     */
    private val types: Map<Int, SlayerTaskType> = SlayerTaskType.VALUES
        .filter { it.level > 1 }
        .flatMap { type -> type.npcs.map { it to type } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, types) -> types.maxBy { it.level } }

    /**
     * The NPC ids of monsters that need a Slayer level although no master assigns them.
     */
    private val unassigned: Map<Int, Pair<Int, String>> =
        mapOf(ImportedNpcs.npc(4501) to (47 to "brine rats")) +
            setOf(ImportedNpcs.npc(11175), ImportedNpcs.npc(11176)).associateWith { 92 to "araxytes" }

    /**
     * Returns the message for [player] if their Slayer level is too low to damage [npc], otherwise `null`.
     */
    fun failureMessage(player: Player, npc: Npc): String? {
        val (level, plural) = types[npc.id]?.let { it.level to it.plural } ?: unassigned[npc.id] ?: return null
        if (player.slayer.level >= level) return null
        return "You need a Slayer level of $level to fight $plural."
    }
}

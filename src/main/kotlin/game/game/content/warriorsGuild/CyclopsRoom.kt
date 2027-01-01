package game.content.warriorsGuild

import io.luna.util.parser.impl.ImportedNpcs

/**
 * The two rooms with cyclopes in the Warriors' Guild. Both are open to everybody who is in the guild, without tokens.
 *
 * @property keeper The Old School number of who stands outside and wants to see the defenders.
 * @property oldSchoolIds The Old School numbers of the cyclopes.
 * @property defenders The defenders that drop in the room, in their order.
 * @property chance The chance of a defender for each kill.
 * @author cbartram
 */
enum class CyclopsRoom(val keeper: Int, private val oldSchoolIds: IntRange, val defenders: List<Defender>,
                       val chance: Double) {

    TOP_FLOOR(2461, 2463..2468, Defender.entries - Defender.DRAGON, 1.0 / 20),
    BASEMENT(2135, 2137..2142, listOf(Defender.DRAGON), 1.0 / 40);

    /**
     * The numbers of the cyclopes in the cache.
     */
    val cyclopes: Set<Int> by lazy { oldSchoolIds.map(ImportedNpcs::npc).toSet() }

    /**
     * The number of the [keeper] in the cache.
     */
    val keeperId: Int by lazy { ImportedNpcs.npc(keeper) }

    companion object {

        /**
         * The room where the cyclopes drop [defender].
         */
        fun of(defender: Defender): CyclopsRoom = entries.first { defender in it.defenders }
    }
}

package game.combat.npcHooks.zulrah

import io.luna.util.parser.impl.ImportedNpcs

/**
 * The forms of Zulrah, each of them an NPC of its own.
 *
 * @property oldSchoolId The number of the NPC in Old School RuneScape.
 * @author cbartram
 */
enum class ZulrahForm(val oldSchoolId: Int) {

    /**
     * Green. Shoots with Ranged and is weak to Magic.
     */
    SERPENTINE(2042),

    /**
     * Crimson. Whips its tail at the tile where the player stands.
     */
    MAGMA(2043),

    /**
     * Turquoise. Casts more often than it shoots, and is weak to Ranged.
     */
    TANZANITE(2044);

    /**
     * The number of the NPC in Luna's cache.
     */
    val id: Int by lazy { ImportedNpcs.npc(oldSchoolId) }

    companion object {

        /**
         * The numbers of all three, for what has to know Zulrah in any form.
         */
        val IDS: Set<Int> by lazy { values().map { it.id }.toSet() }
    }
}

package game.skill.slayer

import io.luna.util.parser.impl.ImportedNpcs

/**
 * The vampyres of a Slayer task that [game.content.templeTrekking.Juvinates.SILVER_ONLY] does not list.
 *
 * @author cbartram
 */
object Vampyres {

    /**
     * The feral vampires of the Haunted Woods and the southern swamp.
     */
    val FERAL = setOf(1220, 1223, 1225)

    /**
     * The vampyres that any weapon hurts in Old School too: the feral ones, also in the God Wars
     * Dungeon, and the juveniles.
     */
    val ANY_WEAPON = FERAL + (3531..3534) + listOf(3137, 3692, 3693, 9731, 9732).map { ImportedNpcs.npc(it) }

    /**
     * The juvinates of the 377 cache outside of Temple Trekking. Any weapon hurts them here, while Old School asks for
     * silver.
     */
    val OTHER_JUVINATES = (3520..3527) + listOf(3537, 3538)
}

package game.skill.slayer

import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * What the guardians of the task only places say themselves when they refuse an attack.
 *
 * @author cbartram
 */
object GuardianWords {

    /**
     * Raulyn, the ghost in the basement of the Slayer Tower.
     */
    val RAULYN = ImportedNpcs.npc(5790)

    /**
     * Lieve McCracken, by the entrance of the Kraken Cove.
     */
    val LIEVE_MCCRACKEN = ImportedNpcs.npc(7412)

    /**
     * The ghostspeak amulets, plain and charged.
     */
    private val GHOSTSPEAK_AMULETS = setOf(552, 4250)

    /**
     * The words of a refusal, said by the NPC with id [speaker].
     */
    class Refusal(val speaker: Int, vararg val lines: String)

    /**
     * Whether [player] wears an amulet that makes ghosts understood.
     */
    fun understandsGhosts(player: Player): Boolean = player.equipment[Equipment.AMULET]?.id in GHOSTSPEAK_AMULETS

    /**
     * What the guardian of [place] says to [player] who may not attack the NPC with id [npc], or `null` for a guardian
     * without words of their own.
     */
    fun refusal(place: TaskOnlyAreas.Place, player: Player, npc: Int): Refusal? = when (place.guardian) {
        "Raulyn" ->
            if (understandsGhosts(player)) Refusal(RAULYN, "I don't think that's what you're meant to be slaying.")
            else Refusal(RAULYN, "wooooo ooo woo-woo")
        "Lieve McCracken" ->
            if (npc in SlayerTaskType.CAVE_KRAKEN.npcs) {
                Refusal(LIEVE_MCCRACKEN, "Oi, I'm Lieve McCracken and I say leave m' Kraken", "alone!")
            } else {
                Refusal(LIEVE_MCCRACKEN, "Oi, I'm Lieve, and I say leave it!")
            }
        else -> null
    }
}

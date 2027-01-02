package game.combat.npcHooks.abyssalDemon

import api.combat.npc.NpcCombatHandler.combat
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Registers native Abyssal demon hit reactions. Their ordinary melee attack remains profile-driven, while teleport
 * reactions exclude them from terrain-only safespot proofs.
 *
 * @author lare96
 */
combat(1615, ImportedNpcs.npc(11239)) {
    disruptsPursuit = true
    afterDamage { damage -> AbyssalDemons.afterHit(this, damage) }
}

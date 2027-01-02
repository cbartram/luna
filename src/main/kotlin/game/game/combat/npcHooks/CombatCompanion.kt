package game.combat.npcHooks

import io.luna.game.model.mob.Mob

/**
 * A monster that fights on the side of [leader]. Single combat counts it and its leader as one opponent, so a player
 * who fights one of them can be attacked by the other and can attack either.
 *
 * @author cbartram
 */
interface CombatCompanion {

    val leader: Mob
}

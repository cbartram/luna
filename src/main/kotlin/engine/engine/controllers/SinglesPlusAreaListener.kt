package engine.controllers

import com.google.common.collect.ImmutableSet
import io.luna.game.model.Locatable
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.controller.PlayerAreaListener

/**
 * A [PlayerAreaListener] for singles plus areas. They follow the rules of single combat, except that a player may
 * attack another player who is fighting a monster. The monster then has to let go of its opponent.
 *
 * Each area only counts on its specified plane.
 *
 * @author cbartram
 */
object SinglesPlusAreaListener : PlayerAreaListener() {

    override fun enter(plr: Player) {}

    override fun exit(plr: Player) {}

    override fun computeLocatables(): ImmutableSet<Locatable> = ImmutableSet.of(
        // Skeletal Tomb, the den of Calvar'ion
        Area.of(1856, 11520, 1919, 11583, 1),

        // Hunter's End, the den of Artio
        Area.of(1728, 11520, 1791, 11583, 0),

        // Web Chasm, the den of Spindel
        Area.of(1600, 11520, 1663, 11583, 2)
    )

    /**
     * Determines if [attacker] takes the place of [opponent], the mob that [victim] is fighting.
     */
    fun takesOver(attacker: Mob, victim: Mob, opponent: Mob?): Boolean =
        attacker is Player && victim is Player && opponent is Npc &&
                inside(attacker.position) && inside(victim.position)
}

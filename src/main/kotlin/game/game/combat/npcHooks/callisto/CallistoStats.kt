package game.combat.npcHooks.callisto

import io.luna.game.model.area.Area

/**
 * The numbers by which a bear of Callisto's kind fights. Damage is in hitpoints, and animations and graphics have their
 * Old School numbers.
 *
 * @property den Where the fight takes place. Nobody outside it is hurt.
 * @property leastMelee The least damage of a bite that lands.
 * @property mostMelee The most damage of a bite. Protect from Melee halves both.
 * @property mostRanged The most damage of the rocks that are thrown at a target out of reach.
 * @property roarGraphic What is shown on the bear when it roars.
 *
 * @author cbartram
 */
class CallistoStats(val den: Area, val leastMelee: Int, val mostMelee: Int, val mostRanged: Int, val roarGraphic: Int) {

    companion object {

        /**
         * Artio, in Hunter's End.
         */
        val ARTIO = CallistoStats(den = Area.of(1728, 11520, 1791, 11583, 0),
                                  leastMelee = 15, mostMelee = 35, mostRanged = 17, roarGraphic = 2353)
    }
}

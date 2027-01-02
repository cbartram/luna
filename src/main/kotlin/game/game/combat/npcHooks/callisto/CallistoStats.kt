package game.combat.npcHooks.callisto

import io.luna.game.model.area.Area

/**
 * The numbers by which a bear of Callisto's kind fights. Damage is in hitpoints, and animations and graphics have their
 * Old School numbers.
 *
 * @property den Where the fight takes place. Nobody outside it is hurt.
 * @property leastMelee The least damage of a bite that lands.
 * @property mostMelee The most damage of a bite. Protect from Melee halves both.
 * @property mostRanged The most damage of a rock. The bear throws them when its target is out of reach, see [throwsAtAll].
 * @property roarGraphic What is shown on the bear when it roars.
 * @property throwsAtAll Whether the rocks fly at everybody in the den, and not just at the target.
 * @property orbSplash How many tiles around its target the orb knocks others back too.
 * @property trapsBlock Whether a trap stops a knockback like a wall, in front of it and with the same damage for each tile
 * that is missing. Otherwise the fall ends on the trap, and the trap does the rest.
 *
 * @author cbartram
 */
class CallistoStats(val den: Area, val leastMelee: Int, val mostMelee: Int, val mostRanged: Int, val roarGraphic: Int,
                    val throwsAtAll: Boolean = false, val orbSplash: Int = 0, val trapsBlock: Boolean = false) {

    companion object {

        /**
         * Artio, in Hunter's End.
         */
        val ARTIO = CallistoStats(den = Area.of(1728, 11520, 1791, 11583, 0),
                                  leastMelee = 15, mostMelee = 35, mostRanged = 17, roarGraphic = 2353)

        /**
         * Callisto, in his den.
         */
        val CALLISTO = CallistoStats(den = Area.of(3328, 10304, 3391, 10367, 0),
                                     leastMelee = 35, mostMelee = 55, mostRanged = 31, roarGraphic = 2352,
                                     throwsAtAll = true, orbSplash = 1, trapsBlock = true)
    }
}

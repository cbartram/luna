package game.content.wildernessLairs

import api.killcount.CountedBoss
import engine.controllers.WildernessLocatableController
import io.luna.game.model.Position
import io.luna.game.model.area.SimpleBoxArea

/**
 * The lairs of the Wilderness bosses and the Escape Caves between the three large ones.
 *
 * A lair opens to everybody as soon as it has a [boss]. Until then only staff can go in.
 *
 * @property title What the door calls it.
 * @property area Its floor, on the plane that people walk on.
 * @property outside The tile in front of its door, where logging out inside puts a player.
 * @property charges Whether its door takes the fee that all of these lairs share, see [LairFee].
 * @property multi Whether several can attack the same target in it.
 * @property boss The boss that lives there, or `null` while the lair waits for it.
 * @author cbartram
 */
enum class WildernessLair(val title: String,
                          val area: SimpleBoxArea,
                          val outside: Position,
                          val charges: Boolean = true,
                          val multi: Boolean = true,
                          val boss: CountedBoss? = null) {
    SCORPIA("Scorpia's cave", SimpleBoxArea.of(3200, 10304, 3263, 10367, 0), Position(3232, 3938), charges = false),
    VETION("Vet'ion's Rest", SimpleBoxArea.of(3264, 10176, 3327, 10239, 1), Position(3220, 3789),
           boss = CountedBoss.VETION),
    CALLISTO("Callisto's Den", SimpleBoxArea.of(3328, 10304, 3391, 10367, 0), Position(3294, 3848),
             boss = CountedBoss.CALLISTO),
    VENENATIS("the Silk Chasm", SimpleBoxArea.of(3392, 10176, 3455, 10239, 2), Position(3320, 3796),
              boss = CountedBoss.VENENATIS),
    CALVARION("the Skeletal Tomb", SimpleBoxArea.of(1856, 11520, 1919, 11583, 1), Position(3180, 3682), multi = false,
              boss = CountedBoss.CALVARION),
    ARTIO("Hunter's End", SimpleBoxArea.of(1728, 11520, 1791, 11583, 0), Position(3116, 3675), multi = false,
          boss = CountedBoss.ARTIO),
    SPINDEL("the Web Chasm", SimpleBoxArea.of(1600, 11520, 1663, 11583, 2), Position(3182, 3745), multi = false,
            boss = CountedBoss.SPINDEL),
    ESCAPE_CAVES("the Escape Caves", SimpleBoxArea.of(3328, 10240, 3391, 10303, 0), Position(3283, 3773));

    /**
     * Whether everybody may go in. The Escape Caves open with the first lair that lets out into them.
     */
    val isOpen: Boolean
        get() = allOpen || if (this == ESCAPE_CAVES) LARGE.any { it.boss != null } else boss != null

    /**
     * The Wilderness level at the tile [inside] of this lair.
     */
    fun levelAt(inside: Position): Int = WildernessLocatableController.levelAt(inside)

    companion object {

        /** Opens every lair, for tests and test worlds without the bosses. */
        @Volatile
        internal var allOpen = false

        /** The lairs whose exits lead into the Escape Caves. */
        val LARGE = listOf(VETION, CALLISTO, VENENATIS)

        /** The lairs that have a boss of their own, or wait for one. */
        val BOSS_LAIRS = entries - ESCAPE_CAVES

        /**
         * The lair at [position], or `null` outside of them.
         */
        fun at(position: Position): WildernessLair? = entries.firstOrNull { position in it.area }
    }
}

package api.bot.zone

import io.luna.game.model.Position
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.mob.bot.Bot

/**
 * How strong a bot has to be to go to the imported areas on its own errands, such as skilling and shopping.
 *
 * The level counts for the way there as much as for the place itself. It is set by the monsters that attack on sight,
 * because the bots cannot be counted on to have learned about those before their first trip.
 *
 * @author cbartram
 */
internal enum class AreaStrength(private val combatLevel: Int, private vararg val areas: SimpleBoxArea) {

    /**
     * The gold rocks west of Gwenith, where two of the dire wolves around Prifddinas hunt. It comes before [PRIFDDINAS],
     * which it is a part of, because the first area counts.
     */
    GWENITH_GOLD_ROCKS(90, box(2150, 3400, 2175, 3430)),

    /**
     * Prifddinas and Gwenith. Dire wolves of level 88 hunt in the forest before the city.
     */
    PRIFDDINAS(60, box(2112, 3264, 2303, 3455)),

    /**
     * Corsair Cove and the Myths' Guild, behind the wolves and ogres of the Feldip Hills.
     */
    CORSAIR_COVE(50, box(2368, 2752, 2687, 2943)),

    /**
     * Menaphos, Unkah and the Necropolis, past the crocodiles of the River Elid.
     */
    SOUTHERN_DESERT(50, box(3072, 2740, 3255, 2879), box(3290, 2624, 3400, 2799), box(3430, 2780, 3448, 2796)),

    /**
     * The east coast of the desert, with lizards and jackals on the way.
     */
    DESERT_COAST(40, box(3488, 2880, 3583, 3135)),

    /**
     * The woods south of the Piscatoris Fishing Colony, which is a long way from any help.
     */
    PISCATORIS_WOODS(30, box(2304, 3520, 2431, 3632)),

    /**
     * The woods south of Port Phasmatys, with leeches and snails.
     */
    PHASMATYS_WOODS(45, box(3584, 3401, 3711, 3455)),

    /**
     * The land between those woods and Slepe.
     */
    SLEPE_ROAD(60, box(3671, 3328, 3711, 3400)),

    /**
     * Meiyerditch and Ver Sinhaza, where juvinates of level 54 roam the streets.
     */
    MEIYERDITCH(70, box(3584, 3136, 3711, 3327)),

    /**
     * Darkmeyer, which is only reached through Meiyerditch.
     */
    DARKMEYER(80, box(3584, 3328, 3670, 3400)),

    /**
     * Slepe, where Vyrewatch of level 105 attack nearly everybody.
     */
    SLEPE(100, box(3712, 3264, 3775, 3400)),

    /**
     * The islands between Neitiznot and Jatizso with the mine and the cave, where ice trolls of level 74 to 102 attack
     * everybody.
     */
    ICE_TROLL_ISLANDS(100, box(2304, 3824, 2431, 3903), box(2368, 10176, 2431, 10303));

    private operator fun contains(position: Position) = areas.any { it.contains(position) }

    companion object {

        /**
         * Finds what keeps [bot] from setting off for [destination]. A bot that is already in the area is not held back,
         * so that it can finish what it does there.
         *
         * @return Why the bot should not go, or `null` if nothing speaks against it.
         */
        fun blocker(bot: Bot, destination: Position): String? {
            val area = entries.firstOrNull { destination in it } ?: return null
            return if (bot.combatLevel >= area.combatLevel || bot.position in area) null
                else "$area needs combat level ${area.combatLevel}"
        }
    }
}

/**
 * A box on every plane.
 */
private fun box(west: Int, south: Int, east: Int, north: Int) = SimpleBoxArea.of(west, south, east, north, -1)

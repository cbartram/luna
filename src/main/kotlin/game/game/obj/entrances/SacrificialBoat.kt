package game.obj.entrances

import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import game.content.zulrah.ZulrahLair
import io.luna.game.action.impl.LockedAction
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.mob.Player

/**
 * The boat at the pier of Zul-Andra, which leads to Zulrah's shrine. Nothing leads back: players leave the shrine by
 * teleporting, as in Old School RuneScape.
 *
 * The map importer in `data/tools/maps` gives the boat a number that changes with its list of areas, so it is found by
 * name and option.
 *
 * Players get a shrine of their own with Zulrah in it, see [ZulrahLair]. Bots do not fight her yet, so they come to the
 * empty one of the map.
 *
 * @author cbartram
 */
object SacrificialBoat {

    /**
     * Where players stand on the pier to board.
     */
    val PIER = Position(2213, 3056)

    /**
     * Where players land on the shrine.
     */
    val SHRINE = Position(2268, 3069)

    /**
     * Returns the numbers of the boat, which a cache without Zul-Andra does not have.
     */
    fun ids(): List<Int> = GameObjectDefinition.ALL.filterNotNull()
        .filter { it.name == "Sacrificial boat" && it.hasAction(0, "Board") }.map { it.id() }

    /**
     * Takes [plr] to the shrine.
     */
    fun board(plr: Player) {
        if (plr.isRealBot()) {
            Entrances.travel(plr, SHRINE, delay = BOARDING_TICKS,
                             arrival = "The priestess rows you to Zulrah's shrine, then hurriedly paddles away.")
            return
        }
        plr.submitAction(object : LockedAction(plr) {
            override fun onLock() {
                mob.walking.clear()
            }

            override fun run(): Boolean {
                if (executions < BOARDING_TICKS) return false
                ZulrahLair.open(mob)
                return true
            }
        })
    }

    private const val BOARDING_TICKS = 3
}

package game.combat.npcHooks.venenatis

import io.luna.game.model.area.Area
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Venenatis, whom several players fight at once in the Silk Chasm.
 *
 * @author cbartram
 */
object Venenatis {

    val ID = ImportedNpcs.npc(6610)
    val SPIDERLING = ImportedNpcs.npc(12000)

    val STATS = VenenatisStats(bossId = ID, spiderlingId = SPIDERLING, meleeMax = 21, rangedMax = 35, magicMax = 30,
                               den = Area.of(3392, 10176, 3455, 10239, 2),
                               arena = Area.of(3415, 10195, 3431, 10213, 2), group = true)
}

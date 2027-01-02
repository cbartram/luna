package game.combat.npcHooks.venenatis

import io.luna.game.model.area.Area
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Spindel, the smaller Venenatis in the Web Chasm.
 *
 * @author cbartram
 */
object Spindel {

    val ID = ImportedNpcs.npc(11998)
    val SPIDERLING = ImportedNpcs.npc(12001)

    val STATS = VenenatisStats(bossId = ID, spiderlingId = SPIDERLING, meleeMax = 14, rangedMax = 31, magicMax = 24,
                               den = Area.of(1600, 11520, 1663, 11583, 2),
                               arena = Area.of(1624, 11539, 1640, 11557, 2))
}

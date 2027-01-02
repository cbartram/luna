package game.combat.npcHooks.vetion

import game.combat.npcHooks.vetion.VetionStats.Hits
import io.luna.game.model.area.SimpleBoxArea
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Calvar'ion, whom one player fights in the Skeletal Tomb. Neither of his forms hits harder than the maximum hit that the
 * Old School RuneScape wiki gives him, and the second one is only faster.
 *
 * @author cbartram
 */
object Calvarion {

    val STATS = VetionStats(
        first = ImportedNpcs.npc(11993),
        second = ImportedNpcs.npc(11994),
        hounds = ImportedNpcs.npc(12107),
        greaterHounds = ImportedNpcs.npc(12108),
        houndCount = 0..2,
        area = SimpleBoxArea.of(1856, 11520, 1919, 11583, 1),
        calm = Hits(bolt = 26, edge = 13, bash = 26),
        enraged = Hits(bolt = 26, edge = 13, bash = 26))
}

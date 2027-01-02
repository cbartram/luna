package game.combat.npcHooks.vetion

import game.combat.npcHooks.vetion.VetionStats.Hits
import game.content.wildernessLairs.WildernessLair
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Vet'ion, whom several players fight at once in his Rest.
 *
 * @author cbartram
 */
object Vetion {

    val STATS = VetionStats(
        first = ImportedNpcs.npc(6611),
        second = ImportedNpcs.npc(6612),
        hounds = ImportedNpcs.npc(6613),
        greaterHounds = ImportedNpcs.npc(6614),
        houndCount = 2..2,
        area = WildernessLair.VETION.area,
        calm = Hits(bolt = 30, edge = 15, bash = 35),
        enraged = Hits(bolt = 37, edge = 18, bash = 44))
}

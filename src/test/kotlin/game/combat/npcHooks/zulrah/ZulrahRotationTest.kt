package game.combat.npcHooks.zulrah

import game.combat.npcHooks.zulrah.ZulrahAct.CLOUDS
import game.combat.npcHooks.zulrah.ZulrahAct.SHOOT
import game.combat.npcHooks.zulrah.ZulrahAct.SNAKELING
import game.combat.npcHooks.zulrah.ZulrahAct.TAIL
import io.luna.game.model.Position
import io.luna.game.model.mob.combat.damage.CombatDamageType.MAGIC
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

/**
 * Compares the phases with the table of the Old School RuneScape wiki, written the way players write it down: the place, the
 * form, and then ranged or magic attacks (a), tails (t), barrages of clouds (c) and snakelings (s).
 *
 * @author cbartram
 */
class ZulrahRotationTest {

    private companion object {
        val WIKI = mapOf(
            ZulrahRotation.CRIMSON_A to listOf("M G 4c", "M R 2t", "M B 4a", "S G 5a 2s 2c 2s", "M R 2t", "W B 5a", "S G 3c 4s",
                                               "S B 5a 1s 1c 1s 1c 1s", "W G 10a 4c", "M R 2t", "M G 5a 4c"),
            ZulrahRotation.CRIMSON_B to listOf("M G 4c", "M R 2t", "M B 4a", "W G 3c 4s", "S B 5a 2s 2c 2s", "M R 2t", "E G 5a",
                                               "S B 5a 1s 1c 1s 1c 1s", "W G 10a 4c", "M R 2t", "M G 5a 4c"),
            ZulrahRotation.SERPENTINE_FIRST to listOf("M G 4c", "E G 5a 3s", "M R 1c 1s 1c 1s 1c 1s 2t", "W B 5a", "S G 5a",
                                                      "E B 5a", "M G 3c 3s", "W G 5a", "M B 5a 2c 3s", "E G 10a", "M B 4s",
                                                      "M G 5a 4c"),
            ZulrahRotation.TANZANITE_FIRST to listOf("M G 4c", "E B 4s 6a", "S G 4a 2c", "W B 4s 4a", "M R 2t 2c", "E G 4a",
                                                     "S G 6s 3c", "W B 5a 4s", "M G 4a", "M B 4a 3c", "E G 8a", "M B 4s",
                                                     "M G 5a 4c"))

        val FORMS = mapOf("G" to ZulrahForm.SERPENTINE, "R" to ZulrahForm.MAGMA, "B" to ZulrahForm.TANZANITE)
        val PLACES = mapOf("M" to ZulrahPlace.MIDDLE, "S" to ZulrahPlace.SOUTH, "E" to ZulrahPlace.EAST, "W" to ZulrahPlace.WEST)
        val ACTS = mapOf('a' to SHOOT, 't' to TAIL, 'c' to CLOUDS, 's' to SNAKELING)
    }

    @Test
    fun `all four rotations are those of the wiki`() {
        assertEquals(ZulrahRotation.values().toSet(), WIKI.keys)
        for ((rotation, lines) in WIKI) {
            val expected = lines.map { line ->
                val words = line.split(" ")
                Triple(PLACES[words[0]], FORMS[words[1]],
                       words.drop(2).flatMap { word -> List(word.dropLast(1).toInt()) { ACTS[word.last()]!! } })
            }
            assertEquals(expected, rotation.phases.map { Triple(it.place, it.form, it.acts) }, rotation.name)
        }
    }

    @Test
    fun `one phase of each rotation alternates, and starts with the right style`() {
        fun alternating(rotation: ZulrahRotation) = rotation.phases.withIndex().filter { it.value.alternatesFrom != null }
            .map { (index, phase) -> Triple(index + 1, phase.alternatesFrom, phase.shots) }
        assertEquals(listOf(Triple(9, RANGED, 10)), alternating(ZulrahRotation.CRIMSON_A))
        assertEquals(listOf(Triple(9, RANGED, 10)), alternating(ZulrahRotation.CRIMSON_B))
        assertEquals(listOf(Triple(10, MAGIC, 10)), alternating(ZulrahRotation.SERPENTINE_FIRST))
        assertEquals(listOf(Triple(11, MAGIC, 8)), alternating(ZulrahRotation.TANZANITE_FIRST))
    }

    @Test
    fun `every rotation starts and ends in the same way`() {
        assertEquals(1, ZulrahRotation.values().map { it.phases.first() }.toSet().size)
        assertEquals(1, ZulrahRotation.values().map { it.phases.last() }.toSet().size)
    }

    @Test
    fun `four barrages fill all but the tips of the shrine, and fewer leave an arm clear`() {
        fun covered(clouds: List<List<Position>>, tile: Position) = clouds.flatten().any { ZulrahShrine.isInCloud(it, tile) }
        // The ground of the shrine as it is on the map, from south to north.
        val ground = mapOf(3068 to (2266..2270).toList(), 3069 to (2264..2272).toList(), 3070 to (2262..2273).toList()) +
                (3071..3078).associateWith { (2262..2264) + (2272..2274) }
        val full = ZulrahShrine.clouds(4, eastClear = true)
        assertEquals(listOf(2, 2, 2, 2), full.map { it.size })
        for ((y, row) in ground) for (x in row) {
            assertEquals(y <= 3075, covered(full, Position(x, y)), "$x $y")
        }
        for (tip in ZulrahShrine.TIPS) assertFalse(covered(full, tip))

        for (barrages in 1..3) for (eastClear in listOf(true, false)) {
            val clouds = ZulrahShrine.clouds(barrages, eastClear)
            assertEquals(barrages, clouds.size)
            val clear = if (eastClear) 2272..2274 else 2262..2264
            for (y in 3072..3078) for (x in clear) assertFalse(covered(clouds, Position(x, y)), "$barrages $x $y")
        }
        assertEquals(emptyList<List<Position>>(), ZulrahShrine.clouds(0, eastClear = true))
    }

    @Test
    fun `a hit does fifty damage at most`() {
        val random = Random(1)
        for (amount in 0..50) assertEquals(amount, ZulrahFight.cap(amount, random))
        val capped = (1..1_000).map { ZulrahFight.cap(51 + it % 60, random) }.toSet()
        assertEquals((45..50).toSet(), capped)
    }

    @Test
    fun `the tail misses whoever moved two tiles away`() {
        val target = Position(2268, 3069)
        assertTrue(ZulrahFight.tailHits(target, target))
        assertTrue(ZulrahFight.tailHits(target, Position(2269, 3070)))
        assertFalse(ZulrahFight.tailHits(target, Position(2270, 3069)))
        assertFalse(ZulrahFight.tailHits(target, Position(2268, 3067)))
    }
}

package game.combat.npcHooks

import com.google.gson.JsonObject
import io.luna.util.parser.AreaFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Checks the artefacts, blighted supplies and bolt tips of the revenants against the Old School rates.
 *
 * @author cbartram
 */
class RevenantSupplyDropsTest {

    private val levels = mapOf(7881 to 7, 7931 to 15, 7932 to 52, 7933 to 60, 7934 to 82, 7935 to 90, 7936 to 98,
                               7937 to 105, 7938 to 120, 7939 to 126, 7940 to 135)

    private fun drops(oldSchoolId: Int): List<JsonObject> =
        AreaFiles.read(Path.of("data/game/def/npcs/drops/d3_155_revenant_caves.jsonc")).map { it.asJsonObject }
            .first { table -> table.getAsJsonArray("old_school_ids").any { it.asInt == oldSchoolId } }
            .getAsJsonArray("drops").map { it.asJsonObject }

    private fun List<JsonObject>.row(item: Int) = single { it["id"].asInt == item }

    private fun check(expected: Double, row: JsonObject, message: String) =
        assertEquals(expected, row["rarity"].asDouble, expected * 0.001 + 0.000001, message)

    private fun a(level: Int): Int = floor(2200 / floor(sqrt(level.toDouble()))).toInt()

    private fun b(level: Int): Int = 15 + (level + 60) * (level + 60) / 200

    @Test
    fun everyArtefactHasARollOfItsOwn() {
        // The emblem, totem, crystal, statuette, medallion, effigy and relic, each with its share of 40 A kills.
        val shares = mapOf(8186 to 6, 8188 to 4, 8184 to 3, 8190 to 2, 8192 to 1, 8194 to 1, 8196 to 1)
        for ((npc, level) in levels) {
            val drops = drops(npc)
            for ((item, share) in shares) {
                val row = drops.row(item)
                check(share / (a(level) * 40.0), row, "$item of $npc")
                assertEquals(1, drops.count { it["table"] == row["table"] }, "$item of $npc")
            }
        }
    }

    @Test
    fun theSuppliesShareOneTable() {
        val weights = mapOf(8050 to 10, 8198 to 20, 8199 to 10, 8036 to 15, 8040 to 15, 8038 to 10, 8042 to 5)
        for ((npc, level) in levels) {
            val drops = drops(npc)
            for ((item, weight) in weights) {
                check(weight / (250.0 - level), drops.row(item), "$item of $npc")
            }
            assertEquals(1, weights.keys.map { drops.row(it)["table"].asInt }.distinct().size, "$npc")
        }
    }

    @Test
    fun theBoltTipsHaveAWeightOfSixInTheMainTable() {
        for ((npc, level) in levels) {
            val drops = drops(npc)
            val a = a(level)
            for ((item, quantity) in mapOf(8200 to "20-40", 8201 to "3-6")) {
                val row = drops.row(item)
                check(6.0 * (min(a, b(level)) - 1) / (a * 198.0), row, "$item of $npc")
                assertEquals(quantity, row["quantity"].asString)
                assertEquals(1, row["table"].asInt)
            }
        }
    }
}

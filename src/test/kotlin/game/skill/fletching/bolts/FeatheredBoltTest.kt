package game.skill.fletching.bolts

import com.google.gson.JsonObject
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Tests that the bolts from iron to runite can be worn and fired, and by which weapon.
 *
 * @author cbartram
 */
class FeatheredBoltTest {

    private companion object {
        const val RUNE_CROSSBOW = 8024
        val EQUIPMENT: Path = Path.of("data", "game", "def", "equipment")
    }

    private fun read(file: String) =
        GsonUtils.readAsType(EQUIPMENT.resolve(file), Array<JsonObject>::class.java).toList()

    @Test
    fun `only the rune crossbow fires them, each stronger than the last`() {
        val ammo = read("ammo.jsonc").associateBy { it["type"].asString }
        val strengths = FeatheredBolt.entries.map { bolt ->
            val type = ammo.getValue("${bolt.name}_BOLTS")
            assertEquals(listOf(bolt.id), type["ammo"].asJsonArray.map { it.asInt })
            assertEquals(listOf(RUNE_CROSSBOW), type["weapons"].asJsonArray.map { it.asInt })
            type["strength"].asInt
        }
        assertEquals(listOf(46, 64, 82, 100, 115), strengths)
    }

    @Test
    fun `they need the Ranged level of their metal`() {
        val worn = read("equipment.jsonc").associateBy { it["id"].asInt }
        val levels = FeatheredBolt.entries.map { bolt ->
            val requirement = worn.getValue(bolt.id)["requirements"].asJsonArray.single().asJsonObject
            assertEquals("Ranged", requirement["name"].asString)
            requirement["level"].asInt
        }
        assertEquals(listOf(26, 31, 36, 46, 61), levels)
    }
}

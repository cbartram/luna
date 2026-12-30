package game.skill.fletching.bolts

import com.google.gson.JsonObject
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Tests that the bolts from iron to runite can be worn and fired, and by which weapons.
 *
 * @author cbartram
 */
class FeatheredBoltTest {

    private companion object {
        /** The crossbows that fire bolts of iron and better, from iron to rune. */
        val CROSSBOWS = listOf(8063, 8065, 8067, 8069, 8024)

        /** The crossbows that only fire the bolts of the wooden one: bronze and blurite. */
        val WEAK_CROSSBOWS = listOf(8060, 8062)

        val EQUIPMENT: Path = Path.of("data", "game", "def", "equipment")
    }

    private fun read(file: String) =
        GsonUtils.readAsType(EQUIPMENT.resolve(file), Array<JsonObject>::class.java).toList()

    @Test
    fun `a crossbow fires bolts up to its own metal, each stronger than the last`() {
        val ammo = read("ammo.jsonc").associateBy { it["type"].asString }
        val strengths = FeatheredBolt.entries.mapIndexed { tier, bolt ->
            val type = ammo.getValue("${bolt.name}_BOLTS")
            assertEquals(listOf(bolt.id), type["ammo"].asJsonArray.map { it.asInt })
            assertEquals(CROSSBOWS.drop(tier).toSet(), type["weapons"].asJsonArray.map { it.asInt }.toSet())
            type["strength"].asInt
        }
        assertEquals(listOf(46, 64, 82, 100, 115), strengths)
    }

    @Test
    fun `every crossbow fires the bolts of the wooden one`() {
        val ammo = read("ammo.jsonc").associateBy { it["type"].asString }
        for (type in listOf("BOLTS", "BARBED_BOLTS", "OPAL_BOLTS", "PEARL_BOLTS")) {
            assertEquals((listOf(837, 767) + WEAK_CROSSBOWS + CROSSBOWS).toSet(),
                ammo.getValue(type)["weapons"].asJsonArray.map { it.asInt }.toSet(), type)
        }
    }

    @Test
    fun `crossbows have the levels and the attack bonus of their metal`() {
        val worn = read("equipment.jsonc").associateBy { it["id"].asInt }
        val stats = (WEAK_CROSSBOWS + CROSSBOWS).map { id ->
            val crossbow = worn.getValue(id)
            val bonuses = crossbow["bonuses"].asJsonArray.map { it.asInt }
            assertEquals(bonuses[4], bonuses.sum(), "other bonuses of $id")
            assertEquals(3 to false, crossbow["index"].asInt to crossbow["two_handed?"].asBoolean)
            crossbow["requirements"].asJsonArray.single().asJsonObject["level"].asInt to bonuses[4]
        }
        assertEquals(listOf(1 to 18, 16 to 30, 26 to 42, 31 to 54, 36 to 66, 46 to 78, 61 to 90), stats)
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

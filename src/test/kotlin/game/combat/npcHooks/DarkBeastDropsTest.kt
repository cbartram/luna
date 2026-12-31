package game.combat.npcHooks

import com.google.gson.JsonObject
import io.luna.util.GsonUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Compares the drops of the dark beasts with the rates of the Old School wiki.
 *
 * @author cbartram
 */
class DarkBeastDropsTest {

    private companion object {
        const val DARK_BEAST = 2783
        const val DARK_BOW = 8116
        const val HARD_CLUE = 2722
        const val DEATH_TALISMAN = 1456
    }

    private val table = GsonUtils.readAsType(Path.of("data", "game", "def", "npcs", "drops.jsonc"),
        Array<JsonObject>::class.java).single { entry -> entry["ids"]?.asJsonArray?.any { it.asInt == DARK_BEAST } == true }

    private val drops = table["drops"].asJsonArray.map { it.asJsonObject }

    private fun rate(id: Int) = drops.single { it["id"].asInt == id }["rarity"].asDouble

    private fun roll(id: Int) = drops.single { it["id"].asInt == id }["table"].asInt

    @Test
    fun `the rates are those of the wiki`() {
        assertEquals(1.0 / 512, rate(DARK_BOW))
        assertEquals(1.0 / 128, rate(HARD_CLUE))
        assertEquals(1.0 / 128, rate(DEATH_TALISMAN))
        assertEquals(3.0 / 128, table["gem_chance"].asDouble)
        assertEquals(3.0 / 128, table["rare_chance"].asDouble)
    }

    @Test
    fun `the bow takes the place of the other drops and the clue comes beside them`() {
        assertEquals(roll(DEATH_TALISMAN), roll(DARK_BOW))
        assertTrue(roll(HARD_CLUE) != roll(DARK_BOW))
        // Above 1 the rates of a roll would only be weights.
        val main = drops.filter { it["table"].asInt == roll(DARK_BOW) && it["rarity"].asDouble < 1.0 }
        assertTrue(main.sumOf { it["rarity"].asDouble } < 1.0)
    }
}

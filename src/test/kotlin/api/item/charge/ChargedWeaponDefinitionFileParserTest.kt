package api.item.charge

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.AmmoDefinition
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.util.parser.impl.AmmoDefinitionFileParser
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.OptionalInt

/**
 * Reads charged weapon files, good and bad.
 *
 * @author cbartram
 */
class ChargedWeaponDefinitionFileParserTest {

    private companion object {
        @BeforeAll
        @JvmStatic
        fun initialize() {
            InventoryProductionFixtures.initialize()
            if (AmmoDefinition.ALL.isEmpty()) AmmoDefinitionFileParser().run()
        }

        const val HOLD = """{ "name": "chaos runes", "items": [562], "capacity": 100 }"""
    }

    @TempDir
    lateinit var folder: Path

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    private fun parse(json: String) {
        val file = Files.writeString(folder.resolve("charged_weapons.jsonc"), json)
        val degradable = Path.of("data", "game", "def", "equipment", "degradable.jsonc")
        ChargedWeaponDefinitionFileParser(file, degradable).run()
    }

    private fun entry(empty: Int = 7958, charged: Int = empty, extra: String = "", holds: String = HOLD) =
        """{ "empty_id": $empty, "charged_id": $charged, $extra "holds": [$holds] }"""

    private fun assertRefused(json: String, vararg parts: String) {
        val error = assertThrows(RuntimeException::class.java) { parse("[$json]") }
        val message = error.cause!!.message!!
        for (part in parts) {
            assertTrue(part in message) { message }
        }
    }

    @Test
    fun `reads an entry and finds it by both ids`() {
        parse(
            """// comment
            [${
                entry(
                    1381, 1383, """"check_option": 3, "uncharge_option": 5,""",
                    """$HOLD, { "name": "darts", "items": [806, 811], "capacity": 10, "per_use": 2, "use_chance": 0.5 }"""
                )
            }, ${entry()}]"""
        )
        val definition = ChargedWeaponDefinition.get(1381).get()
        assertEquals(definition, ChargedWeaponDefinition.get(1383).get())
        assertEquals(OptionalInt.of(3), definition.checkOption())
        assertEquals(OptionalInt.of(5), definition.unchargeOption())
        assertEquals(1, definition.holds()[0].perUse())
        assertEquals(1.0, definition.holds()[0].useChance())
        assertEquals(2, definition.holds()[1].perUse())
        assertEquals(0.5, definition.holds()[1].useChance())
        assertEquals("darts", definition.holdFor(811).get().name())
        assertEquals(OptionalInt.empty(), ChargedWeaponDefinition.get(7958).get().checkOption())
        assertEquals(2, ChargedWeaponDefinition.all().size)
    }

    @Test
    fun `the shipped file is read and has the Bone staff`() {
        ChargedWeaponDefinitionFileParser().run()
        val staff = ChargedWeaponDefinition.get(7958).orElseThrow()
        assertEquals(7958, staff.emptyId())
        assertEquals(7958, staff.chargedId())
        assertEquals(OptionalInt.of(3), staff.checkOption())
        assertEquals(OptionalInt.of(4), staff.unchargeOption())
        val hold = staff.holds().single()
        assertEquals("chaos runes", hold.name())
        assertEquals(setOf(562), hold.items().toSet())
        assertEquals(20_000, hold.capacity())
        assertEquals(1, hold.perUse())
        assertEquals(1.0, hold.useChance())
        assertEquals(0, hold.activation())
    }

    @Test
    fun `the Wilderness weapons need a thousand ether before they work`() {
        ChargedWeaponDefinitionFileParser().run()
        for ((empty, charged) in listOf(8118 to 8120, 8121 to 8123, 8124 to 8126, 8157 to 8159)) {
            val weapon = ChargedWeaponDefinition.get(empty).orElseThrow()
            assertEquals(charged, weapon.chargedId())
            val hold = weapon.holds().single()
            assertEquals(setOf(8127), hold.items().toSet())
            assertEquals(1_000, hold.activation())
            assertEquals(17_000, hold.capacity())
        }
    }

    @Test
    fun `skips an entry with an item that the cache does not have`() {
        parse(
            "[${entry(30_000)}, ${entry(1381, 100_000)}, " +
                "${entry(1383, holds = """{ "name": "x", "items": [-1], "capacity": 1 }""")}, ${entry()}]"
        )
        assertEquals(listOf(7958), ChargedWeaponDefinition.all().map { it.emptyId() })
    }

    @Test
    fun `refuses an id in two entries`() {
        assertRefused("${entry(1381, 1383)}, ${entry(1387, 1383)}", "entry 2", "1383", "another entry")
    }

    @Test
    fun `refuses a degradable id`() {
        assertRefused(entry(7958, 4856), "entry 1", "4856", "degradable.jsonc")
    }

    @Test
    fun `refuses an id that a degradable item turns into`() {
        for (id in listOf(4207, 4860, 4998)) {
            assertRefused(entry(7958, id), "entry 1", "$id", "degradable.jsonc")
        }
    }

    @Test
    fun `refuses values of the wrong type`() {
        fun hold(body: String) = entry(holds = """{ "name": "x", $body }""")
        assertRefused(hold(""""items": [562], "capacity": "many" """), "entry 1", "\"capacity\" is not a number")
        assertRefused(hold(""""items": 562, "capacity": 1"""), "entry 1", "\"items\" is not a list")
        assertRefused(hold(""""items": ["chaos"], "capacity": 1"""), "entry 1", "\"items\" is not a number")
        assertRefused(entry(holds = "562"), "entry 1", "a hold is not an object")
        assertRefused("""{ "empty_id": 7958, "charged_id": 7958, "holds": {} }""", "entry 1", "is not a list")
    }

    @Test
    fun `refuses numbers that are not whole or do not fit`() {
        fun hold(body: String) = entry(holds = """{ "name": "x", "items": [562], $body }""")
        assertRefused(hold(""""capacity": 4294967297"""), "entry 1", "capacity", "4294967297")
        assertRefused(hold(""""capacity": 1, "per_use": 1.5"""), "entry 1", "per_use", "1.5")
        assertRefused(entry(extra = """"check_option": 4294967297,"""), "entry 1", "check_option")
    }

    @Test
    fun `refuses an element that is not an object`() {
        assertRefused("${entry()}, 5", "entry 2", "not an object")
    }

    @Test
    fun `refuses missing and empty holds`() {
        assertRefused("""{ "empty_id": 7958, "charged_id": 7958 }""", "entry 1", "\"holds\" is missing")
        assertRefused(entry(holds = ""), "entry 1", "no holds")
        assertRefused(entry(holds = """{ "name": "x", "items": [], "capacity": 1 }"""), "entry 1", "has no items")
        assertRefused(entry(holds = """{ "name": "x", "capacity": 1 }"""), "entry 1", "has no items")
    }

    @Test
    fun `refuses an item in two holds`() {
        assertRefused(entry(holds = "$HOLD, $HOLD"), "entry 1", "item 562 is in two holds")
    }

    @Test
    fun `refuses numbers out of range`() {
        fun hold(extra: String) = entry(holds = """{ "name": "x", "items": [562], $extra }""")
        assertRefused(hold(""""capacity": 0"""), "entry 1", "capacity below 1")
        assertRefused(hold(""""capacity": 1, "per_use": 0"""), "entry 1", "per_use below 1")
        assertRefused(hold(""""capacity": 1, "use_chance": 0"""), "entry 1", "use_chance")
        assertRefused(hold(""""capacity": 1, "use_chance": 1.5"""), "entry 1", "use_chance")
        assertRefused(entry(extra = """"check_option": 0,"""), "entry 1", "check_option is 0")
        assertRefused(entry(extra = """"uncharge_option": 6,"""), "entry 1", "uncharge_option is 6")
    }

    @Test
    fun `reads the ammunition hold and allows one for each weapon`() {
        fun hold(id: Int, extra: String = "") = """{ "name": "x$id", "items": [$id], "capacity": 1 $extra }"""
        parse("[${entry(holds = "${hold(562)}, ${hold(811, ", \"ammo\": true")}")}]")
        assertEquals(811, ChargedWeaponDefinition.get(7958).get().ammoHold().get().items().single())

        val ammo = """, "ammo": true"""
        assertRefused(entry(holds = "${hold(807, ammo)}, ${hold(811, ammo)}"), "entry 1", "two holds", "ammo")
        assertRefused(entry(holds = hold(811, """, "ammo": 1""")), "entry 1", "true or false")
        assertRefused(entry(holds = hold(811, """, "ammo": true, "per_use": 2""")), "entry 1", "per_use of 1")
    }

    @Test
    fun `refuses an ammunition hold with an item that is not ammunition`() {
        val hold = """{ "name": "darts", "items": [811, 562], "capacity": 1, "ammo": true }"""
        assertRefused(entry(holds = hold), "entry 1", "item 562", "darts", "ammo.jsonc")
    }

    @Test
    fun `refuses check in slot 5`() {
        assertRefused(entry(extra = """"check_option": 5,"""), "entry 1", "7958", "check_option is 5", "drop")
    }

    @Test
    fun `refuses a missing field`() {
        assertRefused("""{ "charged_id": 7958, "holds": [$HOLD] }""", "entry 1", "\"empty_id\" is missing")
    }
}

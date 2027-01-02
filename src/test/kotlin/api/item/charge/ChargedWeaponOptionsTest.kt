package api.item.charge

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import com.google.common.collect.ImmutableList
import game.combat.npcHooks.KrakenWeapons
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.ItemDefinitionDecoder
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.util.parser.impl.AmmoDefinitionFileParser
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.OptionalInt

/**
 * The item menus of the cache offer what the server answers for charged weapons.
 *
 * @author cbartram
 */
class ChargedWeaponOptionsTest {

    private companion object {
        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initialize()

        /** The number of the first item that `data/tools/maps/items.txt` adds behind the 377 ones. */
        const val FIRST_IMPORTED = 7956

        const val SLAYER_HELMET = 7962

        /** Reads every item of the installed cache, by item id. */
        fun readItems(): Map<Int, ItemDefinition> {
            val builder = ImmutableList.builder<ItemDefinition>()
            Cache().use {
                it.open()
                ItemDefinitionDecoder().decode(it, builder)
            }
            return builder.build().associateBy { it.id() }
        }

        /** Reads the inventory options of every item in the installed cache, by item id. */
        fun readOptions(): Map<Int, List<String>> = readItems().mapValues { it.value.inventoryActions.toList() }
    }

    /** The darts inside a blowpipe have to be ammunition, which the entries are checked for. */
    private fun loadDefinitions() {
        AmmoDefinitionFileParser().run()
        ChargedWeaponDefinitionFileParser().run()
    }

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    @Test
    fun `every charged weapon has its options in the slots that the data file names`() {
        TestCache.require377()
        val options = readOptions()
        loadDefinitions()
        for (weapon in ChargedWeaponDefinition.all()) {
            val menu = options.getValue(weapon.chargedId())
            weapon.checkOption().ifPresent { assertEquals("Check", menu[it - 1], "item ${weapon.chargedId()}") }
            weapon.unchargeOption().ifPresent {
                // The client puts "Drop" into slot 5 when the cache leaves it empty, and both names send the same click.
                val names = if (it == 5) setOf("null", "Uncharge") else setOf("Uncharge")
                assertTrue(menu[it - 1] in names, "item ${weapon.chargedId()} has ${menu[it - 1]}")
            }
        }
    }

    @Test
    fun `every imported item with Check or Uncharge has an entry that answers it`() {
        TestCache.require377()
        val items = readItems()
        loadDefinitions()
        for (item in items.values.filter { it.id() >= FIRST_IMPORTED }) {
            item.inventoryActions.forEachIndexed { index, option ->
                if (option != "Check" && option != "Uncharge") return@forEachIndexed
                // The "Check" of the Slayer helmet tells the Slayer task, and holds no charges.
                if (item.id() == SLAYER_HELMET && option == "Check") return@forEachIndexed
                // The "Check" of the abyssal tentacle tells how long the whip lasts.
                if (item.id() == KrakenWeapons.ABYSSAL_TENTACLE && option == "Check") return@forEachIndexed
                val weapon = ChargedWeaponDefinition.get(item.id())
                val slot = weapon.map { if (option == "Check") it.checkOption() else it.unchargeOption() }
                    .orElse(OptionalInt.empty())
                assertEquals(OptionalInt.of(index + 1), slot) {
                    "${item.name} (${item.id()}) has \"$option\" in slot ${index + 1}, which nothing answers. Give it " +
                        "an entry in charged_weapons.jsonc with that slot, or leave the option out in definitions.py."
                }
            }
        }
    }

    @Test
    fun `only the Bone staff of the Scurrius weapons has more than Wield`() {
        TestCache.require377()
        val options = readOptions()
        val wield = listOf("null", "Wield", "null", "null", "null")
        assertEquals(wield, options[7956], "Bone mace")
        assertEquals(wield, options[7957], "Bone shortbow")
        assertEquals(listOf("null", "Wield", "Check", "Uncharge", "null"), options[7958], "Bone staff")
        assertEquals(List(5) { "null" }, options[7959], "Scurrius' spine")
    }
}

package game.skill.magic

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import api.predef.weapon
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import java.util.OptionalInt
import java.util.Random
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Tests how Bryophyta's staff pays for spells with the nature runes inside of it.
 *
 * @author cbartram
 */
class BryophytasStaffTest {

    private companion object {
        const val NATURE = 561
        const val LAW = 563

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private lateinit var player: Player
    private lateinit var equipment: Equipment

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinition.loadAll(listOf(ChargedWeaponDefinition(
            BryophytasStaff.EMPTY, BryophytasStaff.CHARGED, OptionalInt.of(3), OptionalInt.of(4),
            ImmutableList.of(Hold("nature runes", ImmutableSet.of(NATURE), 1000, 1, 1.0)), true)))
        player = InventoryProductionFixtures.bot()
        equipment = Equipment(player)
        `when`(player.equipment).thenReturn(equipment)
    }

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    private fun wield(runes: Int) {
        equipment[Equipment.WEAPON] = ChargedWeapons.load(Item(BryophytasStaff.EMPTY), NATURE, runes).weapon
    }

    private fun cost(staffRunes: Int, vararg items: Item) =
        Magic.spellCost(99, items.toList(), { false }, BryophytasStaff.CHARGED, 1,
                        listOf(RuneRequirement(Rune.NATURE, 3), RuneRequirement(Rune.LAW, 1)), staffRunes)

    @Test
    fun `the staff pays before the inventory does`() {
        assertEquals(SpellCost.Castable(listOf(Item(LAW, 1)), 3), cost(5, Item(NATURE, 10), Item(LAW, 1)))
    }

    @Test
    fun `the inventory pays for what the staff lacks`() {
        assertEquals(SpellCost.Castable(listOf(Item(NATURE, 2), Item(LAW, 1)), 1), cost(1, Item(NATURE, 10), Item(LAW, 1)))
    }

    @Test
    fun `the staff holds no other runes and cannot pay without enough of its own`() {
        assertEquals(SpellCost.MissingRune(Rune.LAW), cost(1000))
        assertEquals(SpellCost.MissingRune(Rune.NATURE), cost(2, Item(LAW, 1)))
    }

    @Test
    fun `only the charged staff in the hand has runes`() {
        assertEquals(0, BryophytasStaff.runes(null))
        assertEquals(0, BryophytasStaff.runes(Item(BryophytasStaff.EMPTY)))
        wield(40)
        assertEquals(40, BryophytasStaff.runes(equipment.weapon))
    }

    @Test
    fun `a spell takes all of its runes, and one less when it is lucky`() {
        wield(10)
        BryophytasStaff.use(player, 3) { 1 }
        assertEquals(7, BryophytasStaff.runes(equipment.weapon))
        BryophytasStaff.use(player, 3) { 0 }
        assertEquals(5, BryophytasStaff.runes(equipment.weapon))
    }

    @Test
    fun `the last rune leaves the empty staff`() {
        wield(1)
        BryophytasStaff.use(player, 1) { 1 }
        assertEquals(BryophytasStaff.EMPTY, equipment.weapon?.id)
    }

    @Test
    fun `one rune in fifteen is saved`() {
        val random = Random(227)
        var used = 0
        repeat(60) {
            wield(1000)
            repeat(999) { BryophytasStaff.use(player, 1) { random.nextInt(BryophytasStaff.SAVE_CHANCE) } }
            used += 1000 - BryophytasStaff.runes(equipment.weapon)
        }
        assertEquals(14.0 / 15, used / (60 * 999.0), 0.005)
    }

    @Test
    fun `the items of a spell can be taken out of the inventory as before`() {
        val items = CastItems(listOf(Item(LAW, 1)), 1)
        assertEquals(listOf(Item(LAW, 1)), items.toList())
        wield(2)
        items.with(Item(NATURE, 1)).useStaff(player)
        assertTrue(BryophytasStaff.runes(equipment.weapon) in 1..2)
    }
}

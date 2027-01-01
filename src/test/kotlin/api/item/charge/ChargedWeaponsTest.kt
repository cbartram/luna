package api.item.charge

import api.attr.Attr
import api.bot.script.InventoryProductionFixtures
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.item.Bank
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.Player
import io.luna.game.persistence.PlayerData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import java.util.OptionalInt

/**
 * Charges weapons of three shapes, with definitions of the test's own.
 *
 * @author cbartram
 */
class ChargedWeaponsTest {

    private companion object {
        const val BONE_STAFF = 7958
        const val PIPE_EMPTY = 1381
        const val PIPE_CHARGED = 1383
        const val TRIDENT_EMPTY = 1387
        const val TRIDENT_CHARGED = 1389
        const val FEATHER = 314
        const val BRONZE_DART = 806
        const val IRON_DART = 807
        const val RUNE_DART = 811
        const val FIRE = 554
        const val DEATH = 560
        const val CHAOS = 562

        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()

        fun hold(name: String, vararg items: Int, capacity: Int = 100, perUse: Int = 1, useChance: Double = 1.0) =
            Hold(name, ImmutableSet.copyOf(items.toList()), capacity, perUse, useChance)

        fun weapon(empty: Int, charged: Int, vararg holds: Hold) = ChargedWeaponDefinition(
            empty, charged, OptionalInt.of(3), OptionalInt.of(4), ImmutableList.copyOf(holds)
        )

        val staff = weapon(BONE_STAFF, BONE_STAFF, hold("chaos runes", CHAOS, capacity = 20))
        val pipe = weapon(
            PIPE_EMPTY, PIPE_CHARGED,
            hold("scales", FEATHER, useChance = 2.0 / 3),
            hold("darts", BRONZE_DART, IRON_DART, RUNE_DART, useChance = 0.8)
        )
        val trident = weapon(
            TRIDENT_EMPTY, TRIDENT_CHARGED,
            hold("death runes", DEATH), hold("chaos runes", CHAOS), hold("fire runes", FIRE, capacity = 500, perUse = 5)
        )
    }

    private lateinit var player: Player
    private lateinit var equipment: Equipment

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinition.loadAll(listOf(staff, pipe, trident))
        player = InventoryProductionFixtures.bot()
        equipment = Equipment(player)
        `when`(player.equipment).thenReturn(equipment)
    }

    @AfterEach
    fun tearDown() = ChargedWeaponDefinition.loadAll(emptyList())

    private fun loadAll(empty: Int, vararg items: Pair<Int, Int>): Item {
        var weapon = Item(empty)
        for ((id, amount) in items) {
            val result = ChargedWeapons.load(weapon, id, amount)
            assertEquals(amount, result.loaded)
            weapon = result.weapon
        }
        return weapon
    }

    private fun totals(items: List<Item>) =
        items.groupBy { it.id }.mapValues { entry -> entry.value.sumOf { it.amount } }

    private fun wield(item: Item) = equipment.set(Equipment.WEAPON, item)

    private fun wielded(): Item = equipment[Equipment.WEAPON]!!

    private fun assertEmpty(item: Item, id: Int) {
        assertEquals(id, item.id)
        assertFalse(item is DynamicItem)
        assertFalse(item.isDynamic)
        assertFalse(ChargedWeapons.isCharged(item))
    }

    /**
     * Loads, uses until nothing more can be used, and unloads. Everything put in is used or returned.
     */
    private fun loadUseUnload(
        definition: ChargedWeaponDefinition,
        items: List<Pair<Int, Int>>,
        uses: Int,
        roll: () -> Double = { 0.0 }
    ) {
        val input = items.toMap()
        wield(loadAll(definition.emptyId(), *items.toTypedArray()))
        assertEquals(definition.chargedId(), wielded().id)
        val used = ArrayList<Item>()
        var count = 0
        while (true) {
            used += ChargedWeapons.use(player, roll = roll) ?: break
            count++
        }
        assertEquals(uses, count)
        val result = ChargedWeapons.unload(wielded())
        assertEmpty(result.weapon, definition.emptyId())
        assertEquals(input, totals(used + result.items))
    }

    @Test
    fun `bone staff is used until it is empty`() {
        loadUseUnload(staff, listOf(CHAOS to 7), 7)
        assertEmpty(wielded(), BONE_STAFF)
    }

    @Test
    fun `blowpipe with use chances gives back what it saved`() {
        var next = 0
        val rolls = doubleArrayOf(0.9, 0.5, 0.1, 0.99, 0.0)
        // Saved items last longer, so the number of shots depends on the rolls alone.
        val input = listOf(FEATHER to 10, RUNE_DART to 6)
        wield(loadAll(PIPE_EMPTY, *input.toTypedArray()))
        val used = ArrayList<Item>()
        while (true) {
            used += ChargedWeapons.use(player) { rolls[next++ % rolls.size] } ?: break
        }
        assertTrue(totals(used).getValue(RUNE_DART) == 6)
        val result = ChargedWeapons.unload(wielded())
        assertEmpty(result.weapon, PIPE_EMPTY)
        assertEquals(input.toMap(), totals(used + result.items))
    }

    @Test
    fun `blowpipe works with each kind of dart and keeps the other hold when one runs out`() {
        for (dart in listOf(BRONZE_DART, IRON_DART, RUNE_DART)) {
            loadUseUnload(pipe, listOf(FEATHER to 5, dart to 3), 3)
            assertEquals(PIPE_CHARGED, wielded().id)
            assertEquals(mapOf(FEATHER to 2), totals(ChargedWeapons.contents(wielded())))
            assertEquals(0, ChargedWeapons.chargesLeft(wielded()))
        }
    }

    @Test
    fun `the last use of the blowpipe leaves the plain empty id`() {
        loadUseUnload(pipe, listOf(FEATHER to 3, IRON_DART to 3), 3)
        assertEmpty(wielded(), PIPE_EMPTY)
    }

    @Test
    fun `a saved item is not reported as used`() {
        wield(loadAll(PIPE_EMPTY, FEATHER to 2, IRON_DART to 2))
        assertEquals(emptyList<Item>(), ChargedWeapons.use(player) { 0.999 })
        assertEquals(listOf(Item(IRON_DART, 1)), ChargedWeapons.use(player) { 0.7 })
        assertEquals(mapOf(FEATHER to 2, IRON_DART to 1), totals(ChargedWeapons.contents(wielded())))
    }

    @Test
    fun `trident takes five fire runes for each use`() {
        loadUseUnload(trident, listOf(DEATH to 10, CHAOS to 8, FIRE to 32), 6)
        assertEquals(TRIDENT_CHARGED, wielded().id)
        loadUseUnload(trident, listOf(DEATH to 2, CHAOS to 2, FIRE to 10), 2)
        assertEmpty(wielded(), TRIDENT_EMPTY)
    }

    @Test
    fun `charges left is what the emptiest hold allows`() {
        val weapon = loadAll(TRIDENT_EMPTY, DEATH to 10, CHAOS to 8, FIRE to 32)
        assertEquals(6, ChargedWeapons.chargesLeft(weapon))
        assertEquals(0, ChargedWeapons.chargesLeft(loadAll(TRIDENT_EMPTY, DEATH to 10)))
        assertEquals(0, ChargedWeapons.chargesLeft(Item(TRIDENT_EMPTY)))
    }

    @Test
    fun `nothing is taken when a hold has too little`() {
        val weapon = loadAll(TRIDENT_EMPTY, DEATH to 3, CHAOS to 3, FIRE to 4)
        wield(weapon)
        assertNull(ChargedWeapons.use(player))
        assertSame(weapon, wielded())
        assertEquals(mapOf(DEATH to 3, CHAOS to 3, FIRE to 4), totals(ChargedWeapons.contents(weapon)))
        wield(Item(TRIDENT_EMPTY))
        assertNull(ChargedWeapons.use(player))
        equipment.set(Equipment.WEAPON, null)
        assertNull(ChargedWeapons.use(player))
    }

    @Test
    fun `loading stops at the capacity and at another kind of item`() {
        val first = ChargedWeapons.load(Item(BONE_STAFF), CHAOS, 15)
        val second = ChargedWeapons.load(first.weapon, CHAOS, 15)
        assertEquals(5, second.loaded)
        assertEquals(mapOf(CHAOS to 15), totals(ChargedWeapons.contents(first.weapon)))
        assertEquals(mapOf(CHAOS to 20), totals(ChargedWeapons.contents(second.weapon)))

        val full = ChargedWeapons.load(second.weapon, CHAOS, 1)
        assertEquals(0, full.loaded)
        assertSame(second.weapon, full.weapon)

        val darts = loadAll(PIPE_EMPTY, IRON_DART to 1)
        assertEquals(0, ChargedWeapons.load(darts, RUNE_DART, 1).loaded)
        assertEquals(1, ChargedWeapons.load(darts, FEATHER, 1).loaded)

        val plain = Item(BONE_STAFF)
        for ((id, amount) in listOf(FIRE to 1, CHAOS to 0, CHAOS to -1)) {
            assertSame(plain, ChargedWeapons.load(plain, id, amount).weapon)
        }
        assertEquals(0, ChargedWeapons.load(Item(4151), CHAOS, 1).loaded)
    }

    @Test
    fun `unloading an item without contents returns it unchanged`() {
        for (item in listOf(Item(BONE_STAFF), DynamicItem(4856))) {
            val result = ChargedWeapons.unload(item)
            assertSame(item, result.weapon)
            assertEquals(emptyList<Item>(), result.items)
            assertFalse(ChargedWeapons.isCharged(item))
        }
    }

    @Test
    fun `contents survive a removed definition`() {
        val weapons = listOf(
            loadAll(BONE_STAFF, CHAOS to 4) to BONE_STAFF,
            loadAll(PIPE_EMPTY, FEATHER to 3, RUNE_DART to 2) to PIPE_EMPTY,
            loadAll(TRIDENT_EMPTY, DEATH to 1, CHAOS to 2, FIRE to 5) to TRIDENT_EMPTY
        )
        val expected = weapons.map { totals(ChargedWeapons.contents(it.first)) }
        ChargedWeaponDefinition.loadAll(emptyList())
        weapons.forEachIndexed { index, (weapon, empty) ->
            assertTrue(ChargedWeapons.isCharged(weapon))
            wield(weapon)
            assertNull(ChargedWeapons.use(player))
            val result = ChargedWeapons.unload(weapon)
            assertEmpty(result.weapon, empty)
            assertEquals(expected[index], totals(result.items))
        }
    }

    @Test
    fun `contents survive a hold that no longer accepts them`() {
        val staffItem = loadAll(BONE_STAFF, CHAOS to 4)
        val pipeItem = loadAll(PIPE_EMPTY, FEATHER to 3, RUNE_DART to 2)
        val tridentItem = loadAll(TRIDENT_EMPTY, DEATH to 1, CHAOS to 2, FIRE to 5)
        ChargedWeaponDefinition.loadAll(
            listOf(
                weapon(BONE_STAFF, BONE_STAFF, hold("death runes", DEATH)),
                weapon(PIPE_EMPTY, PIPE_CHARGED, hold("darts", BRONZE_DART)),
                weapon(TRIDENT_EMPTY, TRIDENT_CHARGED, hold("fire runes", FIRE, perUse = 10))
            )
        )
        for ((item, inside) in listOf(
            staffItem to mapOf(CHAOS to 4),
            pipeItem to mapOf(FEATHER to 3, RUNE_DART to 2),
            tridentItem to mapOf(DEATH to 1, CHAOS to 2, FIRE to 5)
        )) {
            assertTrue(ChargedWeapons.isCharged(item))
            assertEquals(0, ChargedWeapons.chargesLeft(item))
            wield(item)
            assertNull(ChargedWeapons.use(player))
            assertEquals(inside, totals(ChargedWeapons.unload(item).items))
        }
    }

    private fun write(inventory: Inventory, bank: Bank, worn: Equipment): PlayerData {
        val data = PlayerData("charged")
        data.inventory = inventory.save()
        data.bank = bank.save()
        data.equipment = worn.save()
        return data
    }

    private fun read(data: PlayerData): PlayerData =
        Attr.gson().fromJson(Attr.gson().toJson(data), PlayerData::class.java)

    private fun count(containers: List<ItemContainer>, id: Int): Int = containers.sumOf { container ->
        container.filterNotNull().sumOf { item ->
            (if (item.id == id) item.amount else 0) +
                ChargedWeapons.contents(item).filter { it.id == id }.sumOf { it.amount }
        }
    }

    private fun restore(data: PlayerData): List<ItemContainer> {
        val owner = InventoryProductionFixtures.bot()
        val inventory = Inventory(owner).also { it.load(data.inventory) }
        val bank = Bank(owner).also { it.load(data.bank) }
        val worn = Equipment(owner).also { it.load(data.equipment) }
        return listOf(inventory, bank, worn)
    }

    @Test
    fun `charged weapons come back the same from the player data json`() {
        player.inventory.set(0, loadAll(PIPE_EMPTY, FEATHER to 30, RUNE_DART to 20))
        player.bank.set(2, loadAll(TRIDENT_EMPTY, DEATH to 9, CHAOS to 8, FIRE to 35))
        wield(loadAll(BONE_STAFF, CHAOS to 20))
        ChargedWeapons.use(player)

        val json = Attr.gson().toJson(write(player.inventory, player.bank, equipment))
        assertTrue("weapon_charges@api.item.charge.WeaponCharges" in json)
        val (inventory, bank, worn) = restore(Attr.gson().fromJson(json, PlayerData::class.java))

        val pipeItem = inventory[0]!!
        assertEquals(PIPE_CHARGED, pipeItem.id)
        assertEquals(mapOf(FEATHER to 30, RUNE_DART to 20), totals(ChargedWeapons.contents(pipeItem)))
        assertEquals(7, ChargedWeapons.chargesLeft(bank[2]))
        assertEquals(mapOf(CHAOS to 19), totals(ChargedWeapons.contents(worn[Equipment.WEAPON])))

        // A login followed by a save, with nothing reading the attributes in between.
        val (unreadInventory, unreadBank, unreadWorn) =
            restore(Attr.gson().fromJson(json, PlayerData::class.java))
        val again = restore(read(write(unreadInventory as Inventory, unreadBank as Bank, unreadWorn as Equipment)))
        assertEquals(19, count(again, CHAOS) - 8)
        ChargedWeaponDefinition.loadAll(emptyList())
        assertEmpty(ChargedWeapons.unload(again[0][0]!!).weapon, PIPE_EMPTY)
    }

    @Test
    fun `a save taken before loading holds the runes once`() {
        val inventory = player.inventory
        inventory.set(0, Item(BONE_STAFF))
        inventory.set(1, Item(CHAOS, 10))

        fun charge(amount: Int) {
            val result = ChargedWeapons.load(inventory[0]!!, CHAOS, amount)
            inventory.set(1, inventory[1]!!.let { Item(it.id, it.amount - result.loaded) })
            inventory.set(0, result.weapon)
        }

        val beforeFirst = write(inventory, player.bank, equipment)
        charge(4)
        assertEquals(10, count(restore(read(beforeFirst)), CHAOS))

        val beforeSecond = write(inventory, player.bank, equipment)
        charge(3)
        assertEquals(10, count(restore(read(beforeSecond)), CHAOS))

        val beforeUnload = write(inventory, player.bank, equipment)
        val result = ChargedWeapons.unload(inventory[0]!!)
        inventory.set(1, Item(CHAOS, inventory[1]!!.amount + result.items.single().amount))
        inventory.set(0, result.weapon)
        assertEquals(10, count(restore(read(beforeUnload)), CHAOS))
        assertEquals(10, count(listOf(inventory), CHAOS))
    }

    @Test
    fun `a save taken before the last use keeps the weapon whole`() {
        wield(loadAll(BONE_STAFF, CHAOS to 1))
        val before = write(player.inventory, player.bank, equipment)
        ChargedWeapons.use(player)
        assertEmpty(wielded(), BONE_STAFF)
        assertEquals(1, count(restore(read(before)), CHAOS))
    }
}

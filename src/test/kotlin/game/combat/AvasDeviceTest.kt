package game.combat

import api.item.charge.ChargedWeapons
import game.item.toxic.ToxicBlowpipe
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.AvasDevice
import io.luna.game.model.mob.combat.RangedAmmoRecovery
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`

/**
 * Checks where fired ammunition goes while a player wears one of Ava's capes.
 *
 * @author cbartram
 */
class AvasDeviceTest {

    private companion object {
        const val SHOTS = 20_000
        const val STEEL_ARROW = 886
        private const val RUNE_DART = 811
        const val RUNE_ARROW = 892
        const val RUNE_KNIFE = 868
        const val MAPLE_SHORTBOW = 853
        const val BRONZE_PLATEBODY = 1117
        const val LEATHER_BODY = 1129
        const val RUNE_PLATEBODY = 1127
        const val AHRIMS_ROBETOP = 4712

        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()
    }

    /**
     * The shares of a number of shots that came back, landed and broke.
     */
    private class Shares(val back: Double, val landed: Double, val broken: Double)

    private lateinit var player: Bot
    private lateinit var equipment: Equipment

    @BeforeEach
    fun setUp() {
        player = InventoryProductionFixtures.bot()
        equipment = Equipment(player)
        `when`(player.equipment).thenReturn(equipment)
        equipment.set(Equipment.WEAPON, Item(MAPLE_SHORTBOW))
    }

    private fun wear(device: AvasDevice) = equipment.set(Equipment.CAPE, Item(device.id))

    private fun shoot(ammo: Int = STEEL_ARROW, slot: Int = Equipment.AMMUNITION): Shares {
        var back = 0
        var landed = 0
        repeat(SHOTS) {
            equipment.set(slot, null)
            val recovery = RangedAmmoRecovery.launch(player, Item(ammo))
            if (equipment.computeIdForIndex(slot) == ammo) {
                assertNull(recovery, "one projectile came back and landed")
                back++
            } else if (recovery != null) {
                landed++
            }
        }
        return Shares(back / SHOTS.toDouble(), landed / SHOTS.toDouble(), (SHOTS - back - landed) / SHOTS.toDouble())
    }

    private fun assertShares(back: Double, landed: Double, broken: Double, actual: Shares) {
        assertEquals(back, actual.back, 0.02, "back")
        assertEquals(landed, actual.landed, 0.02, "landed")
        assertEquals(broken, actual.broken, 0.02, "broken")
    }

    @Test
    fun `nothing comes back without a cape`() = assertShares(0.0, 0.8, 0.2, shoot())

    @Test
    fun `the attractor brings back three in five`() {
        wear(AvasDevice.ATTRACTOR)
        assertShares(0.6, 0.2, 0.2, shoot())
    }

    @Test
    fun `the accumulator brings back almost three in four`() {
        wear(AvasDevice.ACCUMULATOR)
        assertShares(0.72, 0.08, 0.2, shoot())
    }

    @Test
    fun `the last thrown weapon returns to the hand`() {
        wear(AvasDevice.ACCUMULATOR)
        assertShares(0.72, 0.08, 0.2, shoot(RUNE_KNIFE, Equipment.WEAPON))
    }

    @Test
    fun `magnetic bodies stop the capes and others do not`() {
        wear(AvasDevice.ACCUMULATOR)
        for (body in listOf(RUNE_PLATEBODY, AHRIMS_ROBETOP)) {
            equipment.set(Equipment.CHEST, Item(body))
            assertNull(AvasDevice.worn(player), "body $body")
            assertEquals(0.0, shoot().back)
        }
        for (body in listOf(BRONZE_PLATEBODY, LEATHER_BODY)) {
            equipment.set(Equipment.CHEST, Item(body))
            assertEquals(AvasDevice.ACCUMULATOR, AvasDevice.worn(player), "body $body")
        }
    }

    @Test
    fun `ammunition joins its own stack and never replaces another`() {
        wear(AvasDevice.ACCUMULATOR)
        equipment.set(Equipment.AMMUNITION, Item(STEEL_ARROW, 100))
        repeat(100) { RangedAmmoRecovery.launch(player, Item(STEEL_ARROW)) }
        assertTrue(equipment.computeAmountForIndex(Equipment.AMMUNITION) > 100)

        equipment.set(Equipment.AMMUNITION, Item(RUNE_ARROW, 100))
        repeat(100) { RangedAmmoRecovery.launch(player, Item(STEEL_ARROW)) }
        assertEquals(Item(RUNE_ARROW, 100), equipment[Equipment.AMMUNITION])
    }

    @Test
    fun `an activity that keeps ammunition goes first`() {
        wear(AvasDevice.ACCUMULATOR)
        `when`(player.controllers.primary.recoverAmmo(any())).thenReturn(true)
        val shares = shoot()
        assertEquals(0.0, shares.back)
        assertEquals(0.0, shares.landed)
    }

    @Test
    fun `a weapon that fires what is inside of it gets nothing back, unless it is a blowpipe`() {
        wear(AvasDevice.ACCUMULATOR)
        equipment.set(Equipment.AMMUNITION, null)
        equipment.set(Equipment.WEAPON, Item(STEEL_ARROW))
        repeat(100) { RangedAmmoRecovery.launch(player, Item(RUNE_DART), true) }
        assertEquals(Item(STEEL_ARROW), equipment[Equipment.WEAPON])
        assertNull(equipment[Equipment.AMMUNITION])

        ChargedWeaponDefinitionFileParser().run()
        equipment.set(Equipment.WEAPON, ChargedWeapons.load(Item(ToxicBlowpipe.EMPTY), RUNE_DART, 100).weapon)
        repeat(SHOTS) { RangedAmmoRecovery.launch(player, Item(RUNE_DART), true) }
        // Four of five darts do not break, and the accumulator finds nine of ten of those.
        val back = ChargedWeapons.contents(equipment[Equipment.WEAPON]).sumOf { it.amount } - 100
        assertEquals(minOf(0.72, (16_383 - 100) / SHOTS.toDouble()), back / SHOTS.toDouble(), 0.02)
    }

    @Test
    fun `the capes are worn as capes and need their Ranged level`() {
        for ((device, level) in mapOf(AvasDevice.ATTRACTOR to 30, AvasDevice.ACCUMULATOR to 50)) {
            val definition = EquipmentDefinition.ALL.get(device.id).orElse(null)
            assertNotNull(definition, "$device")
            assertEquals(Equipment.CAPE, definition.index)
            assertEquals(level, definition.requirements.single().level)
        }
    }
}

package engine.combat

import api.bot.script.InventoryProductionFixtures
import api.combat.magic.CombatSpellHandler.resetAutocast
import io.luna.Luna
import io.luna.LunaContext
import io.luna.LunaRuntime
import io.luna.game.GameSettings
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerCredentials
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.state.PlayerWeaponSpecialBar
import io.luna.net.client.GameClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks when a player's autocast spell is remembered and when it is forgotten.
 *
 * @author cbartram
 */
class RememberedAutocastTest {

    companion object {
        private const val ANCIENT_STAFF = 4675
        private const val STAFF_OF_AIR = 1381
        private const val ABYSSAL_WHIP = 4151

        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            for (varp in listOf(PlayerWeaponSpecialBar.SPECIAL_ENERGY_VARP, 43, 108, 301)) {
                if (VarpDefinition.ALL.get(varp).isEmpty) {
                    VarpDefinition.ALL.storeDefinition(VarpDefinition(varp, 0))
                }
            }
        }
    }

    private val barrage: CombatSpellDefinition get() = CombatSpell.ICE_BARRAGE.def

    private fun autocaster(): Player {
        val context = mock(LunaContext::class.java, RETURNS_DEEP_STUBS)
        `when`(context.game.thread).thenReturn(Thread.currentThread())
        return Player(context, PlayerCredentials("caster", "fixture")).also {
            it.setClient(mock(GameClient::class.java, RETURNS_DEEP_STUBS))
            it.spellbook = Spellbook.ANCIENT
            wield(it, ANCIENT_STAFF)
            it.combat.magic.isAutocasting = true
            it.combat.magic.setAutocastSpell(barrage)
        }
    }

    private fun wield(plr: Player, weapon: Int) {
        plr.equipment.set(Equipment.WEAPON, Item(weapon))
        plr.combat.weapon.refreshWeapon()
        plr.combat.magic.refreshAutocast()
    }

    /** Runs [checks] in the production mode, because casting is free in development. */
    private fun inProduction(checks: () -> Unit) {
        val settings = Luna.settings().game()
        val mode = GameSettings::class.java.getDeclaredField("runtimeMode").also { it.isAccessible = true }
        val before = mode.get(settings)
        mode.set(settings, LunaRuntime.PRODUCTION)
        try {
            checks()
        } finally {
            mode.set(settings, before)
        }
    }

    @Test
    fun `the spell waits while another weapon is in hand`() {
        val plr = autocaster()
        assertTrue(plr.combat.magic.isCasting)
        assertEquals(3, plr.cachedVarps[108])
        for (weapon in listOf(ABYSSAL_WHIP, STAFF_OF_AIR)) {
            wield(plr, weapon)
            assertFalse(plr.combat.magic.isCasting, "$weapon")
            assertEquals(barrage, plr.combat.magic.autocastSpell)
            wield(plr, ANCIENT_STAFF)
            assertTrue(plr.combat.magic.isCasting, "$weapon")
        }
    }

    @Test
    fun `a staff that cannot cast the spell does not show it`() {
        val plr = autocaster()
        wield(plr, STAFF_OF_AIR)
        assertEquals(1, plr.cachedVarps[108])
        wield(plr, ANCIENT_STAFF)
        assertEquals(3, plr.cachedVarps[108])
    }

    @Test
    fun `a cast that fails is no reason to forget the spell`() {
        val plr = autocaster()
        wield(plr, ABYSSAL_WHIP)
        assertFalse(plr.combat.magic.removeRunes(barrage))
        wield(plr, ANCIENT_STAFF)
        inProduction { assertFalse(plr.combat.magic.removeRunes(barrage), "without runes and at level 1") }
        assertEquals(barrage, plr.combat.magic.autocastSpell)
        assertTrue(plr.combat.magic.isAutocasting)
    }

    @Test
    fun `cancelling forgets the spell`() {
        val plr = autocaster()
        plr.combat.magic.resetAutocast()
        assertEquals(CombatSpellDefinition.NONE, plr.combat.magic.autocastSpell)
        assertFalse(plr.combat.magic.isAutocasting)
    }
}

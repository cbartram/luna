package game.item.toxic

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import engine.combat.status.StatusAction
import engine.combat.status.hooks.PoisonStatusEffect
import engine.combat.status.hooks.VenomStatusEffect
import game.combat.npcHooks.KrakenWeapons.Trident
import game.item.toxic.SerpentineHelm.Colour
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.EquipmentPoisonDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.damage.CombatDamageType.MAGIC
import io.luna.game.model.mob.combat.damage.CombatDamageType.MELEE
import io.luna.game.model.mob.combat.damage.CombatDamageType.RANGED
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import io.luna.util.parser.impl.EquipmentPoisonDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks what the items of Zulrah hold, when they put venom on somebody, and what the helm protects from.
 *
 * @author cbartram
 */
class ToxicItemsTest {

    companion object {

        private const val RUNE_DART = 811
        private const val ABYSSAL_WHIP = 4151
        private const val POISONED_DAGGER = 5698
        private const val POISON_VARP = 102

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            ChargedWeaponDefinitionFileParser().run()
            if (EquipmentPoisonDefinition.ALL.get(POISONED_DAGGER).isEmpty) EquipmentPoisonDefinitionFileParser().run()
            // The orb of the client that shows venom.
            if (VarpDefinition.ALL.get(POISON_VARP).isEmpty) {
                VarpDefinition.ALL.storeDefinition(VarpDefinition(POISON_VARP, 0))
            }
        }
    }

    private val monster = mock(Npc::class.java)

    private fun load(empty: Int, vararg contents: Pair<Int, Int>): Item =
        contents.fold(Item(empty)) { item, (id, amount) -> ChargedWeapons.load(item, id, amount).weapon }

    private fun bot(weapon: Item? = null, helm: Item? = null): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.equipment[Equipment.WEAPON]).thenReturn(weapon)
        `when`(it.equipment[Equipment.HEAD]).thenReturn(helm)
    }

    private val helm = load(Colour.SERPENTINE.uncharged, ZulrahScales.SCALES to 100)
    private val blowpipe = load(ToxicBlowpipe.EMPTY, RUNE_DART to 10, ZulrahScales.SCALES to 10)
    private val trident = load(Trident.SWAMP.uncharged, 560 to 3, 562 to 3, 554 to 15, ZulrahScales.SCALES to 3)
    private val staff = load(ToxicStaff.UNCHARGED, ZulrahScales.SCALES to 20)

    @Test
    fun `each item holds what it does in Old School`() {
        assertEquals(ToxicBlowpipe.CHARGED, blowpipe.id)
        assertEquals(Trident.SWAMP.charged, trident.id)
        assertEquals(3, ChargedWeapons.chargesLeft(trident))
        assertEquals(ToxicStaff.CHARGED, staff.id)
        assertEquals(Colour.SERPENTINE.charged, helm.id)

        fun most(empty: Int, id: Int) = ChargedWeapons.load(Item(empty), id, 1_000_000).loaded
        assertEquals(16_383, most(ToxicBlowpipe.EMPTY, ZulrahScales.SCALES))
        assertEquals(16_383, most(ToxicBlowpipe.EMPTY, RUNE_DART))
        assertEquals(2_500, most(Trident.SWAMP.uncharged, ZulrahScales.SCALES))
        assertEquals(11_000, most(ToxicStaff.UNCHARGED, ZulrahScales.SCALES))
        for (colour in Colour.values()) assertEquals(11_000, most(colour.uncharged, ZulrahScales.SCALES))
        assertEquals(0, most(ToxicBlowpipe.EMPTY, 817), "poisoned darts do not fit")
    }

    @Test
    fun `the blowpipe is as strong as in Old School with each dart`() {
        fun strength(dart: Int) = ToxicBlowpipe.strength(load(ToxicBlowpipe.EMPTY, ZulrahScales.SCALES to 1, dart to 1))
        assertEquals(listOf(21, 22, 23, 26, 29, 37, 46), listOf(806, 807, 808, 3093, 809, 810, 811).map(::strength))
        assertEquals(ToxicBlowpipe.DARTS.keys,
                     ChargedWeaponDefinition.get(ToxicBlowpipe.EMPTY).orElseThrow().holds().single { it.ammo() }.items().toSet())
    }

    @Test
    fun `the trident of the swamp hits three more than that of the seas`() {
        assertEquals(listOf(24, 31), listOf(78, 99).map(Trident.SWAMP::maxHit))
        assertEquals(listOf(21, 28), listOf(78, 99).map(Trident.SEAS::maxHit))
        assertEquals(4, Trident.SWAMP.maxHit(0))
    }

    @Test
    fun `the weapons envenom one in four, and always together with the helm on a monster`() {
        for ((weapon, type) in listOf(blowpipe to RANGED, trident to MAGIC, staff to MAGIC, staff to MELEE)) {
            assertEquals(0.25, PlayerVenom.chance(bot(weapon), monster, type))
            assertEquals(1.0, PlayerVenom.chance(bot(weapon, helm), monster, type))
            assertEquals(0.25, PlayerVenom.chance(bot(weapon, helm), mock(Player::class.java), type))
        }
        assertEquals(0.0, PlayerVenom.chance(bot(Item(ToxicStaff.UNCHARGED)), monster, MAGIC))
    }

    @Test
    fun `the helm alone envenoms monsters with melee, and more often with poison`() {
        assertEquals(1.0 / 6, PlayerVenom.chance(bot(Item(ABYSSAL_WHIP), helm), monster, MELEE))
        assertEquals(0.5, PlayerVenom.chance(bot(Item(POISONED_DAGGER), helm), monster, MELEE))
        assertEquals(0.0, PlayerVenom.chance(bot(Item(ABYSSAL_WHIP), helm), monster, MAGIC))
        assertEquals(0.0, PlayerVenom.chance(bot(Item(ABYSSAL_WHIP), helm), mock(Player::class.java), MELEE))
        assertEquals(0.0, PlayerVenom.chance(bot(Item(ABYSSAL_WHIP)), monster, MELEE))
        assertEquals(0.0, PlayerVenom.chance(bot(Item(ABYSSAL_WHIP), Item(Colour.SERPENTINE.uncharged)), monster, MELEE))
    }

    @Test
    fun `a helm with scales keeps poison and venom away, but cures nothing`() {
        val wearer = bot(helm = helm)
        val status = StatusAction(wearer)
        assertFalse(status.add(VenomStatusEffect(wearer)))
        assertFalse(status.add(PoisonStatusEffect(wearer, 20)))
        assertFalse(status.isVenomed())

        val empty = bot(helm = Item(Colour.SERPENTINE.uncharged))
        val unprotected = StatusAction(empty)
        assertTrue(unprotected.add(VenomStatusEffect(empty)))
        `when`(empty.equipment[Equipment.HEAD]).thenReturn(helm)
        assertTrue(unprotected.isVenomed())
    }

    @Test
    fun `a helm keeps its scales when it changes its colour`() {
        val magma = SerpentineHelm.recolour(helm, Colour.MAGMA)
        assertEquals(Colour.MAGMA.charged, magma.id)
        assertEquals(100, ChargedWeapons.chargesLeft(magma))
        assertEquals(Colour.TANZANITE.uncharged, SerpentineHelm.recolour(Item(Colour.SERPENTINE.uncharged), Colour.TANZANITE).id)
        assertEquals(Colour.SERPENTINE.charged, SerpentineHelm.recolour(magma, Colour.SERPENTINE).id)
    }
}

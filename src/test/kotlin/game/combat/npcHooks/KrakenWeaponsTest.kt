package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.combat.death.PlayerDeathItems
import api.item.charge.ChargedWeapons
import api.predef.*
import game.item.degradable.DegradableEquipmentHandler.charges
import game.item.degradable.DegradableItemSet
import game.item.degradable.DegradableItemType
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * Checks the charges, the hits and the drops of the trident of the seas and the abyssal tentacle.
 *
 * @author cbartram
 */
class KrakenWeaponsTest {

    companion object {

        private const val DEATH = 560
        private const val CHAOS = 562
        private const val FIRE = 554
        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            ChargedWeaponDefinitionFileParser().run()
        }
    }

    private fun trident(charges: Int): Item =
        listOf(DEATH to 1, CHAOS to 1, FIRE to 5, COINS to 10).fold(Item(KrakenWeapons.UNCHARGED_TRIDENT)) { weapon, (id, each) ->
            ChargedWeapons.load(weapon, id, each * charges).weapon
        }

    @Test
    fun aChargeOfTheTridentTakesRunesAndCoins() {
        val weapon = trident(3)
        assertEquals(KrakenWeapons.TRIDENT, weapon.id)
        assertEquals(3, ChargedWeapons.chargesLeft(weapon))
        assertEquals(2_500, ChargedWeapons.chargesLeft(trident(9_999)))
        assertEquals(0, ChargedWeapons.chargesLeft(ChargedWeapons.load(Item(KrakenWeapons.UNCHARGED_TRIDENT), DEATH, 9).weapon))
    }

    @Test
    fun anAttackWithTheTridentUsesOneCharge() {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.equipment[Equipment.WEAPON]).thenReturn(trident(2))
        val used = ChargedWeapons.use(plr)!!.associate { it.id to it.amount }
        assertEquals(mapOf(DEATH to 1, CHAOS to 1, FIRE to 5, COINS to 10), used)
    }

    @Test
    fun theTridentHitsAsHighAsInOldSchool() {
        assertEquals(listOf(20, 28), listOf(75, 99).map(KrakenWeapons.Trident.SEAS::maxHit))
        assertEquals(1, KrakenWeapons.Trident.SEAS.maxHit(1))
    }

    @Test
    fun theTridentOnlyAttacksMonstersAndOnlyWithCharges() {
        val plr = InventoryProductionFixtures.bot()
        val monster = mock(Npc::class.java)
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.equipment.weapon).thenReturn(trident(1))
        assertNull(KrakenWeapons.tridentRefusal(plr, monster))
        assertNotNull(KrakenWeapons.tridentRefusal(plr, InventoryProductionFixtures.bot()))
        `when`(plr.equipment.weapon).thenReturn(ChargedWeapons.load(Item(KrakenWeapons.UNCHARGED_TRIDENT), DEATH, 1).weapon)
        assertNotNull(KrakenWeapons.tridentRefusal(plr, monster))
        `when`(plr.combat.magic.isCasting).thenReturn(true)
        assertNull(KrakenWeapons.tridentRefusal(plr, monster), "a spell of their own needs no charges")
    }

    @Test
    fun theWhipOfTheTentacleWearsAwayIntoTheTentacle() {
        val stage = GsonUtils.readAsType(Path.of("data/game/def/equipment/degradable.jsonc"), Array<DegradableItemSet>::class.java)
            .single { it.type == DegradableItemType.ABYSSAL_TENTACLE }.items.single()
        assertEquals(KrakenWeapons.ABYSSAL_TENTACLE, stage.id)
        assertEquals(KrakenWeapons.KRAKEN_TENTACLE, stage.nextId)
        assertEquals(-1, stage.prevId, "the drop option dissolves it, without the warning of the other stages")
        assertEquals(KrakenWeapons.TENTACLE_ATTACKS, KrakenWeapons.attacksLeft(Item(KrakenWeapons.ABYSSAL_TENTACLE)))
        val worn = DynamicItem(KrakenWeapons.ABYSSAL_TENTACLE).also { it.charges = 12 }
        assertEquals(12, KrakenWeapons.attacksLeft(worn))
    }

    @Test
    fun theTentacleHasItsOwnSpecialAttack() {
        assertEquals(SpecialAttackType.ABYSSAL_TENTACLE, SpecialAttackType.IDS[KrakenWeapons.ABYSSAL_TENTACLE])
        assertEquals(SpecialAttackType.ABYSSAL_WHIP, SpecialAttackType.IDS[KrakenWeapons.ABYSSAL_WHIP])
    }

    @Test
    fun theSpecialAttackIsNotReplacedByAnOrdinaryOne() {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.equipment.weapon).thenReturn(Item(KrakenWeapons.ABYSSAL_TENTACLE))
        `when`(plr.combat.specialBar.isActivated).thenReturn(false)
        assertTrue(KrakenWeapons.wieldsTentacle(plr))
        `when`(plr.combat.specialBar.isActivated).thenReturn(true)
        assertTrue(!KrakenWeapons.wieldsTentacle(plr))
    }

    @Test
    fun aDeathLeavesOnlyTheTentacle() {
        val item = Item(KrakenWeapons.ABYSSAL_TENTACLE)
        assertTrue(PlayerDeathItems.canBeLost(item))
        assertEquals(listOf(KrakenWeapons.KRAKEN_TENTACLE), PlayerDeathItems.fallApart(item).map { it.id })
    }

    @Test
    fun botsDoNotWearTheWeapons() {
        for (id in listOf(KrakenWeapons.UNCHARGED_TRIDENT, KrakenWeapons.TRIDENT, KrakenWeapons.ABYSSAL_TENTACLE)) {
            assertTrue(id in EquipmentDefinition.NOT_BOT_GEAR, "$id")
        }
    }

    @Test
    fun caveKrakensDropBothWeapons() {
        val drops = AreaFiles.read(Path.of("data/game/def/npcs/drops/d4_160_kraken_cove.jsonc")).map { it.asJsonObject }
            .single().getAsJsonArray("drops").map { it.asJsonObject }
        fun rate(id: Int) = drops.single { it["id"].asInt == id }["rarity"].asDouble
        assertEquals(1.0 / 200, rate(KrakenWeapons.UNCHARGED_TRIDENT), 0.00001)
        assertEquals(1.0 / 1_200, rate(KrakenWeapons.KRAKEN_TENTACLE), 0.00001)
    }
}

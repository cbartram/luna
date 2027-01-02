package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import api.predef.*
import game.combat.npcHooks.revenants.AccursedSceptre
import game.combat.npcHooks.revenants.RevenantWeaponUpgrade
import game.combat.npcHooks.revenants.RevenantWeapons
import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.SkillSet
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks how the accursed sceptre is made and taken apart, and how hard it and its special attack hit.
 *
 * @author cbartram
 */
class AccursedSceptreTest {

    companion object {

        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            ChargedWeaponDefinitionFileParser().run()
        }
    }

    private lateinit var plr: Bot

    @BeforeEach
    fun createPlayer() {
        plr = InventoryProductionFixtures.bot()
    }

    private fun carry(vararg items: Item) = InventoryProductionFixtures.inventory(plr, *items)

    private fun count(id: Int) = plr.inventory.computeAmountForId(id)

    private fun parts() = arrayOf(Item(AccursedSceptre.SKULL), Item(AccursedSceptre.THAMMARONS_SCEPTRE))

    private fun npc(at: Position) = mock(Npc::class.java, RETURNS_DEEP_STUBS).also { `when`(it.position).thenReturn(at) }

    private fun charged(ether: Int) =
        ChargedWeapons.load(Item(AccursedSceptre.UNCHARGED), RevenantWeapons.ETHER, 1_000 + ether).weapon

    @Test
    fun aSkilledCrafterPutsTheSkullOnTheSceptre() {
        `when`(plr.crafting.level).thenReturn(85)
        carry(*parts())
        AccursedSceptre.UPGRADE.combine(plr)
        assertEquals(listOf(1, 0, 0), listOf(AccursedSceptre.UNCHARGED, AccursedSceptre.SKULL,
                                             AccursedSceptre.THAMMARONS_SCEPTRE).map(::count))
    }

    @Test
    fun aLowerCraftingLevelIsNotEnough() {
        `when`(plr.crafting.level).thenReturn(84)
        carry(*parts())
        AccursedSceptre.UPGRADE.combine(plr)
        assertEquals(0, count(AccursedSceptre.UNCHARGED))
        assertEquals(1, count(AccursedSceptre.SKULL))
    }

    @Test
    fun phabelleBileNeedsNoLevelButHerFee() {
        `when`(plr.crafting.level).thenReturn(1)
        carry(*parts(), Item(COINS, RevenantWeaponUpgrade.FEE - 1))
        AccursedSceptre.UPGRADE.pay(plr)
        assertEquals(0, count(AccursedSceptre.UNCHARGED))
        assertEquals(RevenantWeaponUpgrade.FEE - 1, count(COINS))

        carry(Item(COINS, 2))
        AccursedSceptre.UPGRADE.pay(plr)
        assertEquals(1, count(AccursedSceptre.UNCHARGED))
        assertEquals(1, count(COINS))

        carry(Item(COINS, RevenantWeaponUpgrade.FEE))
        AccursedSceptre.UPGRADE.pay(plr)
        assertEquals(RevenantWeaponUpgrade.FEE + 1, count(COINS), "nothing to join, so nothing to pay")
    }

    @Test
    fun theSceptreComesApartIntoBothPieces() {
        carry(Item(AccursedSceptre.UNCHARGED))
        AccursedSceptre.UPGRADE.dismantle(plr, 0)
        assertEquals(listOf(0, 1, 1), listOf(AccursedSceptre.UNCHARGED, AccursedSceptre.SKULL,
                                             AccursedSceptre.THAMMARONS_SCEPTRE).map(::count))
    }

    @Test
    fun aFullInventoryKeepsTheSceptreWhole() {
        carry(Item(AccursedSceptre.UNCHARGED))
        repeat(plr.inventory.computeRemainingSize()) { carry(Item(AccursedSceptre.THAMMARONS_SCEPTRE)) }
        AccursedSceptre.UPGRADE.dismantle(plr, 0)
        assertEquals(1, count(AccursedSceptre.UNCHARGED))
        assertEquals(0, count(AccursedSceptre.SKULL))
    }

    @Test
    fun etherChargesItLikeTheOtherWeapons() {
        assertEquals(AccursedSceptre.CHARGED, charged(5).id)
        assertEquals(5, ChargedWeapons.chargesLeft(charged(5)))
        assertEquals(AccursedSceptre.UNCHARGED, ChargedWeapons.unload(charged(5)).weapon.id)
    }

    @Test
    fun itHitsAsHighAsInOldSchool() {
        assertEquals(listOf(17, 17, 18, 27), listOf(70, 71, 72, 99).map(AccursedSceptre::maxHit))
        assertEquals(listOf(25, 40), listOf(70, 99).map(AccursedSceptre::condemnMaxHit))
    }

    @Test
    fun theAccuracyOfCondemnAndTheWildernessMultiply() {
        val wild = npc(Position(3216, 10128))
        val town = npc(Position(3210, 3424))
        assertEquals(listOf(150, 225), listOf(100, 150).map { RevenantWeapons.accuracyPercent(wild, it) })
        assertEquals(listOf(100, 150), listOf(100, 150).map { RevenantWeapons.accuracyPercent(town, it) })
    }

    @Test
    fun condemnDrainsOnceAndNotFurther() {
        val victim = npc(Position(3216, 10128))
        val skills = mock(SkillSet::class.java)
        `when`(skills.mob).thenReturn(victim)
        val defence = Skill(SKILL_DEFENCE, skills)
        val magic = mock(Skill::class.java)
        defence.staticLevel = 80
        defence.level = 80
        `when`(victim.defence).thenReturn(defence)
        `when`(victim.magic).thenReturn(magic)
        `when`(magic.staticLevel).thenReturn(300)
        repeat(2) { AccursedSceptre.drain(victim) }
        assertEquals(68, defence.level)
        verify(magic, times(2)).weaken(45)
    }

    @Test
    fun theSpecialAttackIsNotReplacedByAnOrdinaryOne() {
        val victim = npc(Position(3216, 10128))
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.equipment.weapon).thenReturn(charged(5))
        `when`(plr.combat.specialBar.isForced).thenReturn(false)
        `when`(plr.combat.specialBar.isActivated).thenReturn(true)
        assertNull(RevenantWeapons.attack(plr, victim))
        assertEquals(SpecialAttackType.ACCURSED_SCEPTRE, SpecialAttackType.IDS[AccursedSceptre.CHARGED])
        assertNull(SpecialAttackType.IDS[AccursedSceptre.UNCHARGED])
    }

    @Test
    fun condemnTakesEnergyAndACharge() {
        val weapon = charged(1)
        `when`(plr.equipment.weapon).thenReturn(weapon)
        `when`(plr.equipment[Equipment.WEAPON]).thenReturn(weapon)
        `when`(plr.magic.level).thenReturn(99)
        val attack = AccursedSceptre.condemn(plr, npc(Position(3216, 10128)))
        val bar = plr.combat.specialBar

        `when`(bar.checkEnergy(AccursedSceptre.ENERGY_COST)).thenReturn(false)
        assertNull(attack.onAttack(mock(CombatDamage::class.java)))
        assertEquals(1, ChargedWeapons.chargesLeft(weapon), "no energy, so no charge is used")
        verify(bar, never()).drain(AccursedSceptre.ENERGY_COST, true)

        `when`(bar.checkEnergy(AccursedSceptre.ENERGY_COST)).thenReturn(true)
        assertNotNull(attack.onAttack(mock(CombatDamage::class.java)))
        assertEquals(0, ChargedWeapons.chargesLeft(weapon))
        verify(bar).drain(AccursedSceptre.ENERGY_COST, true)
    }

    @Test
    fun botsWearTheRingAndLeaveTheSceptre() {
        assertTrue(EquipmentDefinition.NOT_BOT_GEAR.containsAll(listOf(AccursedSceptre.UNCHARGED, AccursedSceptre.CHARGED)))
        assertFalse(8160 in EquipmentDefinition.NOT_BOT_GEAR)
        assertEquals(Equipment.RING, EquipmentDefinition.ALL.retrieve(8160).index)
    }
}

package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import api.predef.*
import game.bot.scripts.combat.PkCombatRecovery
import game.combat.npcHooks.revenants.RevenantWeaponUpgrade
import game.combat.npcHooks.revenants.RevenantWeapons
import game.combat.npcHooks.revenants.WebweaverBow
import io.luna.game.model.Position
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatStance
import io.luna.game.model.mob.combat.CombatStyle
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.combat.state.PlayerRangedCombat
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks how the webweaver bow is made, what it needs and how hard Swarm hits, and the treasonous ring.
 *
 * @author cbartram
 */
class WebweaverBowTest {

    private companion object {
        const val COINS = 995
        const val TREASONOUS_RING = 8176

        fun bonus(id: Int, bonus: EquipmentBonus) = EquipmentDefinition.ALL.retrieve(id).getBonus(bonus.index)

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

    private fun counts() = listOf(WebweaverBow.UNCHARGED, WebweaverBow.FANGS, WebweaverBow.CRAWS_BOW).map(::count)

    private fun charged(ether: Int) =
        ChargedWeapons.load(Item(WebweaverBow.UNCHARGED), RevenantWeapons.ETHER, 1_000 + ether).weapon

    @Test
    fun `a fletcher of level 85 puts the fangs on the bow and takes them off`() {
        carry(Item(WebweaverBow.FANGS), Item(WebweaverBow.CRAWS_BOW))
        `when`(plr.fletching.level).thenReturn(84)
        WebweaverBow.UPGRADE.combine(plr)
        assertEquals(listOf(0, 1, 1), counts())
        `when`(plr.fletching.level).thenReturn(85)
        WebweaverBow.UPGRADE.combine(plr)
        assertEquals(listOf(1, 0, 0), counts())
        WebweaverBow.UPGRADE.dismantle(plr, 0)
        assertEquals(listOf(0, 1, 1), counts())
    }

    @Test
    fun `Derse Venator needs his fee and no level`() {
        `when`(plr.fletching.level).thenReturn(1)
        carry(Item(WebweaverBow.FANGS), Item(WebweaverBow.CRAWS_BOW), Item(COINS, RevenantWeaponUpgrade.FEE - 1))
        WebweaverBow.UPGRADE.pay(plr)
        assertEquals(listOf(0, 1, 1), counts())
        carry(Item(COINS, 2))
        WebweaverBow.UPGRADE.pay(plr)
        assertEquals(listOf(1, 0, 0), counts())
        assertEquals(1, count(COINS))
    }

    @Test
    fun `both bows have the numbers of the wiki`() {
        for (id in listOf(WebweaverBow.UNCHARGED, WebweaverBow.CHARGED)) {
            val bow = EquipmentDefinition.ALL.retrieve(id)
            assertEquals(85, bonus(id, EquipmentBonus.RANGED_ATTACK))
            assertTrue(bow.isTwoHanded && bow.index == Equipment.WEAPON)
            assertEquals(listOf(70), bow.requirements.map { it.level })
        }
        assertEquals(WebweaverBow.CHARGED, charged(5).id)
        assertEquals(5, ChargedWeapons.chargesLeft(charged(5)))
        assertTrue(WebweaverBow.CHARGED in RevenantWeapons.CHARGED && WebweaverBow.UNCHARGED in RevenantWeapons.UNCHARGED)
        assertTrue(EquipmentDefinition.NOT_BOT_GEAR.containsAll(listOf(WebweaverBow.UNCHARGED, WebweaverBow.CHARGED)))
    }

    @Test
    fun `each hit of Swarm deals up to two fifths of a shot, rounded up`() {
        assertEquals(listOf(0, 1, 4, 5, 16, 17), listOf(0, 1, 10, 11, 40, 41).map(WebweaverBow::swarmMaxHit))
    }

    @Test
    fun `Swarm is not replaced by an ordinary shot`() {
        val victim = mock(Npc::class.java, RETURNS_DEEP_STUBS).also { `when`(it.position).thenReturn(Position(3216, 10128)) }
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.equipment.weapon).thenReturn(charged(5))
        `when`(plr.combat.specialBar.isForced).thenReturn(false)
        `when`(plr.combat.specialBar.isActivated).thenReturn(true)
        assertNull(RevenantWeapons.attack(plr, victim))
        assertEquals(SpecialAttackType.WEBWEAVER_BOW, SpecialAttackType.IDS[WebweaverBow.CHARGED])
        assertNull(SpecialAttackType.IDS[WebweaverBow.UNCHARGED])
    }

    @Test
    fun `without energy Swarm costs nothing`() {
        val weapon = charged(1)
        `when`(plr.equipment.weapon).thenReturn(weapon)
        `when`(plr.equipment[Equipment.WEAPON]).thenReturn(weapon)
        val victim = mock(Npc::class.java, RETURNS_DEEP_STUBS).also { `when`(it.position).thenReturn(Position(3216, 10128)) }
        val bar = plr.combat.specialBar
        `when`(bar.checkEnergy(WebweaverBow.ENERGY_COST)).thenReturn(false)
        assertNull(WebweaverBow.swarm(plr, victim).onAttack(mock(CombatDamage::class.java)))
        assertEquals(1, ChargedWeapons.chargesLeft(weapon))
        verify(bar, never()).drain(WebweaverBow.ENERGY_COST, true)
    }

    /**
     * Gives the player the charged bow with [ether] charges and returns a target in the Wilderness, three tiles away.
     */
    private fun aim(ether: Int): Npc {
        val equipment = Equipment(plr)
        val ranged = PlayerRangedCombat(plr)
        `when`(plr.equipment).thenReturn(equipment)
        `when`(plr.position).thenReturn(Position(3216, 10131))
        `when`(plr.skill(SKILL_RANGED).level).thenReturn(99)
        `when`(plr.skill(SKILL_RANGED).staticLevel).thenReturn(99)
        `when`(plr.skills.getSkill(SKILL_RANGED).level).thenReturn(99)
        `when`(plr.combat.ranged).thenReturn(ranged)
        `when`(plr.combat.ammoDef).thenAnswer {
            ranged.refreshAmmo(Equipment.AMMUNITION)
            ranged.ammo
        }
        `when`(plr.combat.stance).thenReturn(CombatStance.ACCURATE)
        `when`(plr.combat.styleDef).thenReturn(CombatStyleDefinition.ALL.getValue(CombatStyle.SHORTBOW_RAPID))
        `when`(plr.combat.getDefaultMaxHit(CombatDamageType.RANGED)).thenReturn(40)
        `when`(plr.combat.specialBar.checkEnergy(WebweaverBow.ENERGY_COST)).thenReturn(true)
        equipment.set(Equipment.WEAPON, charged(ether))
        val victim = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(victim.size()).thenReturn(1)
        `when`(victim.position).thenReturn(Position(3216, 10128))
        return victim
    }

    @Test
    fun `Swarm hits four times for one charge and half of the energy`() {
        val victim = aim(ether = 2)
        val swarm = WebweaverBow.swarm(plr, victim)
        assertNotNull(swarm.onAttack(swarm.calculateDamage(victim)))
        verify(plr.combat.specialBar).drain(50, true)
        assertEquals(1, ChargedWeapons.chargesLeft(plr.equipment.weapon))

        swarm.attack()
        val landings = mockingDetails(victim.combat.impacts).invocations.filter { it.method.name == "schedule" }
            .map { it.getArgument<Int>(0) }
        // The first hit is that of any shot, which the attack itself has queued.
        assertEquals(WebweaverBow.SWARM_HITS, landings.size)
        assertEquals((0 until WebweaverBow.SWARM_HITS).toList(), landings.map { it - landings.min() }.sorted())
    }

    @Test
    fun `a hit of Swarm is accurate twice as often and stays below two fifths of a shot`() {
        val victim = aim(ether = 2)
        val swarm = WebweaverBow.swarm(plr, victim)
        // 40 by 50 percent against a monster of the Wilderness is 60, of which 24 are two fifths.
        assertTrue(List(2_000) { swarm.calculateDamage(victim).rawAmount }.max() <= 24)
        assertEquals(300, RevenantWeapons.accuracyPercent(victim, WebweaverBow.SWARM_ACCURACY))
    }

    @Test
    fun `some hits of Swarm poison with four damage`() {
        val victim = aim(ether = 2)
        val swarm = WebweaverBow.swarm(plr, victim)
        fun landed(amount: Int) = mock(CombatDamage::class.java, RETURNS_DEEP_STUBS).also {
            `when`(it.attacker).thenReturn(plr)
            `when`(it.victim).thenReturn(victim)
            `when`(it.isAccurate).thenReturn(amount > 0)
            `when`(it.rawAmount).thenReturn(amount)
            `when`(it.hasLaunchExperience()).thenReturn(true)
        }
        fun poisons(amount: Int): Int {
            clearInvocations(victim.status)
            repeat(400) { swarm.onDamageApplied(landed(amount)) }
            return mockingDetails(victim.status).invocations.count { it.method.name == "add" }
        }
        assertEquals(0, poisons(0))
        assertTrue(poisons(5) in 20..90)
    }

    @Test
    fun `both bows of the revenants shoot nine tiles far, and ten with the long range style`() {
        fun range(style: CombatStyle) = RevenantWeapons.bowStyle(CombatStyleDefinition.ALL.getValue(style)).range
        assertEquals(listOf(9, 9, 10), listOf(CombatStyle.SHORTBOW_ACCURATE, CombatStyle.SHORTBOW_RAPID,
                                              CombatStyle.SHORTBOW_LONGRANGE).map(::range))
        val victim = aim(ether = 2)
        assertEquals(9, WebweaverBow.swarm(plr, victim).interactionPolicy.distance)
        // Player killers among the bots judge the bow by the same range.
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.combat.weapon.isRanged).thenReturn(true)
        `when`(plr.combat.weapon.styleDef).thenReturn(CombatStyleDefinition.ALL.getValue(CombatStyle.SHORTBOW_RAPID))
        `when`(plr.combat.weapon.id).thenReturn(WebweaverBow.CHARGED)
        assertEquals(9, PkCombatRecovery.attackReach(plr).distance)
        `when`(plr.combat.weapon.id).thenReturn(861) // Magic shortbow
        assertEquals(7, PkCombatRecovery.attackReach(plr).distance)
    }

    @Test
    fun `the treasonous ring stabs and protects against stabs`() {
        assertEquals(Equipment.RING, EquipmentDefinition.ALL.retrieve(TREASONOUS_RING).index)
        assertEquals(listOf(4, 4, 0), listOf(EquipmentBonus.STAB_ATTACK, EquipmentBonus.STAB_DEFENCE,
                                             EquipmentBonus.STRENGTH).map { bonus(TREASONOUS_RING, it) })
    }
}

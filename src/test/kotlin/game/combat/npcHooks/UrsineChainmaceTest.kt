package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import api.predef.*
import engine.combat.status.StatusEffect
import engine.combat.status.StatusEffectType
import game.combat.npcHooks.revenants.RevenantWeaponUpgrade
import game.combat.npcHooks.revenants.RevenantWeapons
import game.combat.npcHooks.revenants.UrsineChainmace
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.SpecialAttackType
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.task.Task
import io.luna.game.task.TaskState
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks how the ursine chainmace is made, what it adds to Viggora's chainmace, and what its special attack takes.
 *
 * @author cbartram
 */
class UrsineChainmaceTest {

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

    private fun parts() = arrayOf(Item(UrsineChainmace.CLAWS), Item(UrsineChainmace.VIGGORAS_CHAINMACE))

    private fun npc(at: Position) = mock(Npc::class.java, RETURNS_DEEP_STUBS).also { `when`(it.position).thenReturn(at) }

    private fun charged(ether: Int) =
        ChargedWeapons.load(Item(UrsineChainmace.UNCHARGED), RevenantWeapons.ETHER, 1_000 + ether).weapon

    @Test
    fun aSmithMakesItAndTakesItApart() {
        `when`(plr.skill(SKILL_SMITHING).level).thenReturn(RevenantWeaponUpgrade.LEVEL)
        carry(*parts())
        UrsineChainmace.UPGRADE.combine(plr)
        assertEquals(1, count(UrsineChainmace.UNCHARGED))
        UrsineChainmace.UPGRADE.dismantle(plr, 0)
        assertEquals(listOf(0, 1, 1), listOf(UrsineChainmace.UNCHARGED, UrsineChainmace.CLAWS,
                                             UrsineChainmace.VIGGORAS_CHAINMACE).map(::count))
    }

    @Test
    fun androsMaiTakesHisFee() {
        carry(*parts(), Item(COINS, RevenantWeaponUpgrade.FEE + 1))
        UrsineChainmace.UPGRADE.pay(plr)
        assertEquals(listOf(1, 1), listOf(UrsineChainmace.UNCHARGED, COINS).map(::count))
    }

    @Test
    fun etherChargesItLikeTheOtherWeapons() {
        assertEquals(UrsineChainmace.CHARGED, charged(5).id)
        assertEquals(UrsineChainmace.UNCHARGED, ChargedWeapons.unload(charged(5)).weapon.id)
        assertTrue(UrsineChainmace.CHARGED in RevenantWeapons.CHARGED)
        assertTrue(UrsineChainmace.UNCHARGED in RevenantWeapons.UNCHARGED)
    }

    @Test
    fun itIsStrongerThanViggorasChainmace() {
        fun bonuses(id: Int) = EquipmentDefinition.ALL.retrieve(id).let { def ->
            listOf(EquipmentBonus.CRUSH_ATTACK, EquipmentBonus.STRENGTH).map { def.getBonus(it.index) }
        }
        assertEquals(listOf(71, 74), bonuses(UrsineChainmace.CHARGED))
        assertEquals(listOf(67, 66), bonuses(8123))
        assertTrue(EquipmentDefinition.NOT_BOT_GEAR.containsAll(listOf(UrsineChainmace.UNCHARGED, UrsineChainmace.CHARGED)))
    }

    @Test
    fun theSpecialAttackIsNotReplacedByAnOrdinaryOne() {
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        `when`(plr.equipment.weapon).thenReturn(charged(5))
        `when`(plr.combat.specialBar.isForced).thenReturn(false)
        `when`(plr.combat.specialBar.isActivated).thenReturn(true)
        assertNull(RevenantWeapons.attack(plr, npc(Position(3216, 10128))))
        assertEquals(SpecialAttackType.URSINE_CHAINMACE, SpecialAttackType.IDS[UrsineChainmace.CHARGED])
        assertNull(SpecialAttackType.IDS[UrsineChainmace.UNCHARGED])
    }

    @Test
    fun bearDownTakesEnergyAndACharge() {
        val weapon = charged(1)
        `when`(plr.equipment.weapon).thenReturn(weapon)
        `when`(plr.equipment[Equipment.WEAPON]).thenReturn(weapon)
        val attack = UrsineChainmace.bearDown(plr, npc(Position(3216, 10128)))
        val bar = plr.combat.specialBar

        `when`(bar.checkEnergy(UrsineChainmace.ENERGY_COST)).thenReturn(false)
        assertNull(attack.onAttack(mock(CombatDamage::class.java)))
        assertEquals(1, ChargedWeapons.chargesLeft(weapon), "no energy, so no charge is used")
        verify(bar, never()).drain(UrsineChainmace.ENERGY_COST, true)

        `when`(bar.checkEnergy(UrsineChainmace.ENERGY_COST)).thenReturn(true)
        assertNotNull(attack.onAttack(mock(CombatDamage::class.java)))
        assertEquals(0, ChargedWeapons.chargesLeft(weapon))
        verify(bar).drain(UrsineChainmace.ENERGY_COST, true)
    }

    @Test
    fun aWoundDeals20DamageOver10TicksAndStopsRunning() {
        val victim = npc(Position(3216, 10128))
        `when`(victim.isAlive).thenReturn(true)
        `when`(victim.state).thenReturn(EntityState.ACTIVE)
        val tasks = ArrayList<Task>()
        val world = victim.world
        doAnswer { tasks += it.getArgument<Task>(0); null }.`when`(world).schedule(any(Task::class.java))
        val hits = ArrayList<CombatDamageAction>()
        doAnswer { hits += it.getArgument<CombatDamageAction>(0); null }.`when`(victim).submitAction(any())

        UrsineChainmace.wound(plr, victim)
        val effects = mockingDetails(victim.status).invocations.filter { it.method.name == "add" }
        assertEquals(StatusEffectType.SLOWED, effects.single().getArgument<StatusEffect<*>>(0).type)

        val wound = tasks.single()
        assertEquals(UrsineChainmace.BLEED_TICKS, wound.delay)
        val run = Task::class.java.getDeclaredMethod("execute").apply { isAccessible = true }
        repeat(20) { if (wound.state != TaskState.CANCELLED) run.invoke(wound) }
        assertEquals(List(5) { 4 }, hits.map { it.damage.rawAmount })
        assertTrue(hits.all { it.source.suppressesCombatEngagement(it.damage) }, "a wound draws nobody back into the fight")
    }

    @Test
    fun aNewWoundTakesThePlaceOfTheOldOne() {
        val victim = npc(Position(3216, 10128))
        `when`(victim.isAlive).thenReturn(true)
        `when`(victim.state).thenReturn(EntityState.ACTIVE)
        val tasks = ArrayList<Task>()
        val world = victim.world
        doAnswer { tasks += it.getArgument<Task>(0); null }.`when`(world).schedule(any(Task::class.java))
        var hits = 0
        doAnswer { hits++; null }.`when`(victim).submitAction(any())

        repeat(2) { UrsineChainmace.wound(plr, victim) }
        val run = Task::class.java.getDeclaredMethod("execute").apply { isAccessible = true }
        repeat(20) { for (task in tasks) if (task.state != TaskState.CANCELLED) run.invoke(task) }
        assertEquals(UrsineChainmace.BLEED_HITS, hits)
    }
}

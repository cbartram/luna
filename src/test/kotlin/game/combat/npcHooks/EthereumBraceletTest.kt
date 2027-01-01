package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.combat.death.PlayerDeathItems
import api.item.charge.ChargedWeapons
import game.combat.npcHooks.revenants.EthereumBracelet
import game.combat.npcHooks.revenants.EthereumBracelet.CHARGED
import game.combat.npcHooks.revenants.EthereumBracelet.UNCHARGED
import game.combat.npcHooks.revenants.RevenantWeapons.ETHER
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Checks the protection, the ether and the loss of the bracelet of ethereum.
 *
 * @author cbartram
 */
class EthereumBraceletTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            ChargedWeaponDefinitionFileParser().run()
        }
    }

    private fun charged(ether: Int): Item = ChargedWeapons.load(Item(UNCHARGED), ETHER, ether).weapon

    private fun wearing(bracelet: Item?): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.equipment[Equipment.HANDS]).thenReturn(bracelet)
        `when`(it.equipment.capacity()).thenReturn(14)
    }

    private fun hit(victim: Bot, amount: Int): CombatDamage = mock(CombatDamage::class.java).also {
        `when`(it.victim).thenReturn(victim)
        `when`(it.rawAmount).thenReturn(amount)
    }

    @Test
    fun aHitLosesThreeQuartersAndCostsAnEther() {
        val bracelet = charged(5)
        val hit = hit(wearing(bracelet), 30)
        EthereumBracelet.absorb(hit)
        verify(hit).cappedAt(7)
        assertEquals(4, ChargedWeapons.chargesLeft(bracelet))

        val miss = hit(wearing(bracelet), 0)
        assertSame(miss, EthereumBracelet.absorb(miss))
        assertEquals(3, ChargedWeapons.chargesLeft(bracelet))
    }

    @Test
    fun withoutEtherNothingIsStopped() {
        for (worn in listOf(null, Item(UNCHARGED))) {
            val hit = hit(wearing(worn), 30)
            assertSame(hit, EthereumBracelet.absorb(hit))
        }
    }

    @Test
    fun onlyRevenantsLeaveTheWearerAlone() {
        fun npc(id: Int) = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }
        for (id in SlayerTaskType.REVENANT.npcs) assertTrue(EthereumBracelet.calms(npc(id), wearing(charged(1))))
        assertFalse(EthereumBracelet.calms(npc(SlayerTaskType.REVENANT.npcs.first()), wearing(Item(UNCHARGED))))
        assertFalse(EthereumBracelet.calms(npc(49), wearing(charged(1))))
    }

    @Test
    fun aDeathAlwaysTakesIt() {
        val (kept, lost) = PlayerDeathItems.select(listOf(Item(1333), charged(100), Item(UNCHARGED)), 3)
        assertEquals(listOf(1333), kept.map { it.id })
        assertEquals(listOf(CHARGED, UNCHARGED), lost.map { it.id })
    }

    @Test
    fun theEtherOfABotGoesIntoItsBracelet() {
        val bot = wearing(null)
        InventoryProductionFixtures.inventory(bot, Item(ETHER, 40))
        InventoryProductionFixtures.bank(bot, Item(UNCHARGED), Item(ETHER, 60))
        assertTrue(EthereumBracelet.topUp(bot, bank = true))
        assertEquals(0, bot.inventory.computeAmountForId(ETHER) + bot.bank.computeAmountForId(ETHER))
        val bracelet = bot.bank.filterNotNull().single()
        assertEquals(CHARGED, bracelet.id)
        assertEquals(100, ChargedWeapons.chargesLeft(bracelet))
        assertEquals(100, EthereumBracelet.etherOf(bot))
    }

    @Test
    fun aWornBraceletGoesToTheBank() {
        val bot = wearing(charged(12))
        EthereumBracelet.store(bot)
        assertEquals(CHARGED, bot.bank.filterNotNull().single().id)
        assertEquals(12, EthereumBracelet.etherOf(bot.also { `when`(it.equipment[Equipment.HANDS]).thenReturn(null) }))
    }

    @Test
    fun onlyOneOfSeveralBraceletsIsCharged() {
        val bot = wearing(null)
        InventoryProductionFixtures.bank(bot, Item(UNCHARGED, 3), Item(ETHER, 20_000))
        assertTrue(EthereumBracelet.topUp(bot, bank = true))
        assertEquals(2, bot.bank.computeAmountForId(UNCHARGED))
        assertEquals(1, bot.bank.computeAmountForId(CHARGED))
        assertEquals(4_000, bot.bank.computeAmountForId(ETHER))
    }

    @Test
    fun nothingHappensWithoutBraceletOrEther() {
        assertFalse(EthereumBracelet.topUp(wearing(null).also { InventoryProductionFixtures.inventory(it, Item(ETHER, 9)) }, true))
        val bot = wearing(null).also { InventoryProductionFixtures.inventory(it, Item(UNCHARGED)) }
        assertFalse(EthereumBracelet.topUp(bot, bank = true))
        assertEquals(1, bot.inventory.computeAmountForId(UNCHARGED))
    }

    @Test
    fun dismantlingGivesEther() {
        val bot = wearing(null).also { InventoryProductionFixtures.inventory(it, Item(UNCHARGED)) }
        EthereumBracelet.dismantle(bot, (0 until bot.inventory.capacity()).first { bot.inventory[it] != null })
        assertEquals(EthereumBracelet.DISMANTLED, bot.inventory.computeAmountForId(ETHER))
        assertEquals(0, bot.inventory.computeAmountForId(UNCHARGED))
    }
}

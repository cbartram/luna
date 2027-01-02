package engine.combat.death

import api.bot.script.InventoryProductionFixtures
import api.combat.death.DeathHookHandler
import api.combat.death.PlayerGraves
import api.combat.death.dsl.DeathHookReceiver
import api.predef.*
import engine.ButtonScripts
import engine.combat.prayer.CombatPrayer
import game.content.respawn.RespawnPoint
import io.luna.game.model.Position
import io.luna.game.model.def.NotedItem
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.map.DynamicMap
import io.luna.game.model.mob.MobDeathAction.DeathStage
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Runs the default player death hook and checks where the kept items end up.
 *
 * @author cbartram
 */
class PlayerDeathTest {
    companion object {
        private const val RUNE_PLATEBODY = 1127
        private const val RUNE_PLATEBODY_NOTE = 1128
        private const val RUNE_FULL_HELM = 1163
        private const val RUNE_SCIMITAR = 1333
        private const val DRAGON_DAGGER = 1215
        private const val LOBSTER = 379
        private const val COINS = 995
        private const val GHOSTSPEAK_AMULET = 552
        private const val BONES = 526
        private const val INVENTORY_SIZE = 28
        private val WILDERNESS = Position(3100, 3600)
        private val PRICES = mapOf(RUNE_PLATEBODY to 38_400L, RUNE_FULL_HELM to 20_000L, DRAGON_DAGGER to 17_000L,
                                   RUNE_PLATEBODY_NOTE to 16_000L, RUNE_SCIMITAR to 15_000L, LOBSTER to 150L,
                                   COINS to 1L)

        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalEconomy = fixtureWorld.economy
    private val originalItems = fixtureWorld.items
    private val originalHook = DeathHookHandler.defaultPlayerHook
    private val economy = mock(WorldEconomy::class.java)
    private val groundItems = mock(GroundItemList::class.java)
    private val dropped = ArrayList<GroundItem>()
    private lateinit var bot: Bot
    private lateinit var equipment: Equipment

    @BeforeEach fun player() {
        `when`(fixtureWorld.economy).thenReturn(economy)
        `when`(economy.getPrice(anyInt())).thenAnswer { PRICES[it.getArgument<Int>(0)] ?: 0L }
        `when`(fixtureWorld.items).thenReturn(groundItems)
        `when`(groundItems.register(any())).thenAnswer { dropped.add(it.getArgument(0)) }
        bot = InventoryProductionFixtures.bot()
        `when`(bot.rights).thenReturn(PlayerRights.PLAYER)
        // These tests are about deaths that drop to the floor, as those of bots do.
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.position).thenReturn(WILDERNESS)
        `when`(bot.dynamicMap).thenReturn(null)
        equipment = Equipment(bot)
        `when`(bot.equipment).thenReturn(equipment)
        DeathHookHandler.defaultPlayerHook = null
        ButtonScripts.loadScript("engine.combat.death.PlayerDeath")
    }

    @AfterEach fun restore() {
        DeathHookHandler.defaultPlayerHook = originalHook
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
        `when`(fixtureWorld.items).thenReturn(originalItems)
    }

    private fun wear(vararg ids: Int) = ids.forEach { Item(it).let { item -> equipment.set(item.equipDef.index, item) } }

    private fun carry(vararg items: Item) = InventoryProductionFixtures.inventory(bot, *items)

    private fun carryUntradeables(count: Int) = carry(*Array(count) { Item(GHOSTSPEAK_AMULET) })

    private fun die() = DeathHookHandler.defaultPlayerHook!!.invoke(DeathHookReceiver(bot, null, DeathStage.DEATH))

    private fun droppedIds() = dropped.map { it.id }.filter { it != BONES }

    @Test fun keptItemsReturnToTheInventoryWhenTheyFit() {
        carry(Item(LOBSTER))
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)
        die()
        assertEquals(listOf(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR), bot.inventory.filterNotNull().map { it.id })
        assertEquals(0, bot.bank.size())
        assertEquals(listOf(LOBSTER), droppedIds())
    }

    @Test fun keptItemsGoToTheBankWhenUntradeablesFillTheInventory() {
        carryUntradeables(INVENTORY_SIZE)
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)
        die()
        assertEquals(INVENTORY_SIZE, bot.inventory.computeAmountForId(GHOSTSPEAK_AMULET))
        for (id in listOf(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)) {
            assertEquals(1, bot.bank.computeAmountForId(id), "item $id")
        }
        assertTrue(droppedIds().isEmpty())
    }

    @Test fun theMostValuableKeptItemTakesTheLastInventorySlot() {
        carryUntradeables(INVENTORY_SIZE - 1)
        wear(RUNE_SCIMITAR, RUNE_FULL_HELM, RUNE_PLATEBODY)
        die()
        assertEquals(1, bot.inventory.computeAmountForId(RUNE_PLATEBODY))
        assertEquals(1, bot.bank.computeAmountForId(RUNE_FULL_HELM))
        assertEquals(1, bot.bank.computeAmountForId(RUNE_SCIMITAR))
        assertTrue(droppedIds().isEmpty())
    }

    @Test fun aKeptNoteIsBankedAsTheItem() {
        NotedItem(RUNE_PLATEBODY).use {
            carryUntradeables(INVENTORY_SIZE - 1)
            carry(Item(RUNE_PLATEBODY_NOTE))
            wear(RUNE_FULL_HELM, DRAGON_DAGGER)
            die()
            assertEquals(1, bot.inventory.computeAmountForId(RUNE_FULL_HELM))
            assertEquals(1, bot.bank.computeAmountForId(DRAGON_DAGGER))
            assertEquals(1, bot.bank.computeAmountForId(RUNE_PLATEBODY))
            assertEquals(0, bot.bank.computeAmountForId(RUNE_PLATEBODY_NOTE))
            assertTrue(droppedIds().isEmpty())
        }
    }

    @Test fun keptItemsWaitAtTheRespawnPointWhenTheBankIsFullToo() {
        carryUntradeables(INVENTORY_SIZE)
        bot.bank.addFillers(bot.bank.computeRemainingSize())
        assertEquals(0, bot.bank.computeRemainingSize())
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM)
        die()
        assertEquals(listOf(RUNE_PLATEBODY, RUNE_FULL_HELM), droppedIds())
        val respawn = RespawnPoint.position(bot)
        assertNotEquals(WILDERNESS, respawn)
        for (item in dropped.filter { it.id != BONES }) {
            assertEquals(respawn, item.position, "item ${item.id}")
            assertFalse(item.view.isGlobal, "item ${item.id}")
            assertTrue(item.view.isViewableFor(bot), "item ${item.id}")
        }
    }

    @Test fun aKeptItemKeepsItsAttributesOnTheGround() {
        carryUntradeables(INVENTORY_SIZE)
        bot.bank.addFillers(bot.bank.computeRemainingSize())
        val attributes = AttributeMap()
        equipment.set(Item(RUNE_PLATEBODY).equipDef.index, DynamicItem(RUNE_PLATEBODY, attributes))
        die()
        assertSame(attributes, dropped.single { it.id == RUNE_PLATEBODY }.attributes())
    }

    @Test fun theKeptPartOfAStackIsBankedAndTheRestDrops() {
        carryUntradeables(INVENTORY_SIZE - 1)
        carry(Item(COINS, 10_000))
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM)
        die()
        assertEquals(1, bot.inventory.computeAmountForId(RUNE_PLATEBODY))
        assertEquals(1, bot.bank.computeAmountForId(RUNE_FULL_HELM))
        assertEquals(1, bot.bank.computeAmountForId(COINS))
        assertEquals(9_999, dropped.single { it.id == COINS }.amount)
    }

    @Test fun protectItemAddsAFourthItemToTheBank() {
        `when`(bot.combat.prayers.isActive(CombatPrayer.PROTECT_ITEM)).thenReturn(true)
        carryUntradeables(INVENTORY_SIZE - 1)
        carry(Item(LOBSTER))
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)
        die()
        assertEquals(1, bot.inventory.computeAmountForId(RUNE_PLATEBODY))
        for (id in listOf(RUNE_FULL_HELM, RUNE_SCIMITAR, LOBSTER)) {
            assertEquals(1, bot.bank.computeAmountForId(id), "item $id")
        }
        assertTrue(droppedIds().isEmpty())
    }

    @Test fun aGraveTakesNotesAndStacksButNoUntradeables() {
        `when`(bot.isBot).thenReturn(false)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.dynamicMap).thenReturn(null)
        NotedItem(RUNE_PLATEBODY).use {
            carry(Item(GHOSTSPEAK_AMULET), Item(RUNE_PLATEBODY_NOTE, 5), Item(COINS, 10_000))
            wear(RUNE_PLATEBODY, RUNE_FULL_HELM, DRAGON_DAGGER)
            die()
            val grave = PlayerGraves.read(bot)!!.items.associate { it.id to it.amount }
            assertEquals(mapOf(RUNE_PLATEBODY_NOTE to 5, COINS to 10_000), grave)
            assertEquals(1, bot.inventory.computeAmountForId(GHOSTSPEAK_AMULET))
            assertTrue(droppedIds().isEmpty())
        }
    }

    @Test fun lostItemsStillDropWhereThePlayerDied() {
        carryUntradeables(INVENTORY_SIZE - 1)
        carry(Item(LOBSTER))
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)
        die()
        assertTrue(LOBSTER in droppedIds())
        assertTrue(dropped.all { it.position == WILDERNESS })
        assertEquals(1, bot.inventory.computeAmountForId(RUNE_PLATEBODY))
        assertEquals(1, bot.bank.computeAmountForId(RUNE_FULL_HELM))
    }

    @Test fun itemsLostInAPrivateAreaLieWhereItPutsItsOwnerBack() {
        val gate = Position(3095, 9832)
        val area = mock(DynamicMap::class.java)
        `when`(area.getRecoveryPosition(bot)).thenReturn(gate)
        `when`(bot.dynamicMap).thenReturn(area)
        carryUntradeables(INVENTORY_SIZE - 1)
        carry(Item(LOBSTER))
        wear(RUNE_PLATEBODY, RUNE_FULL_HELM, RUNE_SCIMITAR)
        die()
        assertTrue(LOBSTER in droppedIds())
        assertEquals(setOf(gate), dropped.map { it.position }.toSet())
    }

    @Test fun anEventBotLeavesNothingOnTheGround() {
        `when`(bot.isEventBot).thenReturn(true)
        carryUntradeables(INVENTORY_SIZE)
        bot.bank.addFillers(bot.bank.computeRemainingSize())
        wear(RUNE_PLATEBODY)
        die()
        assertTrue(dropped.isEmpty())
    }
}

package game.content.revenantCaves

import api.bot.action.BotLootActionHandler
import api.bot.script.InventoryProductionFixtures
import api.combat.death.PlayerDeathItems
import com.google.gson.JsonParser
import engine.coins.CoinLedger
import engine.coins.CoinSource
import game.combat.npcHooks.revenants.RevenantWeapons.ETHER
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.NoteDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks what the Emblem Trader pays for the ancient artefacts, what a chisel gets out of them, and what a death does.
 *
 * @author cbartram
 */
class AncientArtefactsTest {

    companion object {

        private const val COINS = 995

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            if (ItemExchangeDefinition.ALL.size == 0) ItemExchangeDefinitionFileParser().run()
            notes = AncientArtefact.entries.map { NoteDefinition(it.note, it.id) }
        }

        /** The common fixture has no notes. */
        private var notes = emptyList<NoteDefinition>()

        @JvmStatic
        @AfterAll
        fun removeNotes() = notes.forEach { it.close() }
    }

    private fun carrying(vararg items: Item): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.username).thenReturn("artefacts")
        items.forEach { item -> check(it.inventory.add(item)) }
    }

    @Test
    fun theTraderPaysTheOldSchoolPrices() {
        assertEquals(listOf(null, 500_000, 1_000_000, 2_000_000, 4_000_000, 8_000_000, 16_000_000),
                     AncientArtefact.entries.map { it.price })
    }

    @Test
    fun aSaleGivesNewCoins() {
        val plr = carrying(Item(AncientArtefact.EMBLEM.id), Item(AncientArtefact.TOTEM.id),
                           Item(AncientArtefact.CRYSTAL.id))
        assertEquals(1_500_000L, AncientArtefacts.offerFor(plr))
        CoinLedger.live.drain(emptyMap()) { true }

        AncientArtefacts.sellAll(plr)

        assertEquals(1_500_000, plr.inventory.computeAmountForId(COINS))
        assertTrue(plr.inventory.contains(AncientArtefact.CRYSTAL.id))
        assertFalse(plr.inventory.contains(AncientArtefact.EMBLEM.id))
        assertEquals(1_500_000L, CoinLedger.live.drain(emptyMap()) { true }.bots[CoinSource.SHOP_SALES]?.made)
    }

    @Test
    fun aFullInventoryStillTakesTheCoins() {
        val plr = carrying(Item(AncientArtefact.RELIC.id))
        while (plr.inventory.computeRemainingSize() > 0) check(plr.inventory.add(Item(AncientArtefact.CRYSTAL.id)))

        assertTrue(AncientArtefacts.sell(plr, 0, AncientArtefact.RELIC))

        assertEquals(16_000_000, plr.inventory.computeAmountForId(COINS))
    }

    @Test
    fun aChiselGivesOneEtherForEveryFiveHundredCoins() {
        assertEquals(listOf(0, 1_000, 2_000, 4_000, 8_000, 16_000, 32_000),
                     AncientArtefact.entries.map(AncientArtefacts::etherFrom))
        val plr = carrying(Item(AncientArtefact.TOTEM.id), Item(AncientArtefacts.CHISEL))

        AncientArtefacts.breakApart(plr, 0, AncientArtefact.TOTEM)

        assertEquals(2_000, plr.inventory.computeAmountForId(ETHER))
        assertFalse(plr.inventory.contains(AncientArtefact.TOTEM.id))
    }

    @Test
    fun theCrystalStaysWhole() {
        val plr = carrying(Item(AncientArtefact.CRYSTAL.id), Item(AncientArtefacts.CHISEL))

        AncientArtefacts.breakApart(plr, 0, AncientArtefact.CRYSTAL)
        assertFalse(AncientArtefacts.sell(plr, 0, AncientArtefact.CRYSTAL))

        assertTrue(plr.inventory.contains(AncientArtefact.CRYSTAL.id))
    }

    @Test
    fun theyAreTradeableWithNotes() {
        val dump = Files.newBufferedReader(Path.of("data/dumps/items.json")).use { JsonParser.parseReader(it).asJsonArray }
            .map { it.asJsonObject }.associateBy { it["id"].asInt }
        for (artefact in AncientArtefact.entries) {
            val item = dump.getValue(artefact.id)
            val note = dump.getValue(artefact.note)
            assertTrue(item["tradeable"].asBoolean && note["tradeable"].asBoolean, "$artefact")
            assertEquals(artefact.note, item["noted_id"].asInt)
            assertEquals(artefact.id, note["unnoted_id"].asInt)
            assertEquals(artefact.price ?: 250_000, item["value"].asInt)
            assertTrue(ItemExchangeDefinition.canTrade(artefact.id), "$artefact")
        }
    }

    @Test
    fun notesSellAsAStack() {
        val plr = carrying(Item(AncientArtefact.EMBLEM.note, 3))
        assertEquals(1_500_000L, AncientArtefacts.offerFor(plr))

        assertTrue(AncientArtefacts.sell(plr, 0, AncientArtefact.EMBLEM))

        assertEquals(1_500_000, plr.inventory.computeAmountForId(COINS))
        assertFalse(plr.inventory.contains(AncientArtefact.EMBLEM.note))
    }

    @Test
    fun notesBeyondTheLargestStackOfCoinsStay() {
        val plr = carrying(Item(AncientArtefact.RELIC.note, 200))

        assertTrue(AncientArtefacts.sell(plr, 0, AncientArtefact.RELIC))

        assertEquals(134 * 16_000_000, plr.inventory.computeAmountForId(COINS))
        assertEquals(66, plr.inventory.computeAmountForId(AncientArtefact.RELIC.note))
        assertFalse(AncientArtefacts.sell(plr, 0, AncientArtefact.RELIC))
    }

    @Test
    fun aChiselDoesNothingToNotes() {
        val plr = carrying(Item(AncientArtefact.TOTEM.note, 2), Item(AncientArtefacts.CHISEL))

        AncientArtefacts.breakApart(plr, 0, AncientArtefact.TOTEM)

        assertEquals(2, plr.inventory.computeAmountForId(AncientArtefact.TOTEM.note))
        assertEquals(0, plr.inventory.computeAmountForId(ETHER))
    }

    @Test
    fun aDeathNeverLetsThePlayerKeepOne() {
        for (id in AncientArtefact.IDS) {
            val item = Item(id)
            val selection = PlayerDeathItems.select(listOf(item), 4)
            assertEquals(emptyList<Item>(), selection.kept)
            assertEquals(listOf(item), selection.lost)
        }
    }

    @Test
    fun botsPickUpOnlyWhatTheTraderBuys() {
        assertEquals(12, AncientArtefact.SELLABLE.size)
        for (artefact in AncientArtefact.entries) {
            for (id in listOf(artefact.id, artefact.note)) {
                assertEquals(artefact == AncientArtefact.CRYSTAL, id in BotLootActionHandler.LEFT_ALONE, "$id")
                assertEquals(artefact != AncientArtefact.CRYSTAL, id in AncientArtefact.SELLABLE, "$id")
            }
        }
    }
}

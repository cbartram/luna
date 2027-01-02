package game.bot.scripts.combat.npc

import api.bot.script.BotScript
import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.zone.SubZone
import api.item.charge.ChargedWeapons
import api.predef.*
import com.google.common.collect.ImmutableList
import engine.bot.coordinator.skill.SlayerScriptFactory
import engine.bot.gear.BotGearPurpose
import engine.controllers.WildernessLocatableController
import engine.dungeon.DungeonCheck
import game.bot.scripts.combat.RevenantBotScript
import game.combat.npcHooks.revenants.EthereumBracelet
import game.combat.npcHooks.revenants.RevenantWeapons
import game.content.revenantCaves.AncientArtefact
import game.content.revenantCaves.AncientArtefacts
import game.content.revenantCaves.RevenantCaves
import game.content.revenantCaves.RevenantCaves.revenantFeeLostAt
import game.content.revenantCaves.RevenantCaves.revenantFeePaid
import game.skill.slayer.ActiveSlayerTask
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerTaskType
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.NpcDefinitionDecoder
import io.luna.game.model.def.NoteDefinition
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Checks where bots hunt revenants and when they pay to get in.
 *
 * @author cbartram
 */
class RevenantTripsTest {

    companion object {

        private const val COINS = 995
        private const val SHARK = 385

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initialize()
            ChargedWeaponDefinitionFileParser().run()
        }
    }

    private fun bot(coins: Int): Bot = InventoryProductionFixtures.bot().also {
        InventoryProductionFixtures.bank(it, Item(COINS, coins))
    }

    private fun trip(bot: Bot): RevenantBotScript {
        val camps = RevenantTrips.CAMPS.take(1)
        return RevenantBotScript(bot, 30.minutes, camps.map { it.zone }.toMutableList(), RevenantTrips.targets(camps),
            BotGearPurpose.MELEE)
    }

    private fun runs(bot: Bot, script: BotScript?) {
        `when`(bot.scriptStack.current()).thenReturn(script)
    }

    /**
     * The names in the cache, read here because the shared repository of definitions may be locked by another test.
     */
    private fun names(): List<String> {
        val cache = Cache()
        cache.open()
        val npcs = ImmutableList.builder<NpcDefinition>().also { NpcDefinitionDecoder().decode(cache, it) }.build()
        cache.close()
        return npcs.map { it.name }
    }

    @Test
    fun everyCampHoldsTheRevenantsItNames() {
        TestCache.require377()
        val names = names()
        val spawns = DungeonCheck.npcSpawns().filter { it.id in SlayerTaskType.REVENANT.npcs }
        assertEquals(30, spawns.size)
        for (camp in RevenantTrips.CAMPS) {
            val found = spawns.filter { it.position in camp.zone.area }
                .map { names[it.id] }.toSet()
            assertTrue(found.containsAll(camp.names), "${camp.zone} has $found")
            assertTrue(camp.zone.inside in camp.zone.area, "${camp.zone}")
            assertTrue(camp.zone.inside in RevenantCaves.AREA, "${camp.zone}")
            assertTrue(WildernessLocatableController.levelAt(camp.zone.inside) > 0, "${camp.zone}")
        }
        val hunted = RevenantTrips.CAMPS.flatMap { it.names }.toSet()
        val kinds = SlayerTaskType.REVENANT.npcs.map { names[it] }.toSet()
        assertEquals(setOf("Revenant cyclops", "Revenant hellhound", "Revenant demon", "Revenant ork",
                           "Revenant dark beast", "Revenant knight", "Revenant dragon"), kinds - hunted)
    }

    @Test
    fun aBotKeepsCoinsBesidesTheFee() {
        val price = RevenantCaves.FEE + RevenantTrips.RESERVE
        assertNotNull(RevenantTrips.entryBlocker(bot(price - 1)))
        assertNull(RevenantTrips.entryBlocker(bot(price)))
        assertNull(RevenantTrips.entryBlocker(bot(0).also { it.revenantFeePaid = true }))
        for (zone in RevenantTrips.ZONES) assertNotNull(zone.entryBlocker(bot(0)), "$zone")
        assertNull(SubZone.EDGEVILLE_JAIL.entryBlocker(bot(0)))
    }

    @Test
    fun onlyATripToTheRevenantsPaysTheFee() {
        val rich = bot(1_000_000)
        runs(rich, null)
        assertFalse(RevenantTrips.mayEnter(rich))
        runs(rich, trip(rich))
        assertTrue(RevenantTrips.mayEnter(rich))

        val poor = bot(RevenantCaves.FEE)
        runs(poor, trip(poor))
        assertFalse(RevenantTrips.mayEnter(poor))

        val paid = bot(0).also { it.revenantFeePaid = true }
        runs(paid, null)
        assertTrue(RevenantTrips.mayEnter(paid))
    }

    @Test
    fun aDeathInsideKeepsTheBotAway() {
        val bot = bot(1_000_000).also { it.revenantFeePaid = true }
        runs(bot, trip(bot))
        `when`(bot.position).thenReturn(SubZone.REVENANT_GOBLINS.inside)
        RevenantCaves.died(bot, null)
        assertTrue(RevenantTrips.diedRecently(bot))
        assertNotNull(RevenantTrips.entryBlocker(bot))
        assertFalse(RevenantTrips.mayEnter(bot))

        bot.revenantFeeLostAt = System.currentTimeMillis() - RevenantTrips.DEATH_BREAK.inWholeMilliseconds - 1
        assertNull(RevenantTrips.entryBlocker(bot))
        assertTrue(RevenantTrips.mayEnter(bot))
    }

    @Test
    fun aRevenantTaskIsBlockedWithoutTheFee() {
        val poor = bot(RevenantCaves.FEE + RevenantTrips.RESERVE - 1)
        `when`(poor.slayer.staticLevel).thenReturn(99)
        `when`(poor.combatLevel).thenReturn(126)
        assertTrue(SlayerScriptFactory.assignmentBlocked(poor, SlayerTaskType.REVENANT, true))
        assertTrue(SlayerScriptFactory.shouldReplaceAtTurael(poor,
            ActiveSlayerTask(SlayerTaskType.REVENANT, SlayerMaster.KRYSTILIA, 40)))
    }

    @Test
    fun aBotWithoutTheFeeGetsNoTrip() {
        assertNull(RevenantTrips.candidate(bot(RevenantCaves.FEE), 30.minutes))
    }

    @Test
    fun botsGoToTheEmblemTraderWithFoodOrTheBracelet() {
        val bot = bot(0)
        val trip = trip(bot)
        val emblem = Item(AncientArtefact.EMBLEM.id)
        InventoryProductionFixtures.inventory(bot, Item(SHARK, RevenantBotScript.TRADER_FOOD))
        assertFalse(trip.mayVisitTrader())

        InventoryProductionFixtures.inventory(bot, emblem)
        assertTrue(trip.mayVisitTrader())

        bot.inventory.clear()
        InventoryProductionFixtures.inventory(bot, emblem, Item(SHARK, RevenantBotScript.TRADER_FOOD - 1))
        assertFalse(trip.mayVisitTrader())

        val bracelet = ChargedWeapons.load(Item(EthereumBracelet.UNCHARGED), RevenantWeapons.ETHER, 500).weapon
        `when`(bot.equipment[Equipment.HANDS]).thenReturn(bracelet)
        assertTrue(EthereumBracelet.protects(bot))
        assertTrue(trip.mayVisitTrader())
    }

    @Test
    fun theEmblemTraderPaysABotWithoutADialogue() {
        val bot = bot(0)
        `when`(bot.isBot).thenReturn(true)
        // The common fixture has no notes.
        NoteDefinition(AncientArtefact.TOTEM.note, AncientArtefact.TOTEM.id).use {
            InventoryProductionFixtures.inventory(bot, Item(AncientArtefact.EMBLEM.id), Item(AncientArtefact.TOTEM.note))
            AncientArtefacts.talk(bot)
        }
        assertEquals(1_500_000, bot.inventory.computeAmountForId(COINS))
        assertFalse(AncientArtefacts.carriesSellable(bot))
    }

    @Test
    fun artefactsInTheBankCountForTheNextTrip() {
        val bot = bot(0)
        assertFalse(AncientArtefacts.ownsSellable(bot))
        InventoryProductionFixtures.bank(bot, Item(AncientArtefact.CRYSTAL.id))
        assertFalse(AncientArtefacts.ownsSellable(bot))
        InventoryProductionFixtures.bank(bot, Item(AncientArtefact.RELIC.id))
        assertTrue(AncientArtefacts.ownsSellable(bot))
        assertFalse(AncientArtefacts.carriesSellable(bot))
    }
}

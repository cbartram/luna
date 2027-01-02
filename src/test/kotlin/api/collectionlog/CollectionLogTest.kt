package api.collectionlog

import api.bot.script.InventoryProductionFixtures
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import engine.combat.drops.StaticNpcDropTable
import game.content.barrows.BarrowsBrother
import game.content.barrows.BarrowsChest
import game.content.barrows.BarrowsRewardData
import game.content.barrows.BarrowsRun
import game.content.barrows.BarrowsVarbit
import game.content.fightCave.FightCave
import game.content.fightCave.FightCaveController
import game.content.fightCave.FightCaveWaves
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlay
import io.luna.game.model.mob.overlay.AbstractOverlaySet
import io.luna.game.model.mob.varp.PersistentVarp
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import java.nio.file.Path
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*

/**
 * Checks what the pages of the collection log hold, what enters it, who is told and what is saved and shown.
 *
 * @author cbartram
 */
class CollectionLogTest {

    companion object {

        /** What the collection log of Old School lists for each boss that a drop table serves. */
        private val DAGANNOTH_KINGS = listOf("Pet dagannoth prime", "Pet dagannoth supreme", "Pet dagannoth rex",
                                             "Berserker ring", "Archers ring", "Seers ring", "Warrior ring",
                                             "Dragon axe", "Seercull", "Mud battlestaff", "Steel ring")
        private val WIKI = mapOf(
            CountedBoss.ARTIO to listOf("Callisto cub", "Tyrannical ring", "Dragon pickaxe", "Dragon 2h sword",
                                        "Claws of callisto", "Voidwaker hilt"),
            CountedBoss.CALLISTO to listOf("Callisto cub", "Tyrannical ring", "Dragon pickaxe", "Dragon 2h sword",
                                        "Claws of callisto", "Voidwaker hilt"),
            CountedBoss.CALVARION to listOf("Vet'ion jr.", "Ring of the gods", "Dragon pickaxe", "Dragon 2h sword",
                                            "Skull of vet'ion", "Voidwaker blade"),
            CountedBoss.CHAOS_ELEMENTAL to listOf("Pet chaos elemental", "Dragon pickaxe", "Dragon 2h sword",
                                                  "Odium shard 1", "Malediction shard 1"),
            CountedBoss.CHAOS_FANATIC to listOf("Pet chaos elemental", "Odium shard 1", "Malediction shard 1"),
            CountedBoss.CRAZY_ARCHAEOLOGIST to listOf("Odium shard 2", "Malediction shard 2", "Fedora"),
            CountedBoss.BRYOPHYTA to listOf("Bryophyta's essence", "Mossy key", "Champion scroll", "Long bone", "Curved bone"),
            CountedBoss.OBOR to listOf("Hill giant club", "Giant key", "Champion scroll", "Long bone", "Curved bone"),
            CountedBoss.DAGANNOTH_PRIME to DAGANNOTH_KINGS,
            CountedBoss.DAGANNOTH_REX to DAGANNOTH_KINGS,
            CountedBoss.DAGANNOTH_SUPREME to DAGANNOTH_KINGS,
            CountedBoss.GIANT_MOLE to listOf("Baby mole", "Mole skin", "Mole claw", "Immaculate mole skin"),
            CountedBoss.KALPHITE_QUEEN to listOf("Kalphite princess", "Kq head", "Jar of sand", "Dragon 2h sword",
                                                 "Dragon chainbody", "Dragon pickaxe"),
            CountedBoss.KING_BLACK_DRAGON to listOf("Prince black dragon", "Kbd heads", "Dragon pickaxe",
                                                    "Draconic visage"),
            CountedBoss.SCURRIUS to listOf("Scurry", "Scurrius' spine"),
            CountedBoss.SPINDEL to listOf("Venenatis spiderling", "Treasonous ring", "Dragon pickaxe", "Dragon 2h sword",
                                          "Fangs of venenatis", "Voidwaker gem"),
            CountedBoss.VENENATIS to listOf("Venenatis spiderling", "Treasonous ring", "Dragon pickaxe", "Dragon 2h sword",
                                            "Fangs of venenatis", "Voidwaker gem"),
            CountedBoss.VETION to listOf("Vet'ion jr.", "Skull of Vet'ion", "Dragon 2h sword", "Dragon pickaxe",
                                         "Voidwaker blade", "Ring of the gods"))

        @JvmStatic @BeforeAll fun definitions() {
            InventoryProductionFixtures.initializeCombat()
            // The journal that the log opens in.
            if (WidgetDefinition.ALL.get(8134).isEmpty) {
                val journal = mock(WidgetDefinition::class.java)
                `when`(journal.id()).thenReturn(8134)
                WidgetDefinition.ALL.storeDefinition(journal)
            }
        }
    }

    private fun <T : Player> player(type: Class<T>): T {
        val player = mock(type)
        val overlays = mock(AbstractOverlaySet::class.java)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.overlays).thenReturn(overlays)
        return player
    }

    private fun human() = player(Player::class.java)

    private fun npc(id: Int): Npc = mock(Npc::class.java).also { `when`(it.id).thenReturn(id) }

    private fun messages(player: Player) = mockingDetails(player).invocations.filter { it.method.name == "sendMessage" }
        .map { it.arguments[0].toString() }

    /** Opens what `::log [name]` shows and returns the text it sends to the client. */
    private fun shown(player: Player, name: String = ""): List<String> {
        clearInvocations(player, player.overlays)
        CollectionLog.show(player, name)
        val opened = ArgumentCaptor.forClass(AbstractOverlay::class.java)
        verify(player.overlays).open(opened.capture())
        opened.value.onOpen(player)
        return mockingDetails(player).invocations.filter { it.method.name == "sendText" }
            .map { it.arguments[0].toString() }.filter { it.isNotEmpty() }
    }

    @Test fun everyPageHoldsWhatOldSchoolListsAndTheTablesDrop() {
        val tables = GsonUtils.GSON.fromJson(AreaFiles.read(Path.of("data/game/def/npcs/drops.jsonc")),
                                             Array<StaticNpcDropTable>::class.java)
        for ((boss, wiki) in WIKI) {
            // A boss that is counted at its chest has no NPCs here, and its page holds what comes out of the chest.
            val dropped = tables.filter { table ->
                if (boss.npcs.isEmpty()) table.name == boss.title else table.ids.any { it in boss.npcs }
            }.flatMap { it.drops + it.chestDrops.orEmpty() }.filter { it.id >= 0 }.map { it.id }
            val listed = wiki.map { it.lowercase() }.toSet()
            val expected = dropped.filter { id ->
                ItemDefinition.ALL.get(id).map { it.name.lowercase() in listed }.orElse(false)
            }.toSet()
            assertEquals(expected, CollectionLog.PAGES.getValue(boss).items.toSet(), boss.title)
        }
    }

    @Test fun everyCountedBossHasAPageWithoutRepeats() {
        assertEquals(CountedBoss.entries, CollectionLog.PAGES.keys.toList())
        for ((boss, page) in CollectionLog.PAGES) {
            assertTrue(page.items.isNotEmpty(), boss.title)
            assertEquals(page.items.distinct(), page.items, boss.title)
        }
        assertEquals((BarrowsRewardData.uniqueItems.values.flatten() + 4740).toSet(),
                     CollectionLog.PAGES.getValue(CountedBoss.BARROWS).items.toSet())
        assertEquals(listOf(FightCave.FIRE_CAPE), CollectionLog.PAGES.getValue(CountedBoss.TZTOK_JAD).items)
    }

    @Test fun eachDropIsEnteredOnceAndOnlyTheFirstIsTold() {
        val player = human()
        CollectionLog.looted(player, npc(3340), Item(7416))
        CollectionLog.looted(player, npc(3340), Item(7416))
        assertEquals(2, CollectionLog.count(player, 7416))
        assertEquals(listOf("New item added to your collection log: @red@${itemName(7416)}@bla@."), messages(player))
    }

    @Test fun onlyPageItemsOfCountedBossesEnter() {
        val player = human()
        CollectionLog.looted(player, npc(1), Item(7416)) // Not a boss.
        CollectionLog.looted(player, npc(3340), Item(995, 500)) // Not on the page.
        CollectionLog.looted(npc(3340), npc(3340), Item(7416)) // No player owns it.
        CollectionLog.looted(null, npc(3340), Item(7416))
        assertEquals(0, CollectionLog.count(player, 7416))
        assertEquals(0, CollectionLog.count(player, 995))
        assertTrue(messages(player).isEmpty())
    }

    @Test fun aStackCountsItsAmountAndASharedItemIsOneEntry() {
        val player = human()
        CollectionLog.received(player, CountedBoss.BARROWS, Item(4740, 37))
        CollectionLog.received(player, CountedBoss.KING_BLACK_DRAGON, Item(7963))
        CollectionLog.received(player, CountedBoss.KALPHITE_QUEEN, Item(7963))
        assertEquals(37, CollectionLog.count(player, 4740))
        assertEquals(2, CollectionLog.count(player, 7963))
        assertEquals(2, messages(player).size)
        assertTrue("@dbl@${itemName(7963)}: @dre@2" in shown(player, "chaos"))
    }

    /** A person, whose inventory and bank work. */
    private fun adventurer(at: Position): Player {
        val player = InventoryProductionFixtures.bot()
        `when`(player.isAlive).thenReturn(true)
        `when`(player.position).thenReturn(at)
        return player
    }

    @Test fun theBarrowsChestEntersItsItemsWhenTheyAreTakenAndOnlyThen() {
        val player = adventurer(BarrowsChest.position)
        val kills = BarrowsBrother.AHRIM.killed.write(BarrowsVarbit.CHEST_OPEN.write(0, 1), 1)
        `when`(player.varpManager.getValue(PersistentVarp.BARROWS)).thenReturn(1)
        `when`(player.varpManager.getValue(PersistentVarp.BARROWS_KILLS)).thenReturn(kills)
        // Every roll comes out as zero, which takes a piece of the dead brother each time.
        val lucky = object : Random() {
            override fun nextBits(bitCount: Int) = 0
        }
        repeat(player.inventory.capacity()) { player.inventory.add(Item(385)) }

        BarrowsChest.search(player, lucky)
        assertEquals(0, CollectionLog.count(player, 4708))

        player.inventory.clear()
        BarrowsChest.search(player, lucky)
        val taken = BarrowsRewardData.uniqueItems.getValue(BarrowsBrother.AHRIM).filter { player.inventory.contains(it) }
        assertEquals(2, taken.size)
        for (id in taken) assertEquals(1, CollectionLog.count(player, id))

        `when`(player.varpManager.getValue(PersistentVarp.BARROWS)).thenReturn(1 or BarrowsRun.COLLAPSING_MASK)
        BarrowsChest.search(player, lucky)
        for (id in taken) assertEquals(1, CollectionLog.count(player, id))
    }

    /** Lets [player] win the fight with Jad. */
    private fun beatJad(player: Player) {
        val cave = FightCaveController(player, FightCaveWaves.LAST)
        FightCaveController::class.java.getDeclaredField("fighting").apply { isAccessible = true }.setBoolean(cave, true)
        repeat(FightCaveController.WIN_DELAY + 1) { cave.process() }
    }

    @Test fun theFireCapeIsEnteredWhenJadIsBeatenForIt() {
        val player = adventurer(Position(2400, 5088))
        `when`(player.dynamicMap.contains(player.position)).thenReturn(true)

        beatJad(player)
        assertTrue(player.inventory.contains(FightCave.FIRE_CAPE))
        assertEquals(1, CollectionLog.count(player, FightCave.FIRE_CAPE))

        // Somebody who has a cape gets Tokkul in its place.
        beatJad(player)
        assertEquals(1, CollectionLog.count(player, FightCave.FIRE_CAPE))
    }

    @Test fun botsCollectQuietlyAndEventBotsNotAtAll() {
        val bot = player(Bot::class.java)
        `when`(bot.isBot).thenReturn(true)
        CollectionLog.looted(bot, npc(ImportedNpcs.npc(7221)), Item(7959))
        assertEquals(1, CollectionLog.count(bot, 7959))
        assertTrue(messages(bot).isEmpty())

        val eventBot = player(Bot::class.java)
        `when`(eventBot.isEventBot).thenReturn(true)
        CollectionLog.received(eventBot, CountedBoss.SCURRIUS, Item(7959))
        assertEquals(0, CollectionLog.count(eventBot, 7959))
    }

    @Test fun theLogSurvivesASaveAndOldSavesAreEmpty() {
        val player = human()
        assertEquals(0, CollectionLog.count(player, 7959))
        CollectionLog.received(player, CountedBoss.SCURRIUS, Item(7959))
        val gson = Attribute.getGsonInstance()
        val written = gson.toJson(player.attributes().save())
        assertTrue("collection_log@" in written && "scurrius" in written, written)

        val loaded = human()
        val read = gson.fromJson(written, Map::class.java).entries.associate { it.key as String to it.value as Any }
        loaded.attributes().load(read)
        assertEquals(1, CollectionLog.count(loaded, 7959))
        CollectionLog.received(loaded, CountedBoss.SCURRIUS, Item(7959))
        assertEquals(2, CollectionLog.count(loaded, 7959))
        assertTrue(messages(loaded).isEmpty())
    }

    @Test fun theOverviewCountsEveryItemOnce() {
        val player = human()
        CollectionLog.received(player, CountedBoss.DAGANNOTH_REX, Item(6739))
        val all = (CollectionLog.PAGES.values.flatMap { it.items } +
                CollectionLog.TRAIL_PAGES.flatMap { it.items }).toSet()
        val lines = shown(player)
        assertTrue("Items found: @dre@1/${all.size}" in lines, lines.toString())
        // The dragon axe is found for all three kings.
        assertTrue("Dagannoth Prime: @dre@1/3@bla@ (::log prime)" in lines, lines.toString())
    }

    @Test fun aPageShowsTheKillsAndWhatIsMissing() {
        val player = human()
        KillCounts.record(player, CountedBoss.GIANT_MOLE)
        CollectionLog.received(player, CountedBoss.GIANT_MOLE, Item(7416))
        for (name in listOf("mole", "Giant Mole", "giant_mole")) {
            val lines = shown(player, name)
            assertTrue("Kills: @dre@1" in lines, lines.toString())
            assertTrue("@dbl@${itemName(7416)}: @dre@1" in lines, lines.toString())
            assertTrue("@red@${itemName(7418)}" in lines, lines.toString())
        }
    }

    @Test fun anUnknownPageIsSaidSo() {
        val player = human()
        CollectionLog.show(player, "zulrah")
        assertEquals(listOf("There is no collection log page called 'zulrah'. Type ::log for the list."),
                     messages(player))
        verify(player.overlays, never()).open(any())
    }
}

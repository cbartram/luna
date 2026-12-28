package game.content.treasureTrails

import api.bot.script.InventoryProductionFixtures
import api.collectionlog.CollectionLog
import api.killcount.CountedBoss
import game.content.treasureTrails.TreasureTrails.trailItem
import game.content.treasureTrails.TreasureTrails.trailSteps
import io.luna.game.model.Position
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.AbstractOverlay
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*

/**
 * Checks that a finished Treasure Trail is counted once, what it enters in the collection log and what is saved.
 *
 * @author cbartram
 */
class TrailCountTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            // The journal that the log opens in, and the window that shows the rewards of a casket.
            for (id in listOf(8134, 6960)) {
                if (WidgetDefinition.ALL.get(id).isEmpty) {
                    val widget = mock(WidgetDefinition::class.java)
                    `when`(widget.id()).thenReturn(id)
                    WidgetDefinition.ALL.storeDefinition(widget)
                }
            }
        }

        /** Black platebody (t), the first rare reward of an easy trail. */
        private const val TRIMMED_BODY = 2583
    }

    /** Every roll is zero, which gives two of the first rare reward. */
    private val lucky: (Int) -> Int = { 0 }

    private fun adventurer(): Bot {
        val player = InventoryProductionFixtures.bot()
        `when`(player.isAlive).thenReturn(true)
        `when`(player.position).thenReturn(Position(3222, 3222))
        return player
    }

    /** Gives [player] the casket of a trail of [tier] which ends it when opened, and returns its id. */
    private fun lastCasket(player: Player, tier: TrailTier): Int {
        val casket = TrailClues.all.first { it.tier == tier && it.casket != -1 }.casket
        player.inventory.add(Item(casket))
        player.trailItem = casket
        player.trailSteps = tier.maximumSteps - 1
        return casket
    }

    private fun messages(player: Player) = mockingDetails(player).invocations.filter { it.method.name == "sendMessage" }
        .map { it.arguments[0].toString() }

    private fun shown(player: Player, name: String): List<String> {
        clearInvocations(player, player.overlays)
        CollectionLog.show(player, name)
        val opened = ArgumentCaptor.forClass(AbstractOverlay::class.java)
        verify(player.overlays).open(opened.capture())
        opened.value.onOpen(player)
        return mockingDetails(player).invocations.filter { it.method.name == "sendText" }
            .map { it.arguments[0].toString() }.filter { it.isNotEmpty() }
    }

    @Test
    fun theLastCasketCountsOnceAndEntersItsRewards() {
        val player = adventurer()
        val casket = lastCasket(player, TrailTier.EASY)

        assertTrue(TreasureTrails.open(player, casket, lucky))
        assertFalse(TreasureTrails.open(player, casket, lucky))

        assertEquals(1, TrailCounts.get(player, TrailTier.EASY))
        assertEquals(0, TrailCounts.get(player, TrailTier.MEDIUM))
        assertEquals(2, CollectionLog.count(player, TRIMMED_BODY))
        assertTrue("You have completed 1 easy Treasure Trail." in messages(player), messages(player).toString())

        TreasureTrails.open(player, lastCasket(player, TrailTier.EASY), lucky)
        assertEquals(2, TrailCounts.get(player, TrailTier.EASY))
        assertTrue("You have completed 2 easy Treasure Trails." in messages(player), messages(player).toString())
    }

    @Test
    fun aFullInventoryStillCountsAndEnters() {
        val player = adventurer()
        val casket = lastCasket(player, TrailTier.EASY)
        while (player.inventory.computeRemainingSize() > 0) player.inventory.add(Item(385))

        assertTrue(TreasureTrails.open(player, casket, lucky))

        assertEquals(1, TrailCounts.get(player, TrailTier.EASY))
        assertEquals(2, CollectionLog.count(player, TRIMMED_BODY))
    }

    @Test
    fun aStepThatLeadsToAnotherClueCountsNothing() {
        val player = adventurer()
        val casket = lastCasket(player, TrailTier.EASY)
        player.trailSteps = 0

        assertTrue(TreasureTrails.open(player, casket, lucky))

        assertEquals(0, TrailCounts.get(player, TrailTier.EASY))
        assertEquals(0, CollectionLog.count(player, TRIMMED_BODY))
    }

    @Test
    fun theTrailPagesHoldTheRareRewardsAndTheSharedOnes() {
        val pages = CollectionLog.TRAIL_PAGES.associateBy { it.command }
        assertEquals(EasyTrailRewards.rare.size - 1, pages.getValue("easy").items.size)
        assertFalse(2579 in pages.getValue("easy").items)
        assertTrue(2579 in pages.getValue("medium").items)
        assertEquals(TrailRewards.hardRare.map { it.id }, pages.getValue("hard").items)
        assertEquals(15, pages.getValue("shared").items.size)
        val all = pages.values.flatMap { it.items }
        assertEquals(all.distinct(), all)
        assertFalse(995 in all)
        val bossCommands = CollectionLog.PAGES.values.map { it.command }
        assertTrue(pages.keys.none { it in bossCommands })
    }

    @Test
    fun aRewardOfAnotherPageIsShownThereAndAsOneEntry() {
        val player = adventurer()
        CollectionLog.received(player, TrailTier.EASY, Item(2579)) // Wizard boots
        CollectionLog.received(player, TrailTier.HARD, Item(3827)) // Saradomin page 1
        CollectionLog.received(player, TrailTier.EASY, Item(995, 100))

        assertEquals(0, CollectionLog.count(player, 995))
        val medium = shown(player, "medium")
        assertTrue("@dbl@${api.predef.itemName(2579)}: @dre@1" in medium, medium.toString())
        assertTrue("Clues completed: @dre@0" in medium, medium.toString())
        val shared = shown(player, "shared")
        assertTrue("@dbl@${api.predef.itemName(3827)}: @dre@1" in shared, shared.toString())
    }

    @Test
    fun aSaveWithoutCountsLoadsAndTheCountsAreSaved() {
        val gson = Attribute.getGsonInstance()
        fun load(player: Player, json: String) {
            val read = gson.fromJson(json, Map::class.java).entries.associate { it.key as String to it.value as Any }
            player.attributes().load(read)
        }

        // A character file from before trails were counted, with a log and a trail in progress.
        val scroll = TrailClues.all.first { it.tier == TrailTier.MEDIUM }.id
        val old = adventurer()
        load(old, """{"collection_log@api.collectionlog.CollectionLog${'$'}Log":{"bosses":{"scurrius":{"7959":1}}},
            "treasure_trail_item@java.lang.Integer":$scroll,"treasure_trail_steps@java.lang.Integer":2}""")
        assertEquals(1, CollectionLog.count(old, 7959))
        assertEquals(scroll, old.trailItem)
        assertEquals(2, old.trailSteps)
        for (tier in TrailTier.entries) assertEquals(0, TrailCounts.get(old, tier))

        TrailCounts.record(old, TrailTier.MEDIUM)
        CollectionLog.received(old, TrailTier.MEDIUM, Item(2577))
        val loaded = adventurer()
        load(loaded, gson.toJson(old.attributes().save()))
        assertEquals(1, TrailCounts.get(loaded, TrailTier.MEDIUM))
        assertEquals(1, CollectionLog.count(loaded, 2577))
        assertEquals(1, CollectionLog.count(loaded, 7959))

        // A character without a log.
        val empty = adventurer()
        load(empty, "{}")
        assertEquals(0, CollectionLog.count(empty, 7959))
        assertEquals(0, CollectionLog.PAGES.getValue(CountedBoss.SCURRIUS).items.count { CollectionLog.count(empty, it) > 0 })
    }
}

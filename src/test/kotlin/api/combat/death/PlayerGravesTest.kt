package api.combat.death

import api.attr.Attr
import api.bot.script.InventoryProductionFixtures
import api.combat.death.DeathHookHandler.deathItems
import api.combat.death.PlayerGraves.graveData
import api.predef.*
import engine.controllers.WildernessLocatableController.wildernessLevel
import io.luna.game.model.Position
import io.luna.game.model.item.Bank
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.GameObjectList
import io.luna.game.model.`object`.GraveObject
import io.luna.game.persistence.PlayerData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Checks which deaths make a grave, what the owner can take out of it, and what happens when it ends.
 *
 * @author cbartram
 */
class PlayerGravesTest {
    companion object {
        private const val RUNE_PLATEBODY = 1127
        private const val RUNE_SCIMITAR = 1333
        private const val LOBSTER = 379
        private const val COINS = 995
        private val DEATH = Position(3200, 3200)
        private val USES = Attr.int().persist("grave_test_uses")

        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val fixtureWorld = world
    private val originalItems = fixtureWorld.items
    private val originalObjects = fixtureWorld.objects
    private val groundItems = mock(GroundItemList::class.java)
    private val objects = mock(GameObjectList::class.java)
    private val dropped = ArrayList<GroundItem>()
    private val placed = ArrayList<GameObject>()
    private lateinit var player: Player

    @BeforeEach fun setUp() {
        `when`(fixtureWorld.items).thenReturn(groundItems)
        `when`(fixtureWorld.objects).thenReturn(objects)
        `when`(groundItems.register(any())).thenAnswer { dropped.add(it.getArgument(0)) }
        `when`(objects.register(any())).thenAnswer { placed.add(it.getArgument(0)) }
        `when`(objects.unregister(any())).thenAnswer { placed.remove(it.getArgument<GameObject>(0)) }
        player = player()
    }

    @AfterEach fun restore() {
        `when`(fixtureWorld.items).thenReturn(originalItems)
        `when`(fixtureWorld.objects).thenReturn(originalObjects)
    }

    private fun player(attributes: AttributeMap = AttributeMap()): Player {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        `when`(player.attributes()).thenReturn(attributes)
        `when`(player.world).thenReturn(fixtureWorld)
        `when`(player.asPlr()).thenReturn(player)
        `when`(player.position).thenReturn(DEATH)
        `when`(player.health).thenReturn(99)
        `when`(player.dynamicMap).thenReturn(null)
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        return player
    }

    private fun items() = PlayerGraves.read(player)!!.items.map { it.id to it.amount }

    private fun messages(): List<String> = mockingDetails(player).invocations
        .filter { it.method.name == "sendMessage" }.map { it.arguments[0].toString() }

    private fun bury(vararg items: Item) = PlayerGraves.bury(player, items.toList())

    private fun tick(times: Int) = repeat(times) { PlayerGraves.tick(player) }

    @Test fun onlyDeathsOutsideTheWildernessThatNoPlayerCausedMakeAGrave() {
        assertTrue(PlayerGraves.appliesTo(player, null))
        assertTrue(PlayerGraves.appliesTo(player, player))
        assertFalse(PlayerGraves.appliesTo(player, player()))
        assertFalse(PlayerGraves.appliesTo(player, mock(Bot::class.java)))
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.asPlr()).thenReturn(bot)
        // A developer who is logged in through a client is a Bot that is no bot.
        assertTrue(PlayerGraves.appliesTo(bot, null))
        `when`(bot.isBot).thenReturn(true)
        assertFalse(PlayerGraves.appliesTo(bot, null))
        player.wildernessLevel = 5
        assertFalse(PlayerGraves.appliesTo(player, null))
    }

    @Test fun aGraveHoldsTheLostItemsWhereThePlayerDied() {
        bury(Item(RUNE_SCIMITAR), Item(COINS, 500))
        val grave = PlayerGraves.read(player)!!
        assertEquals(DEATH, grave.position)
        assertEquals(PlayerGraves.DURATION_TICKS, grave.ticks)
        assertEquals(listOf(RUNE_SCIMITAR to 1, COINS to 500), items())
        assertTrue(dropped.isEmpty())
    }

    @Test fun onlyTheOwnerSeesTheGrave() {
        bury(Item(RUNE_SCIMITAR))
        PlayerGraves.respawned(player)
        val marker = placed.single() as GraveObject
        assertSame(player, marker.owner)
        assertTrue(marker.view.isViewableFor(player))
        assertFalse(marker.view.isViewableFor(player()))
        assertFalse(marker.view.isGlobal)
    }

    @Test fun lootingTakesEverythingThatFits() {
        bury(Item(RUNE_SCIMITAR), Item(COINS, 500))
        PlayerGraves.respawned(player)
        PlayerGraves.loot(player)
        assertEquals(1, player.inventory.computeAmountForId(RUNE_SCIMITAR))
        assertEquals(500, player.inventory.computeAmountForId(COINS))
        assertNull(PlayerGraves.read(player))
        assertTrue(placed.isEmpty())
        PlayerGraves.loot(player)
        assertEquals(1, player.inventory.computeAmountForId(RUNE_SCIMITAR))
    }

    @Test fun whatDoesNotFitStaysInside() {
        repeat(27) { player.inventory.add(Item(LOBSTER)) }
        bury(Item(RUNE_PLATEBODY), Item(RUNE_SCIMITAR), Item(COINS, 500))
        PlayerGraves.loot(player)
        assertEquals(1, player.inventory.computeAmountForId(RUNE_PLATEBODY))
        assertEquals(listOf(RUNE_SCIMITAR to 1, COINS to 500), items())
    }

    @Test fun aStackGivesWhatThePlayersStackHasRoomFor() {
        player.inventory.add(Item(COINS, Int.MAX_VALUE - 100))
        bury(Item(COINS, 500))
        PlayerGraves.loot(player)
        assertEquals(Int.MAX_VALUE, player.inventory.computeAmountForId(COINS))
        assertEquals(listOf(COINS to 400), items())
    }

    @Test fun unstackableAmountsFillSlotBySlot() {
        repeat(26) { player.inventory.add(Item(RUNE_SCIMITAR)) }
        bury(Item(LOBSTER, 5))
        PlayerGraves.loot(player)
        assertEquals(2, player.inventory.computeAmountForId(LOBSTER))
        assertEquals(listOf(LOBSTER to 3), items())
    }

    @Test fun aSecondDeathDropsTheOldGraveAndSaves() {
        bury(Item(RUNE_SCIMITAR), Item(LOBSTER, 2))
        PlayerGraves.respawned(player)
        `when`(player.position).thenReturn(Position(3210, 3210))
        bury(Item(COINS, 9))
        assertEquals(listOf(RUNE_SCIMITAR to 1, LOBSTER to 1, LOBSTER to 1), dropped.map { it.id to it.amount })
        assertTrue(dropped.all { it.position == DEATH && !it.view.isGlobal && it.view.isViewableFor(player) })
        assertEquals(listOf(COINS to 9), items())
        assertTrue(placed.isEmpty())
        verify(player).save()
    }

    @Test fun aDeathThatLosesNothingLeavesTheOldGrave() {
        bury(Item(RUNE_SCIMITAR))
        bury()
        assertEquals(listOf(RUNE_SCIMITAR to 1), items())
        assertTrue(dropped.isEmpty())
    }

    @Test fun theOwnerIsWarnedAndTheItemsDropWhenTheTimeEnds() {
        bury(Item(RUNE_SCIMITAR))
        PlayerGraves.respawned(player)
        tick(PlayerGraves.DURATION_TICKS - 1)
        assertEquals(1, PlayerGraves.read(player)!!.ticks)
        assertTrue(messages().any { "5 minutes" in it && "collapses" in it })
        assertTrue(messages().any { "1 minute" in it && "collapses" in it })
        assertTrue(dropped.isEmpty())
        tick(1)
        assertNull(PlayerGraves.read(player))
        assertEquals(listOf(RUNE_SCIMITAR), dropped.map { it.id })
        assertTrue(dropped.all { it.position == DEATH && it in player.deathItems })
        assertTrue(placed.isEmpty())
        verify(player).save()
        tick(1)
        assertEquals(1, dropped.size)
    }

    @Test fun theTimeStandsStillWhileThePlayerIsDead() {
        bury(Item(RUNE_SCIMITAR))
        `when`(player.health).thenReturn(0)
        tick(10)
        assertEquals(PlayerGraves.DURATION_TICKS, PlayerGraves.read(player)!!.ticks)
    }

    @Test fun aGraveSurvivesTheSaveWithItsTimeAndAttributes() {
        val charges = AttributeMap()
        charges[USES] = 7
        bury(DynamicItem(RUNE_SCIMITAR, charges), Item(COINS, Int.MAX_VALUE))
        tick(100)
        val data = PlayerData("grave")
        data.attributes = player.attributes().save()
        val json = Attr.gson().toJson(data)
        // Twice, so that a save without any reading of the attribute in between stays whole.
        var attributes = AttributeMap().also { it.load(Attr.gson().fromJson(json, PlayerData::class.java).attributes) }
        data.attributes = attributes.save()
        val again = Attr.gson().toJson(data)
        attributes = AttributeMap().also { it.load(Attr.gson().fromJson(again, PlayerData::class.java).attributes) }

        player = player(attributes)
        val grave = PlayerGraves.read(player)!!
        assertEquals(DEATH, grave.position)
        assertEquals(PlayerGraves.DURATION_TICKS - 100, grave.ticks)
        assertEquals(listOf(RUNE_SCIMITAR to 1, COINS to Int.MAX_VALUE), items())
        val restored = grave.items.first() as DynamicItem
        assertEquals(7, restored.attributes()[USES])
    }

    @Test fun aSaveWithoutAGraveLoadsAsBefore() {
        val attributes = AttributeMap().also { it.load(emptyMap()) }
        player = player(attributes)
        assertNull(PlayerGraves.read(player))
        PlayerGraves.loggedIn(player)
        assertTrue(placed.isEmpty())
        assertTrue(messages().isEmpty())
    }

    @Test fun logoutTakesTheMarkerAwayAndLoginBringsItBack() {
        bury(Item(RUNE_SCIMITAR))
        PlayerGraves.respawned(player)
        tick(50)
        PlayerGraves.unmark(player)
        assertTrue(placed.isEmpty())
        PlayerGraves.loggedIn(player)
        assertEquals(1, placed.size)
        assertEquals(PlayerGraves.DURATION_TICKS - 50, PlayerGraves.read(player)!!.ticks)
        assertTrue(messages().any { "Your grave is" in it })
    }

    @Test fun placesAreDescribedFromWhereThePlayerStands() {
        assertEquals("right here", PlayerGraves.describe(DEATH, DEATH))
        assertEquals("10 tiles north of here", PlayerGraves.describe(DEATH, Position(3201, 3210)))
        assertEquals("20 tiles south west of here", PlayerGraves.describe(DEATH, Position(3180, 3185)))
        assertEquals("5 tiles east of here, underground", PlayerGraves.describe(DEATH, Position(3205, 9600)))
    }
}

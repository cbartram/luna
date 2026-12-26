package api.item.charge

import api.bot.script.InventoryProductionFixtures
import api.combat.death.DeathHookHandler
import api.combat.death.PlayerDeathItems
import api.combat.death.PlayerGraves
import api.combat.death.dsl.DeathHookReceiver
import api.predef.*
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import engine.ButtonScripts
import engine.player.equipment.ItemsKeptOnDeath
import engine.trade.OfferTradeInterface
import game.content.duelArena.DuelArena
import game.content.partyRoom.dropParty.DropPartyInterface
import game.content.partyRoom.dropParty.DropPartyOption
import game.skill.magic.lowHighAlch.AlchemyAction
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.event.impl.WidgetItemClickEvent.WidgetItemFirstClickEvent
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.GroundItemList
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.item.shop.BuyPolicy
import io.luna.game.model.item.shop.Currency
import io.luna.game.model.item.shop.RestockPolicy
import io.luna.game.model.item.shop.Shop
import io.luna.game.model.mob.MobDeathAction.DeathStage
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.SkullIcon
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.any
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.OptionalInt

/**
 * Takes a charged weapon to every way an item can reach another player or vanish: trade, stake, shop, party room,
 * death, the ground and alchemy. The Grand Exchange is in the exchange tests.
 *
 * @author cbartram
 */
class ChargedWeaponLeaksTest {

    private companion object {
        const val SCIMITAR = 1333
        const val DAGGER = 1215
        const val AMULET = 552
        const val BONE_STAFF = 7958
        const val CHAOS = 562
        const val FIRE = 554
        const val PLATEBODY = 1127
        const val FULL_HELM = 1163
        const val LOBSTER = 379
        const val BONES = 526
        const val LONGSWORD = 1305

        @BeforeAll
        @JvmStatic
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            if (VarpDefinition.ALL.get(286).isEmpty) VarpDefinition.ALL.storeDefinition(VarpDefinition(286, 0))
            // The windows of a trade and of a duel stake.
            for (id in listOf(3323, 3321, 6575, 6573)) {
                if (WidgetDefinition.ALL.get(id).isEmpty) {
                    val window = mock(WidgetDefinition::class.java)
                    `when`(window.id()).thenReturn(id)
                    WidgetDefinition.ALL.storeDefinition(window)
                }
            }
        }

        fun hold(name: String, id: Int) = Hold(name, ImmutableSet.of(id), 1_000, 1, 1.0)

        fun definition(empty: Int, charged: Int, vararg holds: Hold) = ChargedWeaponDefinition(
            empty, charged, OptionalInt.of(3), OptionalInt.of(4), ImmutableList.copyOf(holds)
        )

        /** Tradeable when empty, with two holds and one id. */
        val scimitar = definition(SCIMITAR, SCIMITAR, hold("chaos runes", CHAOS), hold("fire runes", FIRE))

        /** Tradeable when empty, with an untradeable id when charged. */
        val dagger = definition(DAGGER, AMULET, hold("chaos runes", CHAOS))

        /** Holds items that do not stack. */
        val longsword = definition(LONGSWORD, LONGSWORD, hold("lobsters", LOBSTER))

        /** Untradeable. */
        val staff = definition(BONE_STAFF, BONE_STAFF, hold("chaos runes", CHAOS))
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

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinition.loadAll(listOf(scimitar, dagger, staff, longsword))
        `when`(fixtureWorld.economy).thenReturn(economy)
        `when`(economy.getPrice(anyInt())).thenAnswer {
            mapOf(PLATEBODY to 38_400L, FULL_HELM to 20_000L, DAGGER to 17_000L, SCIMITAR to 15_000L,
                  LOBSTER to 150L, CHAOS to 90L, FIRE to 4L)[it.getArgument<Int>(0)] ?: 0L
        }
        `when`(fixtureWorld.items).thenReturn(groundItems)
        `when`(groundItems.register(any())).thenAnswer { dropped.add(it.getArgument(0)) }
        bot = player()
        equipment = Equipment(bot)
        `when`(bot.equipment).thenReturn(equipment)
        DeathHookHandler.defaultPlayerHook = null
        ButtonScripts.loadScript("engine.combat.death.PlayerDeath")
    }

    @AfterEach
    fun tearDown() {
        ChargedWeaponDefinition.loadAll(emptyList())
        DeathHookHandler.defaultPlayerHook = originalHook
        `when`(fixtureWorld.economy).thenReturn(originalEconomy)
        `when`(fixtureWorld.items).thenReturn(originalItems)
        DropPartyOption.chest.items.clear()
    }

    private fun player(): Bot {
        val player = InventoryProductionFixtures.bot()
        `when`(player.rights).thenReturn(PlayerRights.PLAYER)
        `when`(player.position).thenReturn(Position(3100, 3600))
        return player
    }

    /** A weapon with 100 of each kind of item that it holds. */
    private fun charged(definition: ChargedWeaponDefinition): Item =
        definition.holds().fold(Item(definition.emptyId())) { weapon, hold ->
            ChargedWeapons.load(weapon, hold.items().first(), 100).weapon
        }

    private fun uncharged(definition: ChargedWeaponDefinition) = ChargedWeapons.unload(charged(definition)).weapon

    private fun messages(player: Player): List<Any?> = mockingDetails(player).invocations
        .filter { it.method.name == "sendMessage" }
        .map { it.arguments[0] }

    private fun refusedForCharges(player: Player) =
        assertTrue(ChargedWeapons.UNCHARGE_FIRST in messages(player), "${messages(player)}")

    private fun carry(vararg items: Item) = InventoryProductionFixtures.inventory(bot, *items)

    private fun wear(vararg ids: Int) = ids.forEach { Item(it).let { item -> equipment.set(item.equipDef.index, item) } }

    private fun die(killer: Player? = null) {
        // These tests are about deaths that drop to the floor, as those of bots do.
        `when`(bot.isBot).thenReturn(true)
        DeathHookHandler.defaultPlayerHook!!.invoke(DeathHookReceiver(bot, killer, DeathStage.DEATH))
    }

    @Test
    fun aGraveHoldsALostChargedWeaponInPieces() {
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.dynamicMap).thenReturn(null)
        `when`(bot.skullIcon).thenReturn(SkullIcon.WHITE)
        carry(charged(scimitar))
        DeathHookHandler.defaultPlayerHook!!.invoke(DeathHookReceiver(bot, null, DeathStage.DEATH))
        val grave = PlayerGraves.read(bot)!!.items
        assertTrue(grave.none { ChargedWeapons.isCharged(it) })
        assertEquals(mapOf(SCIMITAR to 1, CHAOS to 100, FIRE to 100), grave.associate { it.id to it.amount })
        assertTrue(dropped().isEmpty())
    }

    private fun dropped() = dropped.filter { it.id != BONES }.map { it.id to it.amount }

    private fun trade(item: Item): OfferTradeInterface {
        val other = player()
        `when`(bot.username).thenReturn("seller")
        `when`(other.username).thenReturn("buyer")
        val offer = OfferTradeInterface(other)
        val otherOffer = OfferTradeInterface(bot)
        `when`(other.overlays.player.overlays.getOverlay(OfferTradeInterface::class.java)).thenReturn(otherOffer)
        carry(item)
        offer.add(bot, 0, 1)
        return offer
    }

    @Test
    fun tradeRefusesAChargedWeapon() {
        val offer = trade(charged(scimitar))
        assertEquals(0, offer.items.size())
        assertEquals(1, bot.inventory.size())
        refusedForCharges(bot)
    }

    @Test
    fun tradeGivesAnUntradeableChargedWeaponItsUsualMessage() {
        val offer = trade(charged(staff))
        assertEquals(0, offer.items.size())
        assertEquals(listOf("This item cannot be traded."), messages(bot))
    }

    @Test
    fun unchargingHelpsGoesByTheStoredEmptyWeapon() {
        val tradeable = charged(dagger)
        val untradeable = charged(staff)
        ChargedWeaponDefinition.loadAll(emptyList())
        assertTrue(ChargedWeapons.unchargingHelps(tradeable))
        assertFalse(ChargedWeapons.unchargingHelps(untradeable))
        assertFalse(ChargedWeapons.unchargingHelps(Item(SCIMITAR)))
    }

    @Test
    fun tradeTakesTheUnchargedWeapon() {
        val offer = trade(uncharged(scimitar))
        assertEquals(1, offer.items.computeAmountForId(SCIMITAR))
        assertEquals(0, bot.inventory.size())
    }

    private fun duel(): DuelArena.Duel {
        val players = listOf(bot, player())
        players.forEach {
            `when`(it.position).thenReturn(Position(3367, 3275))
            `when`(it.isAlive).thenReturn(true)
            `when`(it.username).thenReturn("duellist")
            `when`(it.overlays.player.overlays.getOverlay(DuelArena.DuelInterface::class.java)).thenReturn(null)
        }
        return DuelArena.Duel(players[0], players[1])
    }

    @Test
    fun stakeRefusesAChargedWeapon() {
        carry(charged(scimitar))
        assertFalse(duel().stake(bot, 0, SCIMITAR, 1))
        assertEquals(1, bot.inventory.size())
        refusedForCharges(bot)
    }

    @Test
    fun stakeDoesNotAskToUnchargeAnUntradeableWeapon() {
        carry(charged(staff))
        assertFalse(duel().stake(bot, 0, BONE_STAFF, 1))
        assertEquals(1, bot.inventory.size())
        assertTrue(messages(bot).isEmpty())
    }

    @Test
    fun stakeTakesTheUnchargedWeapon() {
        carry(uncharged(scimitar))
        assertTrue(duel().stake(bot, 0, SCIMITAR, 1))
        assertEquals(0, bot.inventory.size())
    }

    private fun shop() = Shop(fixtureWorld, "Swords", RestockPolicy.DEFAULT, BuyPolicy.ALL, Currency.COINS)

    @Test
    fun shopRefusesToBuyOrValueAChargedWeapon() {
        carry(charged(scimitar))
        val shop = shop()
        shop.sendSellValue(bot, 0)
        assertFalse(shop.sell(bot, 0, 1))
        assertEquals(listOf(ChargedWeapons.UNCHARGE_FIRST, ChargedWeapons.UNCHARGE_FIRST), messages(bot))
        assertEquals(1, bot.inventory.size())
    }

    @Test
    fun shopGivesAnUntradeableChargedWeaponItsUsualMessage() {
        carry(charged(staff))
        val shop = shop()
        shop.sendSellValue(bot, 0)
        assertFalse(shop.sell(bot, 0, 1))
        assertEquals(List(2) { "You cannot sell that item here." }, messages(bot))
        assertEquals(1, bot.inventory.size())
    }

    @Test
    fun shopBuysTheUnchargedWeapon() {
        carry(uncharged(scimitar))
        assertTrue(shop().sell(bot, 0, 1))
        assertEquals(0, bot.inventory.computeAmountForId(SCIMITAR))
    }

    private fun atPartyChest() {
        `when`(bot.overlays.has(DropPartyInterface::class.java)).thenReturn(true)
    }

    /** Clicks "Deposit 1" on the first inventory slot, through the handler of the party chest. */
    private fun offerToTheChest(id: Int) {
        `when`(bot.overlays.player.overlays.has(DropPartyInterface::class.java)).thenReturn(true)
        ButtonScripts.loadScript("game.content.partyRoom.dropParty.DropPartyHandler")
            .post(WidgetItemFirstClickEvent(bot, 0, 5064, id))
    }

    @Test
    fun partyRoomRefusesAChargedWeaponWhenItIsOffered() {
        atPartyChest()
        carry(charged(scimitar))
        offerToTheChest(SCIMITAR)
        with(DropPartyOption) { assertEquals(0, bot.depositItems.size()) }
        assertEquals(1, bot.inventory.size())
        assertEquals(listOf(ChargedWeapons.UNCHARGE_FIRST), messages(bot))
    }

    @Test
    fun partyRoomGivesAnUntradeableChargedWeaponItsUsualMessage() {
        atPartyChest()
        carry(charged(staff))
        offerToTheChest(BONE_STAFF)
        with(DropPartyOption) { assertEquals(0, bot.depositItems.size()) }
        assertEquals(listOf("The selected items cannot be deposited into the party chest."), messages(bot))
    }

    @Test
    fun partyRoomRefusesAChargedWeaponWhenTheDepositIsConfirmed() {
        atPartyChest()
        with(DropPartyOption) { bot.depositItems.add(charged(scimitar)) }
        assertFalse(DropPartyOption.confirmDeposit(bot))
        assertEquals(0, DropPartyOption.chest.items.size())
        with(DropPartyOption) { assertEquals(1, bot.depositItems.size()) }
        refusedForCharges(bot)
    }

    @Test
    fun partyRoomTakesTheUnchargedWeapon() {
        atPartyChest()
        carry(uncharged(scimitar))
        assertTrue(DropPartyOption.stageDeposit(bot, SCIMITAR, 0, 1))
        assertTrue(DropPartyOption.confirmDeposit(bot))
        assertEquals(1, DropPartyOption.chest.items.computeAmountForId(SCIMITAR))
    }

    @Test
    fun aLostChargedWeaponFallsApartForTheKiller() {
        val killer = player()
        carry(charged(scimitar))
        wear(PLATEBODY, FULL_HELM)
        `when`(economy.getPrice(LOBSTER)).thenReturn(16_000L)
        carry(Item(LOBSTER))
        die(killer)
        assertEquals(listOf(SCIMITAR to 1, CHAOS to 100, FIRE to 100), dropped())
        assertTrue(dropped.all { it.view.isViewableFor(killer) && !it.view.isViewableFor(bot) })
        assertTrue(dropped.none { it.isCharged })
        val recovery = with(DeathHookHandler) { bot.deathItems }
        assertEquals(dropped.filter { it.id != BONES }.toSet(), recovery)
        assertEquals(0, bot.inventory.computeAmountForId(SCIMITAR))
    }

    @Test
    fun itemsInsideThatDoNotStackLieThereOneByOne() {
        `when`(bot.skullIcon).thenReturn(SkullIcon.WHITE)
        carry(ChargedWeapons.load(Item(LONGSWORD), LOBSTER, 3).weapon)
        die(player())
        assertEquals(listOf(LONGSWORD to 1, LOBSTER to 1, LOBSTER to 1, LOBSTER to 1), dropped())
        assertEquals(dropped.filter { it.id != BONES }.toSet(), with(DeathHookHandler) { bot.deathItems })
    }

    @Test
    fun aProtectedChargedWeaponStaysWithAllCharges() {
        val weapon = charged(scimitar)
        carry(weapon)
        die(player())
        assertSame(weapon, bot.inventory.single { it != null })
        assertEquals(100, ChargedWeapons.chargesLeft(weapon))
        assertTrue(dropped().isEmpty())
    }

    @Test
    fun aWeaponWithAnUntradeableChargedIdIsLostLikeTheEmptyOne() {
        carry(charged(dagger))
        wear(PLATEBODY, FULL_HELM)
        `when`(economy.getPrice(LOBSTER)).thenReturn(18_000L)
        carry(Item(LOBSTER))
        die(player())
        assertEquals(listOf(DAGGER to 1, CHAOS to 100), dropped())
        assertEquals(0, bot.inventory.computeAmountForId(AMULET))
    }

    @Test
    fun aWeaponWithAnUntradeableChargedIdIsProtectedByTheValueOfTheEmptyOne() {
        val weapon = charged(dagger)
        carry(weapon)
        die(player())
        assertSame(weapon, bot.inventory.single { it != null })
        assertTrue(dropped().isEmpty())
    }

    @Test
    fun anUntradeableChargedWeaponStaysWithItsOwner() {
        val weapon = charged(staff)
        `when`(bot.skullIcon).thenReturn(SkullIcon.WHITE)
        carry(weapon)
        die(player())
        assertSame(weapon, bot.inventory.single { it != null })
        assertEquals(100, ChargedWeapons.chargesLeft(weapon))
        assertTrue(dropped().isEmpty())
    }

    @Test
    fun theUnchargedWeaponIsDroppedForTheKillerAsItIs() {
        `when`(bot.skullIcon).thenReturn(SkullIcon.WHITE)
        carry(uncharged(scimitar), uncharged(dagger), uncharged(staff))
        die(player())
        assertEquals(listOf(DAGGER to 1, SCIMITAR to 1), dropped())
        assertEquals(1, bot.inventory.computeAmountForId(BONE_STAFF))
    }

    @Test
    fun aKeptChargedWeaponWithNoRoomWaitsAtTheRespawnPointForItsOwnerOnly() {
        carry(*Array(28) { Item(BONE_STAFF) })
        bot.bank.addFillers(bot.bank.computeRemainingSize())
        val weapon = charged(scimitar)
        equipment.set(Equipment.WEAPON, weapon)
        die(player())
        val ground = dropped.single { it.id == SCIMITAR }
        assertTrue(ground.isCharged)
        assertTrue(ground.view.isViewableFor(bot))
        assertEquals(100, ChargedWeapons.chargesLeft(ground.toItem()))
    }

    @Test
    fun thePreviewCountsTheItemsInside() {
        carry(charged(scimitar), charged(staff))
        `when`(bot.skullIcon).thenReturn(SkullIcon.WHITE)
        val preview = ItemsKeptOnDeath.preview(bot, false)
        assertEquals(listOf(BONE_STAFF), preview.untradeable.map { it.id })
        assertEquals(listOf(SCIMITAR to 1, CHAOS to 100, FIRE to 100), preview.lost.map { it.id to it.amount })
        val lines = ItemsKeptOnDeath.lines(preview, "a player") { economy.getPrice(it.id) * it.amount }
        assertTrue("Value at risk: 24,400 gp" in lines, "$lines")
    }

    @Test
    fun aChargedWeaponWithAnUntradeableChargedIdCanBeLost() {
        assertTrue(PlayerDeathItems.canBeLost(charged(dagger)))
        assertFalse(PlayerDeathItems.canBeLost(charged(staff)))
    }

    /** Puts [item] on the ground for the bot and runs the expiration task for [ticks]. */
    private fun onTheGround(item: Item, ticks: Int): Pair<GroundItemList, GroundItem> {
        val list = GroundItemList(fixtureWorld)
        val task = ArgumentCaptor.forClass(Task::class.java)
        list.startExpirationTask()
        verify(fixtureWorld, atLeastOnce()).schedule(task.capture())
        val ground = GroundItem(ctx, item, Position(3200, 3200), ChunkUpdatableView.localView(bot))
        assertTrue(list.register(ground))
        val execute = task.value.javaClass.getDeclaredMethod("execute").apply { isAccessible = true }
        repeat(ticks) { execute.invoke(task.value) }
        return list to ground
    }

    @Test
    fun aChargedWeaponOnTheGroundIsOnlyEverSeenByItsOwner() {
        val other = player()
        for (definition in listOf(scimitar, dagger, staff)) {
            val (list, ground) = onTheGround(charged(definition), 399)
            assertEquals(1, list.size())
            assertFalse(ground.isGlobal)
            assertFalse(ground.view.isViewableFor(other))
            assertTrue(ground.view.isViewableFor(bot))
            assertEquals(1, ground.remainingLifetimeTicks)
        }
        val (list, _) = onTheGround(charged(scimitar), 400)
        assertEquals(0, list.size())
    }

    @Test
    fun theUnchargedWeaponOnTheGroundBecomesPublic() {
        val (list, ground) = onTheGround(uncharged(scimitar), 100)
        assertTrue(ground.isGlobal)
        assertTrue(ground.view.isViewableFor(player()))
        assertEquals(1, list.size())
    }

    private fun alch(item: Item) {
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(bot.skill(SKILL_MAGIC).level).thenReturn(99)
        carry(item, Item(561, 10), Item(FIRE, 50))
        AlchemyAction(bot, AlchemyType.HIGH, 0, bot.inventory[0]!!).execute()
    }

    /** Runs [block] while the scimitar is worth something: the fixture items are worth nothing, so none alches. */
    private fun withAValuableScimitar(block: () -> Unit) {
        val value = ItemDefinition::class.java.getDeclaredField("value").apply { isAccessible = true }
        val definition = ItemDefinition.ALL.retrieve(SCIMITAR)
        val original = value.getInt(definition)
        value.setInt(definition, 25_600)
        try {
            block()
        } finally {
            value.setInt(definition, original)
        }
    }

    @Test
    fun alchemyRefusesAChargedWeaponAndTakesNoRunes() = withAValuableScimitar {
        val weapon = charged(scimitar)
        // A bot pays for its spells in every mode of the world.
        `when`(bot.isBot).thenReturn(true)
        alch(weapon)
        assertSame(weapon, bot.inventory[0])
        assertEquals(10, bot.inventory.computeAmountForId(561))
        assertEquals(50, bot.inventory.computeAmountForId(FIRE))
        refusedForCharges(bot)
    }

    @Test
    fun alchemyGivesAChargedWeaponThatCanNotBeAlchedItsUsualMessage() {
        val weapon = charged(staff)
        alch(weapon)
        assertSame(weapon, bot.inventory[0])
        assertEquals(10, bot.inventory.computeAmountForId(561))
        assertEquals(listOf("You cannot use alchemy on that item."), messages(bot))
    }

    @Test
    fun alchemyTakesTheUnchargedWeapon() = withAValuableScimitar {
        alch(uncharged(scimitar))
        assertEquals(0, bot.inventory.computeAmountForId(SCIMITAR), "${messages(bot)}")
        assertTrue(bot.inventory.computeAmountForId(995) > 0)
    }
}

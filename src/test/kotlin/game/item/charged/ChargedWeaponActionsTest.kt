package game.item.charged

import api.bot.script.InventoryProductionFixtures
import api.event.Matcher
import api.item.charge.ChargedWeapons
import api.predef.scriptListeners
import api.predef.scriptMatchers
import api.predef.world
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableSet
import com.google.common.collect.Multimap
import engine.ButtonScripts
import io.luna.game.event.Event
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.DropItemEvent
import io.luna.game.event.impl.ItemClickEvent.ItemFourthClickEvent
import io.luna.game.event.impl.ItemClickEvent.ItemThirdClickEvent
import io.luna.game.event.impl.UseItemEvent.ItemOnItemEvent
import io.luna.game.model.def.ChargedWeaponDefinition
import io.luna.game.model.def.ChargedWeaponDefinition.Hold
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DestroyItemDialogue
import io.luna.game.model.mob.dialogue.DialogueQueue
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.mob.dialogue.OptionDialogue
import io.luna.game.model.mob.overlay.AbstractOverlay
import io.luna.game.model.mob.overlay.NumberInput
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers
import org.mockito.Mockito.`when`
import org.mockito.Mockito.any
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import java.util.OptionalInt

/**
 * Charges, checks, uncharges and drops weapons through the registered item handlers and the drop script, with
 * definitions of the test's own.
 *
 * @author cbartram
 */
class ChargedWeaponActionsTest {

    private companion object {
        const val BONE_STAFF = 7958
        const val STAFF_EMPTY = 1381
        const val STAFF_CHARGED = 1383
        const val FEATHER = 314
        const val BRONZE_DART = 806
        const val IRON_DART = 807
        const val CHAOS = 562
        const val FILLER = 590

        lateinit var drops: ButtonScripts.LoadedScript

        @BeforeAll
        @JvmStatic
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            drops = ButtonScripts.loadScript("engine.widget.DropItem")
            // The text pages, the question with two options and the destroy dialogue.
            for (id in listOf(356, 359, 363, 368, 374, 14443, 14170)) {
                if (WidgetDefinition.ALL.get(id).isEmpty) {
                    val definition = mock(WidgetDefinition::class.java)
                    `when`(definition.id()).thenReturn(id)
                    WidgetDefinition.ALL.storeDefinition(definition)
                }
            }
        }

        fun hold(name: String, vararg items: Int, capacity: Int = 100) =
            Hold(name, ImmutableSet.copyOf(items.toList()), capacity, 1, 1.0)

        fun weapon(empty: Int, charged: Int, vararg holds: Hold) = ChargedWeaponDefinition(
            empty, charged, OptionalInt.of(3), OptionalInt.of(4), ImmutableList.copyOf(holds)
        )

        val boneStaff = weapon(BONE_STAFF, BONE_STAFF, hold("chaos runes", CHAOS))

        // A tradeable weapon with its own charged id and two holds.
        val staff = weapon(
            STAFF_EMPTY, STAFF_CHARGED,
            hold("feathers", FEATHER), hold("darts", BRONZE_DART, IRON_DART)
        )
    }

    private lateinit var bot: Bot
    private val messages = mutableListOf<String>()
    private val opened = mutableListOf<AbstractOverlay>()
    private var dialogues: DialogueQueue? = null
    private var firstMatcher = 0

    @BeforeEach
    fun setUp() {
        ChargedWeaponDefinition.loadAll(listOf(boneStaff, staff))
        firstMatcher = scriptMatchers.size
        ChargedWeaponActions.register(listOf(boneStaff, staff))

        bot = InventoryProductionFixtures.bot()
        doAnswer { messages += it.getArgument<Any>(0).toString(); null }.`when`(bot).sendMessage(any())
        val overlays = bot.overlays
        doAnswer { opened += it.getArgument<AbstractOverlay>(0); null }.`when`(overlays).open(any())
        `when`(bot.newDialogue()).thenAnswer { DialogueQueueBuilder(bot) }
        doAnswer { dialogues = it.getArgument(0); null }.`when`(bot).setDialogues(any())
        `when`(bot.dialogues).thenAnswer { dialogues }
        clearInvocations(world.items)
    }

    @AfterEach
    fun tearDown() {
        val added = scriptMatchers.drop(firstMatcher).toSet()
        Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
        scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
        ChargedWeaponDefinition.loadAll(emptyList())
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(matcher: Matcher<*, *>) =
        Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            .get(matcher) as Multimap<Any, EventMatcherListener<*>>

    @Suppress("UNCHECKED_CAST")
    private fun <E : Event> dispatch(event: E) {
        val matcher = Matcher.ALL.getValue(event::class) as Matcher<E, Any>
        val listeners = actions(matcher)[matcher.key(event)]
        assertFalse(listeners.isEmpty(), "No handler for $event")
        listeners.forEach { (it as EventMatcherListener<E>).apply(event) }
    }

    private fun use(used: Int, target: Int) = dispatch(
        ItemOnItemEvent(bot, bot.inventory[used]!!.id, bot.inventory[target]!!.id, used, target, 3214, 3214)
    )

    /**
     * The webweaver bow without ether has "Dismantle" where the charged one has "Check".
     */
    @Test
    fun `a weapon with another option in its place is not checked`() {
        assertTrue(ChargedWeaponActions.hasOther(listOf("null", "Wield", "Dismantle", "null", "null"), 3, "Check"))
        assertFalse(ChargedWeaponActions.hasOther(listOf("null", "Wield", "Check", "null", "Uncharge"), 3, "Check"))
        // Weapons of older caches have no text for it, but can be checked.
        assertFalse(ChargedWeaponActions.hasOther(listOf("null", "Wield", "null", "null", "null"), 3, "Check"))
        assertFalse(ChargedWeaponActions.hasOther(emptyList(), 3, "Check"))
    }

    private fun check(index: Int) =
        dispatch(ItemThirdClickEvent(bot, bot.inventory[index]!!.id, index, 3214))

    private fun uncharge(index: Int) =
        dispatch(ItemFourthClickEvent(bot, bot.inventory[index]!!.id, index, 3214))

    private fun drop(index: Int) = drops.post(DropItemEvent(bot, bot.inventory[index]!!.id, 3214, index))

    private fun give(index: Int, item: Item) {
        bot.inventory[index] = item
    }

    private fun charged(empty: Int, vararg items: Pair<Int, Int>): Item {
        var weapon = Item(empty)
        for ((id, amount) in items) weapon = ChargedWeapons.load(weapon, id, amount).weapon
        return weapon
    }

    private fun amountPrompt() = opened.last() as NumberInput

    private fun answer(value: Int) = amountPrompt().input(bot, value)

    private fun inside(index: Int) =
        ChargedWeapons.contents(bot.inventory[index]).associate { it.id to it.amount }

    /** How many of the item [id] there are, loose or inside a weapon, in the inventory and the bank. */
    private fun total(id: Int): Long {
        val items = (0 until bot.inventory.capacity()).mapNotNull { bot.inventory[it] } +
                (0 until bot.bank.capacity()).mapNotNull { bot.bank[it] }
        return items.sumOf { item ->
            val loose = if (item.id == id) item.amount.toLong() else 0L
            loose + ChargedWeapons.contents(item).filter { it.id == id }.sumOf { it.amount.toLong() }
        }
    }

    private fun bank(index: Int, amount: Int = Int.MAX_VALUE) {
        val item = bot.inventory[index]!!
        if (item is DynamicItem || amount >= item.amount) {
            bot.inventory[index] = null
            assertTrue(bot.bank.add(item))
        } else {
            bot.inventory[index] = item.addAmount(-amount)
            assertTrue(bot.bank.add(Item(item.id, amount)))
        }
    }

    private fun move(from: Int, to: Int) {
        val item = bot.inventory[from]
        bot.inventory[from] = bot.inventory[to]
        bot.inventory[to] = item
    }

    /** Clicks through the text page of the uncharge question and returns its options. */
    private fun question(): OptionDialogue {
        dialogues!!.advance()
        return opened.last() as OptionDialogue
    }

    private fun assertNeverDropped() {
        verify(world.items, never()).register(ArgumentMatchers.any(GroundItem::class.java))
        assertTrue(opened.none { it is DestroyItemDialogue })
    }

    @Test
    fun `runes used on the weapon ask for an amount`() {
        give(0, Item(BONE_STAFF))
        give(5, Item(CHAOS, 50))
        use(5, 0)
        answer(30)
        assertEquals(mapOf(CHAOS to 30), inside(0))
        assertEquals(Item(CHAOS, 20), bot.inventory[5])
        assertTrue(messages.last().endsWith("now has 30 charges."))
    }

    @Test
    fun `the weapon used on the runes does the same`() {
        give(0, Item(BONE_STAFF))
        give(5, Item(CHAOS, 50))
        use(0, 5)
        answer(30)
        assertEquals(mapOf(CHAOS to 30), inside(0))
        assertEquals(Item(CHAOS, 20), bot.inventory[5])
    }

    @Test
    fun `a single item loads right away`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 1))
        use(1, 0)
        assertTrue(opened.isEmpty())
        assertEquals(mapOf(CHAOS to 1), inside(0))
        assertNull(bot.inventory[1])
        assertTrue(messages.last().endsWith("now has 1 charge."))
    }

    @Test
    fun `a charge is cut to the capacity`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 250))
        use(1, 0)
        answer(Int.MAX_VALUE)
        assertEquals(mapOf(CHAOS to 100), inside(0))
        assertEquals(Item(CHAOS, 150), bot.inventory[1])
    }

    @Test
    fun `more than the player has loads all of it`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 7))
        use(1, 0)
        answer(1000)
        assertEquals(mapOf(CHAOS to 7), inside(0))
        assertNull(bot.inventory[1])
    }

    @Test
    fun `an amount of zero changes nothing`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 7))
        use(1, 0)
        answer(0)
        assertEquals(Item(BONE_STAFF), bot.inventory[0])
        assertEquals(Item(CHAOS, 7), bot.inventory[1])
    }

    @Test
    fun `another kind of item for the same purpose is refused`() {
        val weapon = charged(STAFF_EMPTY, BRONZE_DART to 5)
        give(0, weapon)
        give(1, Item(IRON_DART, 5))
        use(1, 0)
        assertTrue(opened.isEmpty())
        assertSame(weapon, bot.inventory[0])
        assertEquals(Item(IRON_DART, 5), bot.inventory[1])
        assertTrue(messages.single().contains("already holds bronze darts."), messages.single())
    }

    @Test
    fun `a full weapon is refused`() {
        val weapon = charged(BONE_STAFF, CHAOS to 100)
        give(0, weapon)
        give(1, Item(CHAOS, 5))
        use(1, 0)
        assertTrue(opened.isEmpty())
        assertSame(weapon, bot.inventory[0])
        assertEquals(Item(CHAOS, 5), bot.inventory[1])
        assertTrue(messages.single().endsWith("can not hold any more chaos runes."), messages.single())
    }

    @Test
    fun `a charged weapon takes more`() {
        give(0, charged(STAFF_EMPTY, FEATHER to 5))
        give(1, Item(BRONZE_DART, 8))
        use(1, 0)
        answer(8)
        assertEquals(mapOf(FEATHER to 5, BRONZE_DART to 8), inside(0))
        assertEquals(STAFF_CHARGED, bot.inventory[0]!!.id)
        assertTrue(messages.last().endsWith("now has 5 charges."))
    }

    @Test
    fun `the weapon and the items can move while the amount is asked`() {
        for (weapon in listOf(Item(BONE_STAFF), charged(BONE_STAFF, CHAOS to 10))) {
            bot.inventory.clear()
            give(0, weapon)
            give(1, Item(CHAOS, 50))
            val before = total(CHAOS)
            use(1, 0)
            move(0, 10)
            move(1, 0)
            answer(20)
            assertTrue(ChargedWeapons.isCharged(bot.inventory[10]))
            assertEquals(Item(CHAOS, 30), bot.inventory[0])
            assertEquals(before, total(CHAOS))
        }
    }

    @Test
    fun `nothing is loaded into a banked weapon`() {
        for (weapon in listOf(Item(BONE_STAFF), charged(BONE_STAFF, CHAOS to 10))) {
            bot.inventory.clear()
            bot.bank.clear()
            give(0, weapon)
            give(1, Item(CHAOS, 50))
            val before = total(CHAOS)
            use(1, 0)
            bank(0)
            answer(20)
            assertNull(bot.inventory[0])
            assertEquals(Item(CHAOS, 50), bot.inventory[1])
            assertEquals(before, total(CHAOS))
        }
    }

    @Test
    fun `only the same charged weapon is loaded`() {
        give(0, charged(BONE_STAFF, CHAOS to 10))
        give(1, Item(CHAOS, 50))
        use(1, 0)
        bank(0)
        val other = charged(BONE_STAFF, CHAOS to 10)
        give(0, other)
        answer(20)
        assertSame(other, bot.inventory[0])
        assertEquals(mapOf(CHAOS to 10), inside(0))
        assertEquals(Item(CHAOS, 50), bot.inventory[1])
    }

    @Test
    fun `banked items are not loaded and the rest is`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 50))
        use(1, 0)
        bank(1, 45)
        answer(20)
        assertEquals(mapOf(CHAOS to 5), inside(0))
        assertEquals(50L, total(CHAOS))

        bot.inventory.clear()
        bot.bank.clear()
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 50))
        use(1, 0)
        bank(1)
        answer(20)
        assertEquals(Item(BONE_STAFF), bot.inventory[0])
        assertEquals(50L, total(CHAOS))
        assertEquals("You no longer have any chaos runes to load.", messages.last())
    }

    @Test
    fun `nothing is loaded after the weapon or the items are dropped`() {
        `when`(world.items.register(ArgumentMatchers.any(GroundItem::class.java))).thenReturn(true)
        give(0, Item(STAFF_EMPTY))
        give(1, Item(FEATHER, 50))
        use(1, 0)
        drop(0)
        answer(20)
        assertNull(bot.inventory[0])
        assertEquals(Item(FEATHER, 50), bot.inventory[1])

        give(0, Item(STAFF_EMPTY))
        use(1, 0)
        drop(1)
        answer(20)
        assertEquals(Item(STAFF_EMPTY), bot.inventory[0])
        assertNull(bot.inventory[1])
        verify(world.items, times(2)).register(ArgumentMatchers.any(GroundItem::class.java))
    }

    @Test
    fun `dropping a charged weapon while the amount is asked neither drops nor doubles anything`() {
        for (uncharges in listOf(true, false)) {
            bot.inventory.clear()
            give(0, charged(BONE_STAFF, CHAOS to 10))
            give(1, Item(CHAOS, 50))
            use(1, 0)
            val prompt = amountPrompt()
            drop(0)
            val question = question()
            if (uncharges) question.first(bot) else question.second(bot)
            prompt.input(bot, 20)
            assertEquals(if (uncharges) emptyMap() else mapOf(CHAOS to 30), inside(0))
            assertEquals(if (uncharges) 60 else 30, bot.inventory.computeAmountForId(CHAOS))
            assertEquals(60L, total(CHAOS))
        }
        assertNeverDropped()
    }

    @Test
    fun `answering twice loads once`() {
        give(0, Item(BONE_STAFF))
        give(1, Item(CHAOS, 50))
        use(1, 0)
        val prompt = amountPrompt()
        prompt.input(bot, 10)
        prompt.input(bot, 10)
        assertEquals(mapOf(CHAOS to 10), inside(0))
        assertEquals(Item(CHAOS, 40), bot.inventory[1])
    }

    @Test
    fun `check says what is inside and how many charges that makes`() {
        give(0, charged(STAFF_EMPTY, FEATHER to 12, IRON_DART to 9))
        check(0)
        val message = messages.single()
        assertTrue(message.contains("12 x ") && message.contains("9 x "), message)
        assertTrue(message.endsWith("It has 9 charges."), message)
    }

    @Test
    fun `an empty weapon answers check and uncharge`() {
        give(0, Item(STAFF_EMPTY))
        check(0)
        uncharge(0)
        assertEquals(2, messages.size)
        assertTrue(messages.all { it.endsWith("is empty.") })
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `uncharge asks first and then gives everything back`() {
        give(3, charged(STAFF_EMPTY, FEATHER to 12, IRON_DART to 9))
        give(4, Item(FEATHER, 1))
        uncharge(3)
        assertTrue(ChargedWeapons.isCharged(bot.inventory[3]))
        question().first(bot)
        assertEquals(Item(STAFF_EMPTY), bot.inventory[3])
        assertFalse(bot.inventory[3] is DynamicItem)
        assertEquals(13, bot.inventory.computeAmountForId(FEATHER))
        assertEquals(9, bot.inventory.computeAmountForId(IRON_DART))
    }

    @Test
    fun `uncharge with a full inventory changes nothing`() {
        val weapon = charged(STAFF_EMPTY, FEATHER to 12, IRON_DART to 9)
        give(0, weapon)
        // One slot is free and two are needed.
        for (index in 1 until bot.inventory.capacity() - 1) give(index, Item(FILLER))
        uncharge(0)
        question().first(bot)
        assertSame(weapon, bot.inventory[0])
        assertEquals(0, bot.inventory.computeAmountForId(FEATHER))
        assertEquals(0, bot.inventory.computeAmountForId(IRON_DART))
        assertTrue(messages.single().contains("enough room"))
    }

    @Test
    fun `uncharge that would pass the largest stack changes nothing`() {
        val weapon = charged(BONE_STAFF, CHAOS to 10)
        give(0, weapon)
        give(1, Item(CHAOS, Int.MAX_VALUE - 9))
        uncharge(0)
        question().first(bot)
        assertSame(weapon, bot.inventory[0])
        assertEquals(mapOf(CHAOS to 10), inside(0))
        assertEquals(Item(CHAOS, Int.MAX_VALUE - 9), bot.inventory[1])
    }

    @Test
    fun `an answer to the uncharge question follows the weapon`() {
        give(0, charged(BONE_STAFF, CHAOS to 10))
        uncharge(0)
        val moved = question()
        move(0, 7)
        moved.first(bot)
        assertEquals(Item(BONE_STAFF), bot.inventory[7])
        assertEquals(10L, total(CHAOS))

        bot.inventory.clear()
        give(0, charged(BONE_STAFF, CHAOS to 10))
        uncharge(0)
        val banked = question()
        bank(0)
        banked.first(bot)
        assertEquals(0, bot.inventory.computeAmountForId(CHAOS))
        assertEquals(10L, total(CHAOS))
    }

    @Test
    fun `dropping a charged weapon asks and keeps it on no`() {
        for (empty in listOf(BONE_STAFF, STAFF_EMPTY)) {
            val item = if (empty == BONE_STAFF) CHAOS else FEATHER
            val weapon = charged(empty, item to 10)
            give(0, weapon)
            drop(0)
            question().second(bot)
            assertSame(weapon, bot.inventory[0])
            assertEquals(mapOf(item to 10), inside(0))
        }
        assertNeverDropped()
    }

    @Test
    fun `dropping a charged weapon uncharges it on yes`() {
        give(0, charged(BONE_STAFF, CHAOS to 10))
        drop(0)
        question().first(bot)
        assertEquals(Item(BONE_STAFF), bot.inventory[0])
        assertEquals(10, bot.inventory.computeAmountForId(CHAOS))
        assertNeverDropped()
    }

    @Test
    fun `a charged weapon without a definition is not dropped`() {
        give(0, charged(BONE_STAFF, CHAOS to 10))
        ChargedWeaponDefinition.loadAll(emptyList())
        drop(0)
        question().first(bot)
        assertEquals(10, bot.inventory.computeAmountForId(CHAOS))
        assertNeverDropped()
    }

    @Test
    fun `an event bot does not delete a charged weapon`() {
        `when`(bot.isEventBot).thenReturn(true)
        val weapon = charged(BONE_STAFF, CHAOS to 10)
        give(0, weapon)
        drop(0)
        assertSame(weapon, bot.inventory[0])
    }

    @Test
    fun `dropping an empty weapon works as before`() {
        give(0, Item(BONE_STAFF))
        drop(0)
        assertTrue(opened.single() is DestroyItemDialogue)

        `when`(world.items.register(ArgumentMatchers.any(GroundItem::class.java))).thenReturn(true)
        give(1, Item(STAFF_EMPTY))
        drop(1)
        assertNull(bot.inventory[1])
        verify(world.items).register(ArgumentMatchers.any(GroundItem::class.java))
    }
}

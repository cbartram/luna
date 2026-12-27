package engine.exchange

import api.bot.webwalk.TestCache
import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.ImmutableList
import com.google.common.collect.Multimap
import engine.bank.Banking
import engine.bot.coordinator.skill.ScriptFixtures
import game.obj.crossings.ImportedObjects
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.NpcDefinitionDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.event.Event
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.NpcClickEvent.NpcFirstClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcSecondClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcThirdClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectFirstClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectThirdClickEvent
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import kotlin.reflect.KClass

/**
 * Checks the clicks that lead to the Grand Exchange: that the clerks and their booth answer them, and that the options
 * in the installed cache are all there or all missing.
 *
 * @author cbartram
 */
class ExchangeClicksTest {

    /**
     * Loads the script of the clerks, runs [check] while its handlers are registered, and removes them again.
     */
    private fun withClerks(check: (added: Set<EventMatcherListener<*>>) -> Unit) {
        ScriptFixtures.initialize()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            Class.forName("game.npc.spawn.varrock.GrandExchangeClerks")
                .getConstructor(Array<String>::class.java).newInstance(emptyArray<String>() as Any)
            check(scriptMatchers.drop(firstMatcher).toSet())
        } finally {
            val added = scriptMatchers.drop(firstMatcher).toSet()
            Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
            scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            scriptListeners.subList(firstListener, scriptListeners.size).clear()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun actions(matcher: Matcher<*, *>) =
        Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
            .get(matcher) as Multimap<Any, EventMatcherListener<Event>>

    private fun <E : Event> click(type: KClass<E>, id: Int, added: Set<EventMatcherListener<*>>, event: E) =
        actions(Matcher.ALL.getValue(type))[id].single { it in added }.apply(event)

    @Test
    fun clerksAnswerEveryOptionWithADialogue() = withClerks { added ->
        for (old in 2148..2151) {
            val id = ImportedNpcs.npc(old)
            val npc = mock(Npc::class.java)
            `when`(npc.id).thenReturn(id)
            for (type in listOf(NpcFirstClickEvent::class, NpcSecondClickEvent::class, NpcThirdClickEvent::class)) {
                val plr = mock(Player::class.java, RETURNS_DEEP_STUBS)
                `when`(plr.username).thenReturn("alice")
                val event = when (type) {
                    NpcFirstClickEvent::class -> NpcFirstClickEvent(plr, npc)
                    NpcSecondClickEvent::class -> NpcSecondClickEvent(plr, npc)
                    else -> NpcThirdClickEvent(plr, npc)
                }
                @Suppress("UNCHECKED_CAST")
                click(type as KClass<Event>, id, added, event)
                verify(plr).newDialogue()
            }
        }
    }

    @Test
    fun theBoothOfAClerkAnswersInTheChatbox() = withClerks { added ->
        val id = ImportedObjects.number(10061)
        val booth = mock(GameObject::class.java)
        `when`(booth.id).thenReturn(id)

        val exchange = mock(Player::class.java)
        click(ObjectFirstClickEvent::class, id, added, ObjectFirstClickEvent(exchange, booth))
        verify(exchange).sendMessage(ExchangeDesk.NOT_OPEN)

        val collect = mock(Player::class.java)
        click(ObjectThirdClickEvent::class, id, added, ObjectThirdClickEvent(collect, booth))
        verify(collect).sendMessage(ExchangeDesk.NOT_OPEN)
    }

    /**
     * The 2.0 versions of the cache have none of the options. Later ones have them on the clerks and their booth, and
     * "Collect" as the third option of every banker and bank.
     */
    @Test
    fun theCacheHasAllOfTheOptionsOrNone() {
        TestCache.require377()
        val cache = Cache()
        cache.open()
        // The shared repositories of definitions may already be locked by another test.
        val objectList = ImmutableList.builder<GameObjectDefinition>()
        ObjectDefinitionDecoder().decode(cache, objectList)
        val npcList = ImmutableList.builder<NpcDefinition>()
        NpcDefinitionDecoder().decode(cache, npcList)
        cache.close()
        val objects = objectList.build()
        val npcs = npcList.build()

        fun options(actions: List<String>) = actions.map { if (it == "null") "" else it }
        val booth = options(objects[ImportedObjects.number(10061)].actions)
        val packed = "Exchange" in booth

        for (old in 2148..2151) {
            val clerk = options(npcs[ImportedNpcs.npc(old)].actions)
            assertEquals(if (packed) "Exchange" else "", clerk.getOrElse(2) { "" }, "clerk $old")
            assertEquals(if (packed) "History" else "", clerk.getOrElse(3) { "" }, "clerk $old")
        }
        assertEquals(if (packed) "Collect" else "", booth.getOrElse(2) { "" })

        // Emerald Benedict, TzHaar-Ket-Zuh, Gundai and Yusuf keep a bank without being called a banker.
        val others = listOf(2271, 2619, 902, ImportedNpcs.npc(7994)).map { npcs[it] }
        val bankers = npcs.filter { it.name.contains("Banker", ignoreCase = true) } + others
        assertTrue(bankers.size > others.size)
        for (banker in bankers) {
            val third = options(banker.actions).getOrElse(3) { "" }
            assertEquals(if (packed) "Collect" else "", third, "banker ${banker.id()}")
        }
        val banks = objects.filter { definition ->
            val named = definition.name.equals("Bank booth", ignoreCase = true) ||
                definition.name == "Grand Exchange booth" || Banking.isBankChest(definition)
            named && (definition.actions.any { it == "Open" || it == "Use" } || Banking.hasQuickOption(definition))
        }
        assertTrue(banks.size > 10)
        for (bank in banks) {
            assertEquals(if (packed) "Collect" else "", options(bank.actions).getOrElse(2) { "" }, "bank ${bank.id()}")
        }
    }
}

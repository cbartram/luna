package engine.bank

import api.event.Matcher
import api.predef.scriptListeners
import api.predef.scriptMatchers
import com.google.common.collect.Multimap
import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangeDesk
import game.content.quests.Quest
import io.luna.Luna
import io.luna.game.event.Event
import io.luna.game.event.EventListener
import io.luna.game.event.EventMatcherListener
import io.luna.game.event.impl.NpcClickEvent.NpcThirdClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectThirdClickEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import kotlin.reflect.KClass

/**
 * Checks "Collect" on bankers and bank objects, as `openBank.kts` registers it.
 *
 * @author cbartram
 */
class BankCollectClicksTest {

    private companion object {
        const val BANKER = 494
        const val GUNDAI = 902
        const val BOOTH = 2213
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(owner: Class<*>, name: String, instance: Any) =
        owner.getDeclaredField(name).apply { isAccessible = true }.get(instance) as T

    private fun actions(matcher: Matcher<*, *>) =
        field<Multimap<Any, EventMatcherListener<Event>>>(Matcher::class.java, "actions", matcher)

    /**
     * Loads `openBank.kts` with a banker, a booth and the booth of Burgh de Rott as the banks of the world, runs [check]
     * and takes all of it away again.
     */
    private fun withBankScript(check: (click: (KClass<out Event>, Int, Event) -> Unit) -> Unit) {
        ScriptFixtures.initialize()
        val npcs = field<MutableSet<Int>>(Banking::class.java, "loadBankingNpcs", Banking)
        val objects = field<MutableSet<Int>>(Banking::class.java, "loadObjects", Banking)
        val npcsBefore = npcs.toSet()
        val objectsBefore = objects.toSet()
        val firstMatcher = scriptMatchers.size
        val firstListener = scriptListeners.size
        try {
            npcs += BANKER
            objects += listOf(BOOTH, QuestBank.BURGH_DE_ROTT.objectId)
            Class.forName("engine.bank.OpenBank").getConstructor(Array<String>::class.java)
                .newInstance(emptyArray<String>() as Any)
            @Suppress("UNCHECKED_CAST")
            scriptListeners.drop(firstListener).filter { it.eventType == ServerLaunchEvent::class.java }
                .forEach { (it as EventListener<Event>).apply(ServerLaunchEvent(mock())) }
            val added = scriptMatchers.drop(firstMatcher).toSet()
            check { type, id, event -> actions(Matcher.ALL.getValue(type))[id].single { it in added }.apply(event) }
        } finally {
            val added = scriptMatchers.drop(firstMatcher).toSet()
            Matcher.ALL.values.forEach { actions(it).values().removeAll(added) }
            scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
            scriptListeners.subList(firstListener, scriptListeners.size).clear()
            npcs.retainAll(npcsBefore)
            objects.retainAll(objectsBefore)
        }
    }

    private inline fun <reified T : Any> mock(): T = mock(T::class.java)

    private fun npc(id: Int) = mock<Npc>().also { `when`(it.id).thenReturn(id) }

    private fun booth(id: Int) = mock<GameObject>().also { `when`(it.id).thenReturn(id) }

    @Test
    fun bankersAndBoothsAnswerCollect() = withBankScript { click ->
        for (id in listOf(BANKER, GUNDAI)) {
            val plr = mock<Player>()
            click(NpcThirdClickEvent::class, id, NpcThirdClickEvent(plr, npc(id)))
            verify(plr).sendMessage(ExchangeDesk.NOT_OPEN)
        }
        val plr = mock<Player>()
        click(ObjectThirdClickEvent::class, BOOTH, ObjectThirdClickEvent(plr, booth(BOOTH)))
        verify(plr).sendMessage(ExchangeDesk.NOT_OPEN)
    }

    /**
     * The quest does not exist yet, so everybody counts as done with it. The test gives it a completion of its own.
     */
    @Test
    fun theBoothOfBurghDeRottNeedsItsQuest() = withBankScript { click ->
        val quest = Quest.IN_AID_OF_THE_MYREQUE
        val completion = Quest::class.java.getDeclaredField("completion").apply { isAccessible = true }
        val before = completion.get(quest)
        val id = QuestBank.BURGH_DE_ROTT.objectId
        var done = false
        try {
            completion.set(quest, { _: Player -> done })
            mockStatic(Luna::class.java).use { luna ->
                val settings = mock(io.luna.LunaSettings::class.java, RETURNS_DEEP_STUBS)
                `when`(settings.quests().gated()).thenReturn(true)
                luna.`when`<Any> { Luna.settings() }.thenReturn(settings)

                val refused = mock<Player>()
                click(ObjectThirdClickEvent::class, id, ObjectThirdClickEvent(refused, booth(id)))
                verify(refused, never()).sendMessage(ExchangeDesk.NOT_OPEN)

                done = true
                val served = mock<Player>()
                click(ObjectThirdClickEvent::class, id, ObjectThirdClickEvent(served, booth(id)))
                verify(served).sendMessage(ExchangeDesk.NOT_OPEN)
            }
        } finally {
            completion.set(quest, before)
        }
    }
}

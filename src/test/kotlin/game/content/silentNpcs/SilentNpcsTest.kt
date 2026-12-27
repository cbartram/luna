package game.content.silentNpcs

import api.predef.*
import com.google.common.collect.ImmutableList
import engine.bot.coordinator.skill.ScriptFixtures
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.def.VarpChildDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.game.model.mob.dialogue.Expression
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

/**
 * Checks which NPCs answer with a short line, and what they say.
 *
 * @author cbartram
 */
class SilentNpcsTest {

    companion object {

        /** Ids near the end of the repository, which the cache does not use. */
        private val MAN = NpcDefinition.SIZE - 20
        private val HANDLED = NpcDefinition.SIZE - 21
        private val MULTI = NpcDefinition.SIZE - 22
    }

    private var firstMatcher = 0

    @BeforeEach
    fun setUp() {
        ScriptFixtures.initialize()
        firstMatcher = scriptMatchers.size
    }

    @AfterEach
    fun tearDown() {
        scriptMatchers.subList(firstMatcher, scriptMatchers.size).clear()
    }

    private fun definition(id: Int, name: String, vararg actions: String, stand: Int = 808,
                           shows: List<Int> = emptyList()) = NpcDefinition(id, name, "", 1, stand, -1, -1, -1, -1, 32,
        ImmutableList.copyOf(actions), false, 1, VarpChildDefinition(-1, -1, ImmutableList.copyOf(shows)))

    private fun npc(definition: NpcDefinition): Npc {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        doReturn(definition).`when`(npc).def()
        doReturn(definition.id()).`when`(npc).id
        return npc
    }

    @Test
    fun onlyTalkOptionsAreAnswered() {
        val trader = definition(MAN, "Man", "Talk-to", "Attack", "Trade")
        assertNotNull(SilentNpcs.speaker(trader, 0))
        assertNull(SilentNpcs.speaker(trader, 1))
        assertNull(SilentNpcs.speaker(trader, 2))
        assertNotNull(SilentNpcs.speaker(definition(MAN, "Cat", "Pick-up", "null", "Talk-To"), 2))
        assertNull(SilentNpcs.speaker(definition(MAN, "Man", "null"), 0))
    }

    @Test
    fun aShownNpcSpeaksForItsSpawn() {
        val child = definition(MAN, "Villager", "Talk-to")
        NpcDefinition.ALL.storeDefinition(child)
        val multi = definition(MULTI, "null", "null", shows = listOf(-1, MAN))
        assertEquals(MAN, SilentNpcs.speaker(multi, 0)?.id())
    }

    @Test
    fun aScriptDialogueIsLeftAlone() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        npc1(HANDLED) {}
        assertFalse(SilentNpcs.isSilent(player, npc(definition(HANDLED, "Man", "Talk-to")), 0))
        assertTrue(SilentNpcs.isSilent(player, npc(definition(MAN, "Man", "Talk-to")), 0))
    }

    @Test
    fun theSpawnListPutsTheMostMetFirst() {
        npc1(HANDLED) {}
        val man = definition(MAN, "Man", "Talk-to")
        val cow = definition(MULTI, "Cow", "Talk-to")
        val spawns = listOf(npc(man), npc(cow), npc(cow), npc(definition(HANDLED, "Cook", "Talk-to")))
        assertEquals(listOf(MULTI to 2, MAN to 1), SilentNpcs.silentSpawns(spawns).map { it.first.id() to it.second })
    }

    @Test
    fun theSameNpcSaysTheSameLineThatSuitsIt() {
        val man = definition(MAN, "Man", "Talk-to")
        assertEquals(SilentNpcs.line(man, false), SilentNpcs.line(man, false))
        assertEquals("Moo.", SilentNpcs.line(definition(MAN, "Cow", "Talk-to"), false))
        assertEquals("Meow.", SilentNpcs.line(definition(MAN, "Witch's cat", "Talk-to"), false))
        assertTrue(SilentNpcs.line(definition(MAN, "Ghost Guard", "Talk-to"), false).startsWith("Woooo"))
        assertFalse(SilentNpcs.line(definition(MAN, "Ghost Guard", "Talk-to"), true).startsWith("Woooo"))
        assertTrue(SilentNpcs.line(definition(MAN, "Border Guard", "Talk-to"), false) in
                listOf("Move along, please.", "Stay out of trouble.", "I can't chat while I'm on duty."))
    }

    @Test
    fun onlyPeopleMoveTheirMouth() {
        assertEquals(Expression.DEFAULT.ids[0], SilentNpcs.animation(definition(MAN, "Man", "Talk-to")))
        assertEquals(-1, SilentNpcs.animation(definition(MAN, "Cow", "Talk-to", stand = 2162)))
    }

    @Test
    fun anUnnamedNpcGetsNoNameOnItsLine() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
        doReturn(dialogue).`when`(player).newDialogue()

        SilentNpcs.talk(player, npc(definition(MAN, "null", "Talk-to")), 0)

        verify(dialogue).text("It doesn't seem to want to talk.")
        verify(dialogue).open()
    }

    @Test
    fun anNpcTurnsToTheSpeakerUnlessItFights() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
        doReturn(dialogue).`when`(player).newDialogue()
        val definition = definition(MAN, "Man", "Talk-to")
        val idle = npc(definition)
        val fighting = npc(definition)
        val combat = fighting.combat
        doReturn(true).`when`(combat).inCombat()

        SilentNpcs.talk(player, idle, 0)
        SilentNpcs.talk(player, fighting, 0)

        verify(idle).interact(player)
        verify(fighting, never()).interact(player)
        verify(dialogue, times(2))
            .npc(MAN, Expression.DEFAULT.ids[0], SilentNpcs.line(definition, false))
        verify(dialogue, times(2)).open()
    }
}

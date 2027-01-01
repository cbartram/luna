package api.bot.action.eating

import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.memory.BotKnowHowMemory
import io.luna.game.model.mob.bot.memory.BotKnowHowMemory.Kind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyDouble
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks how hard bots expect a monster with a special attack to hit.
 *
 * @author cbartram
 */
class MonsterMemorySpecialHitTest {

    private companion object {
        const val PLAIN = 90_001
        const val SPECIAL = 90_002
        const val WEAK_SPECIAL = 90_003
    }

    private val memory = MonsterMemory(mock(BotKnowHowMemory::class.java).also {
        `when`(it.expectedMaxHit(any(Kind::class.java) ?: Kind("", 0), anyInt(), anyDouble()))
            .thenAnswer { call -> call.arguments[1] as Int }
    })

    private fun npc(id: Int): Npc = mock(Npc::class.java, RETURNS_DEEP_STUBS).also {
        `when`(it.id).thenReturn(id)
        `when`(it.def().name).thenReturn("Boss $id")
        `when`(it.combatDef().maximumHit).thenReturn(21)
    }

    @Test
    fun `a stronger special attack counts, a weaker one does not`() {
        MonsterMemory.warnOfSpecial(SPECIAL, 31)
        MonsterMemory.warnOfSpecial(WEAK_SPECIAL, 5)
        assertEquals(21, memory.expectedMaxHit(npc(PLAIN), 1.0))
        assertEquals(31, memory.expectedMaxHit(npc(SPECIAL), 1.0))
        assertEquals(21, memory.expectedMaxHit(npc(WEAK_SPECIAL), 1.0))
    }
}

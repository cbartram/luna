package game.combat.npcHooks.kalphiteQueen

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageStack
import io.luna.game.task.Task
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Optional

/**
 * Checks who gets the kill of the Kalphite Queen after she changed her form.
 *
 * @author cbartram
 */
class KalphiteQueenTest {

    companion object {
        @JvmStatic @BeforeAll fun definitions() = InventoryProductionFixtures.initializeCombat()
    }

    private val queen = mock(Npc::class.java, RETURNS_DEEP_STUBS)
    private val stack = CombatDamageStack(queen)

    private fun player(hash: Long): Player {
        val player = mock(Player::class.java)
        `when`(player.asPlr()).thenReturn(player)
        `when`(player.usernameHash).thenReturn(hash)
        `when`(queen.world.getPlayer(hash)).thenReturn(Optional.of(player))
        return player
    }

    private fun hit(player: Player, amount: Int) {
        val damage = mock(CombatDamage::class.java)
        `when`(damage.attacker).thenReturn(player)
        `when`(damage.rawAmount).thenReturn(amount)
        stack.push(damage)
    }

    /** What the second form does later, by the ticks until then. */
    private val later = HashMap<Int, () -> Unit>()

    @BeforeEach fun firstForm() {
        `when`(queen.combat.damageStack).thenReturn(stack)
        `when`(queen.health).thenReturn(255)
        `when`(queen.state).thenReturn(EntityState.ACTIVE)
        `when`(queen.isAlive).thenReturn(true)
        // The full hitpoints of a new form clear the record.
        doAnswer {
            `when`(queen.id).thenReturn(1160)
            stack.clear()
        }.`when`(queen).transform(1160)
        val world = queen.world
        doAnswer {
            val task = it.getArgument<Task>(0)
            later[task.delay] = { Task::class.java.getDeclaredMethod("execute").apply { isAccessible = true }.invoke(task) }
            null
        }.`when`(world).schedule(any(Task::class.java))
    }

    @Test fun aSecondFormThatNobodyHitsForgetsTheFirst() {
        val gone = player(1)
        hit(gone, 255)
        KalphiteQueen.rise(queen)
        assertSame(gone, stack.highestDamage)
        later.getValue(100)()
        assertNull(stack.highestDamage)
    }

    @Test fun aSecondFormThatWasHitRemembersTheFirst() {
        val first = player(1)
        hit(first, 255)
        KalphiteQueen.rise(queen)
        `when`(queen.health).thenReturn(254)
        later.getValue(100)()
        assertSame(first, stack.highestDamage)
    }

    @Test fun theDamageToBothFormsDecidesWhoGetsTheKill() {
        val first = player(1)
        val second = player(2)
        hit(first, 200)
        hit(second, 55)

        KalphiteQueen.rise(queen)
        hit(first, 60)
        hit(second, 195)
        assertSame(first, stack.highestDamage)
    }
}

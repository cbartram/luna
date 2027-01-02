package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import game.combat.npcHooks.revenants.Revenants
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.WorldLocator
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.function.Predicate

/**
 * Checks whom the Magic of a revenant hits besides its target.
 *
 * @author cbartram
 */
class RevenantStackTest {

    companion object {

        private val TILE = Position(3200, 10100)

        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initializeCombat()
    }

    private val locator = mock(WorldLocator::class.java)
    private val map = mock(World::class.java).also { doReturn(locator).`when`(it).locator }

    private val revenant = mock(Npc::class.java).also {
        `when`(it.world).thenReturn(map)
        `when`(it.position).thenReturn(TILE.translate(3, 0))
    }

    private fun player(alive: Boolean = true, mayFight: Boolean = true): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.position).thenReturn(TILE)
        `when`(it.isAlive).thenReturn(alive)
        `when`(it.combat.isAttackable).thenReturn(true)
        `when`(it.controllers.checkCombat(revenant)).thenReturn(mayFight)
    }

    private fun stand(vararg players: Player) {
        doAnswer { call ->
            val filter = call.getArgument<Predicate<Player>>(1)
            players.filter { filter.test(it) }.toCollection(LinkedHashSet())
        }.`when`(locator).findPlayersOnTile(any(), any())
    }

    @Test
    fun everybodyOnTheTileOfTheTargetIsHit() {
        val target = player()
        val other = player()
        stand(target, other, player(alive = false), player(mayFight = false))
        assertEquals(listOf<Player>(other), Revenants.stackedOn(revenant, target))
    }

    @Test
    fun aSpellHitsTenPlayersAtMost() {
        val target = player()
        stand(target, *Array(12) { player() })
        assertEquals(9, Revenants.stackedOn(revenant, target).size)
    }

    @Test
    fun aMonsterAsTheTargetShieldsNobody() {
        stand(player())
        assertTrue(Revenants.stackedOn(revenant, mock(Npc::class.java)).isEmpty())
    }
}

package api.combat.death

import api.bot.script.InventoryProductionFixtures
import api.collectionlog.CollectionLog
import api.combat.death.dsl.DeathHookReceiver
import api.combat.death.dsl.DeathReceiver
import api.drops.DropTable
import api.drops.DropTableHandler
import api.drops.DropTableItem
import api.drops.DropTableItemList
import api.killcount.KillCounts
import api.predef.*
import io.luna.game.model.Entity
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.mob.MobDeathAction.DeathStage
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`

/**
 * Checks what every player gets who fought Scurrius, with tables that always give the same.
 *
 * @author cbartram
 */
class FighterLootTest {

    companion object {
        private const val BONES = 526
        private const val COINS = 995
        private const val SPINE = 7959
        private val LAIR = Position(3299, 9867)
        private val SCURRIUS = ImportedNpcs.npc(7221)

        /** What the player with the most damage gets. */
        private var forKiller = emptyList<Int>()

        /** A table that gives all of [items], and could give all of [possible]. */
        private fun always(possible: List<Int>, items: () -> List<Int> = { possible }) = object : DropTable(1.0) {
            override fun computeTable(mob: Mob?, source: Entity?): DropTableItemList = listed(items())
            override fun computePossibleItems(): DropTableItemList = listed(possible)

            private fun listed(ids: List<Int>) = ids.map { DropTableItem(it, 1, 1.0) }
        }

        @JvmStatic
        @BeforeAll
        fun tables() {
            InventoryProductionFixtures.initializeCombat()
            DropTableHandler.createNpc(SCURRIUS) { tables += always(listOf(COINS, SPINE)) { forKiller } }
            DropTableHandler.createNpcFighters(SCURRIUS) {
                tables += always(listOf(BONES))
                tables += always(listOf(SPINE))
            }
            DropTableHandler.chosenUniques = mapOf(SCURRIUS to setOf(SPINE))
        }

        @JvmStatic
        @AfterAll
        fun reset() {
            DropTableHandler.chosenUniques = emptyMap()
        }
    }

    @BeforeEach
    fun forgetDrops() = clearInvocations(world.items)

    private fun fighter(): Player {
        val player = mock(Player::class.java)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.position).thenReturn(LAIR)
        return player
    }

    /**
     * Lets him die, and returns who can see which items. Nobody stands for everybody.
     */
    private fun kill(owner: Player?, fighters: List<Player>): List<Pair<Player?, Int>> {
        val scurrius = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(scurrius.id).thenReturn(SCURRIUS)
        `when`(scurrius.attributes()).thenReturn(AttributeMap())
        `when`(scurrius.position).thenReturn(LAIR)
        `when`(scurrius.isBoss).thenReturn(false)
        `when`(scurrius.combat.damageStack.contributors).thenReturn(fighters)
        KillCounts.noteFighters(scurrius)
        with(DeathReceiver(DeathHookReceiver(scurrius, owner, DeathStage.DEATH))) { drop() }
        return mockingDetails(world.items).invocations.filter { it.method.name == "register" }
            .map { it.arguments[0] as DeathGroundItem }
            .map { item -> (listOfNotNull(owner) + fighters).firstOrNull { !item.isGlobal && item.view.isViewableFor(it) } to item.id }
    }

    @Test
    fun everyOtherFighterGetsLootOfTheirOwnAndOnlyOneOfThemTheSpine() {
        forKiller = listOf(COINS)
        val (killer, first, second) = List(3) { fighter() }
        val loot = kill(killer, listOf(first, killer, second))
        assertEquals(listOf(killer to COINS, first to BONES, first to SPINE, second to BONES), loot)
    }

    @Test
    fun nobodyElseGetsASpineWhenTheKillerDid() {
        forKiller = listOf(COINS, SPINE)
        val (killer, helper) = List(2) { fighter() }
        assertEquals(listOf(killer to COINS, killer to SPINE, helper to BONES), kill(killer, listOf(killer, helper)))
    }

    @Test
    fun aPlayerAloneOnlyGetsTheFirstTable() {
        forKiller = listOf(COINS)
        val killer = fighter()
        assertEquals(listOf(killer to COINS), kill(killer, listOf(killer)))
    }

    @Test
    fun eachFighterHasOnlyTheirOwnLootInTheLog() {
        forKiller = listOf(COINS)
        val (killer, first, second) = List(3) { fighter() }
        kill(killer, listOf(killer, first, second))
        assertEquals(listOf(0, 1, 0), listOf(killer, first, second).map { CollectionLog.count(it, SPINE) })
    }

    @Test
    fun theSpineOfTheKillerIsNotInTheLogOfTheOthers() {
        forKiller = listOf(COINS, SPINE)
        val (killer, helper) = List(2) { fighter() }
        kill(killer, listOf(killer, helper))
        assertEquals(listOf(1, 0), listOf(killer, helper).map { CollectionLog.count(it, SPINE) })
    }

    @Test
    fun whoDiedOrLeftGetsNothing() {
        forKiller = listOf(COINS)
        val (killer, dead, gone) = List(3) { fighter() }
        `when`(dead.isAlive).thenReturn(false)
        `when`(gone.position).thenReturn(Position(3200, 3200))
        assertEquals(listOf(killer to COINS), kill(killer, listOf(killer, dead, gone)))
    }

    @Test
    fun theOthersGetTheirsWithoutAnOwnerOfTheKill() {
        forKiller = listOf(COINS)
        val helper = fighter()
        assertEquals(listOf(null to COINS, helper to BONES, helper to SPINE), kill(null, listOf(helper)))
    }
}

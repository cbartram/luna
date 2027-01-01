package api.combat.death

import api.bot.script.InventoryProductionFixtures
import api.combat.death.dsl.DeathHookReceiver
import api.combat.death.dsl.DeathReceiver
import api.drops.DropTable
import api.drops.DropTableHandler
import api.drops.DropTableItem
import api.drops.DropTableItemList
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.killcount.LootShare
import api.predef.*
import io.luna.game.model.Entity
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.MobDeathAction.DeathStage
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`

/**
 * Checks what the fighters get of a boss whose loot is split by damage. The Giant Mole stands in for one, with a table that
 * always gives coins and a unique spine.
 *
 * @author cbartram
 */
class SplitLootTest {

    companion object {
        private const val COINS = 995
        private const val SPINE = 7959
        private val LAIR = Position(1760, 5185)
        private val BOSS = CountedBoss.GIANT_MOLE
        private const val NPC = 3340

        /** The rule of a boss is fixed, so a test has to reach for its field. */
        private fun split(rule: LootShare?) =
            CountedBoss::class.java.getDeclaredField("loot").apply { isAccessible = true }.set(BOSS, rule)

        private fun always(id: Int, amount: Int) = object : DropTable(1.0) {
            override fun computeTable(mob: Mob?, source: Entity?) = computePossibleItems()
            override fun computePossibleItems(): DropTableItemList = listOf(DropTableItem(id, amount, 1.0))
        }

        @JvmStatic
        @BeforeAll
        fun tables() {
            InventoryProductionFixtures.initializeCombat()
            DropTableHandler.createNpc(NPC) {
                tables += always(COINS, 1000)
                tables += always(SPINE, 1)
            }
            DropTableHandler.chosenUniques = mapOf(NPC to setOf(SPINE))
            split(LootShare())
        }

        @JvmStatic
        @AfterAll
        fun reset() {
            DropTableHandler.chosenUniques = emptyMap()
            split(null)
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
     * Lets the boss die to players with this [damage], and returns who can see which items.
     */
    private fun kill(damage: Map<Player, Int>, source: Player? = damage.maxByOrNull { it.value }?.key): List<Triple<Player?, Int, Int>> {
        val npc = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(npc.id).thenReturn(NPC)
        `when`(npc.attributes()).thenReturn(AttributeMap())
        `when`(npc.position).thenReturn(LAIR)
        `when`(npc.isBoss).thenReturn(false)
        `when`(npc.combat.damageStack.damageByPlayer).thenReturn(damage)
        `when`(npc.combat.damageStack.totalDamage).thenReturn(damage.values.sum())
        KillCounts.noteFighters(npc)
        KillCounts.killed(npc, source)
        with(DeathReceiver(DeathHookReceiver(npc, source, DeathStage.DEATH))) { drop() }
        return mockingDetails(world.items).invocations.filter { it.method.name == "register" }
            .map { it.arguments[0] as DeathGroundItem }
            .map { item -> Triple(damage.keys.firstOrNull { !item.isGlobal && item.view.isViewableFor(it) }, item.id, item.amount) }
    }

    private fun List<Triple<Player?, Int, Int>>.coins() = filter { it.second == COINS }.map { it.first to it.third }

    @Test
    fun theCoinsFollowTheDamageAndThereIsOneSpine() {
        val (first, second, third) = List(3) { fighter() }
        val loot = kill(linkedMapOf(second to 300, first to 600, third to 100))
        assertEquals(listOf(first to 600, second to 300, third to 250), loot.coins())
        assertEquals(1, loot.count { it.second == SPINE })
    }

    @Test
    fun everybodyWhoGetsLootGetsTheKill() {
        val (first, second, third) = List(3) { fighter() }
        kill(linkedMapOf(first to 800, second to 190, third to 10))
        assertEquals(listOf(1, 1, 0), listOf(first, second, third).map { KillCounts.get(it, BOSS) })
    }

    @Test
    fun aPlayerAloneGetsTheWholeTable() {
        val player = fighter()
        assertEquals(listOf(Triple(player, COINS, 1000), Triple(player, SPINE, 1)), kill(mapOf(player to 200)))
    }

    @Test
    fun theSpineGoesToTheOthersTooOverManyKills() {
        val (first, second) = List(2) { fighter() }
        val winners = (1..200).map {
            clearInvocations(world.items)
            kill(linkedMapOf(first to 500, second to 500)).single { it.second == SPINE }.first
        }
        assertTrue(winners.count { it === first } in 60..140, "${winners.count { it === first }}")
    }

    @Test
    fun whoDiedOrLeftGetsNothingAndTheRestKeepTheirPart() {
        val (first, dead, gone) = List(3) { fighter() }
        `when`(dead.isAlive).thenReturn(false)
        `when`(gone.position).thenReturn(Position(3200, 3200))
        assertEquals(listOf(first to 400), kill(linkedMapOf(first to 400, dead to 500, gone to 100)).coins())
    }

    @Test
    fun theLootIsForEverybodyWhenAllFightersAreGone() {
        val gone = fighter()
        `when`(gone.position).thenReturn(Position(3200, 3200))
        assertEquals(listOf<Pair<Player?, Int>>(null to 1000), kill(mapOf(gone to 400), source = null).coins())
    }
}

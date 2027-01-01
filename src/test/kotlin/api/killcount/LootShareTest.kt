package api.killcount

import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Checks how the fighters of a boss split its loot by their damage.
 *
 * @author cbartram
 */
class LootShareTest {

    private val rule = LootShare()

    private fun players(count: Int) = List(count) { mock(Player::class.java) }

    @Test
    fun amountsFollowTheDamageDownToAQuarter() {
        val (first, second, third) = players(3)
        val shares = rule.split(linkedMapOf(third to 100, first to 600, second to 300), 1000)
        assertEquals(listOf(first to 0.6, second to 0.3, third to 0.25), shares.map { it.player to it.part })
        assertEquals(listOf(60, 30, 25), shares.map { it.of(Item(995, 100), 0.0)?.amount })
    }

    @Test
    fun aPlayerAloneGetsAll() {
        val player = players(1).single()
        assertEquals(20_001, rule.split(mapOf(player to 255), 255).single().of(Item(995, 20_001), 0.0)?.amount)
    }

    @Test
    fun aSingleItemIsAChanceOfThePart() {
        val (first, second) = players(2)
        val (most, least) = rule.split(linkedMapOf(first to 90, second to 10), 100)
        assertEquals(listOf(1, null), listOf(0.89, 0.91).map { most.of(Item(526, 1), it)?.amount })
        assertEquals(listOf(1, null), listOf(0.24, 0.26).map { least.of(Item(526, 1), it)?.amount })
        assertEquals(listOf(3, 2), listOf(0.49, 0.51).map { least.of(Item(526, 10), it)?.amount })
    }

    @Test
    fun theTopFighterOfACrowdGetsLoot() {
        val all = players(30)
        val shares = rule.split(all.withIndex().associate { (index, player) -> player to if (index == 7) 11 else 10 }, 301)
        assertEquals(listOf(all[7]), shares.map { it.player })
    }

    @Test
    fun tooLittleDamageGivesNothing() {
        val (first, second, third) = players(3)
        val shares = rule.split(linkedMapOf(first to 905, second to 50, third to 45), 1000)
        assertEquals(listOf(first, second), shares.map { it.player })
    }

    @Test
    fun onlyTheTenWithTheMostDamageGetLoot() {
        val all = players(12)
        val shares = rule.split(all.withIndex().associate { (index, player) -> player to 100 + index }, 1266)
        assertEquals(all.drop(2).reversed(), shares.map { it.player })
    }

    @Test
    fun whoIsGoneStillCountsInTheWhole() {
        val player = players(1).single()
        assertEquals(0.5, rule.split(mapOf(player to 50), 100).single().part)
    }

    @Test
    fun aUniqueDropGoesToEachByTheirDamage() {
        val (first, second) = players(2)
        val shares = rule.split(linkedMapOf(first to 75, second to 25), 100)
        assertSame(first, LootShare.winner(shares, 0.0))
        assertSame(first, LootShare.winner(shares, 0.749))
        assertSame(second, LootShare.winner(shares, 0.751))
        assertSame(second, LootShare.winner(shares, 0.999999))
    }
}

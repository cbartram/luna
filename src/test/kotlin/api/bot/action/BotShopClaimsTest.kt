package api.bot.action

import io.luna.game.model.World
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * What bots on their way to a shop have claimed of its stock.
 *
 * @author cbartram
 */
internal class BotShopClaimsTest {

    private fun bot(world: World): Bot = mock(Bot::class.java).also { `when`(it.world).thenReturn(world) }

    @Test
    fun otherBotsSeeAClaimAndItsOwnerDoesNot() {
        val world = mock(World::class.java)
        val first = bot(world)
        val second = bot(world)

        BotShopClaims.claim(first, 1127, 1, now = 0L)
        BotShopClaims.claim(second, 1127, 2, now = 0L)

        assertEquals(2, BotShopClaims.claimed(first, 1127, now = 1L))
        assertEquals(1, BotShopClaims.claimed(second, 1127, now = 1L))
        assertEquals(0, BotShopClaims.claimed(first, 1079, now = 1L))
        assertEquals(0, BotShopClaims.claimed(bot(mock(World::class.java)), 1127, now = 1L))
    }

    @Test
    fun aClaimEndsWithTheErrandOrAfterTheTime() {
        val world = mock(World::class.java)
        val first = bot(world)
        val watcher = bot(world)

        BotShopClaims.claim(first, 1123, 1, now = 0L)
        BotShopClaims.release(first, 1123)
        assertEquals(0, BotShopClaims.claimed(watcher, 1123, now = 1L))

        BotShopClaims.claim(first, 1123, 1, now = 0L)
        assertEquals(1, BotShopClaims.claimed(watcher, 1123, now = SUPPLY_TRIP_TIMEOUT.inWholeMilliseconds - 1))
        assertEquals(0, BotShopClaims.claimed(watcher, 1123, now = SUPPLY_TRIP_TIMEOUT.inWholeMilliseconds))
    }
}

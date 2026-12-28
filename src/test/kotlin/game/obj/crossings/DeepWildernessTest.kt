package game.obj.crossings

import api.bot.webwalk.TestCache
import engine.spawn.NewerMap
import game.skill.agility.shortcut.AgilityShortcut
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks the tiles that scripts name in the deep Wilderness, and the stone to the isle of the lava dragons.
 *
 * @author cbartram
 */
class DeepWildernessTest {

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(46 to 60, 46 to 61, 48 to 59, 50 to 57, 50 to 59, 50 to 61, 51 to 58, 51 to 60))
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    @Test
    fun theTilesThatScriptsNameAreFree() {
        val tiles = listOf(
            // Green dragons, moss giants and the other camps of player killers and bots.
            Position(3098, 3821), Position(3118, 3820), Position(3213, 3819), Position(3222, 3829),
            Position(3130, 3829), Position(3120, 3823), Position(3118, 3815), Position(3251, 3662),
            Position(3202, 3687), Position(3201, 3710), Position(3134, 3800), Position(3260, 3924),
            Position(3293, 3883), Position(3115, 3793), Position(3100, 3785), Position(3091, 3797),
            Position(3094, 3806), Position(3095, 3816), Position(3079, 3804), Position(3076, 3808),
            Position(3075, 3787), Position(3271, 3894), Position(3283, 3897), Position(3298, 3895),
            Position(3310, 3887), Position(3322, 3877), Position(3278, 3867), Position(3277, 3875),
            Position(3276, 3879), Position(3277, 3886), Position(3300, 3846),
            // Where bots stand to telegrab nature runes, teleports, the obelisk and the spots of clues.
            Position(3302, 3862), Position(3305, 3847),
            Position(3288, 3888), Position(2974, 3875), Position(3227, 3667), Position(2987, 3963),
            Position(3290, 3889), Position(3244, 3792), Position(3311, 3769),
            // The way into the agility course.
            Position(2998, 3916), Position(2998, 3933))
        assertEquals(emptyList<Position>(), tiles.filterNot(::free))
    }

    @Test
    fun theSteppingStoneLiesBetweenTwoBanks() {
        val stones = AgilityShortcut.LAVA_DRAGON_STONE.objects
        assertTrue(stones.all { (id, position) -> map.isPlaced(id, position) })
        assertTrue(free(Position(3201, 3807)) && free(Position(3201, 3810)))
    }
}

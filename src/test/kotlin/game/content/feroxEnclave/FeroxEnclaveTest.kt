package game.content.feroxEnclave

import api.bot.script.InventoryProductionFixtures
import api.bot.webwalk.TestCache
import api.bot.webwalk.generate.AreaPassageSpec
import engine.combat.status.StatusAction
import engine.controllers.FeroxEnclave
import engine.controllers.WildernessLocatableController
import engine.spawn.NewerMap
import game.obj.crossings.AreaCrossing
import game.obj.crossings.CrossingMove
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Checks that the walls and barriers of the newer map are where the safe area ends, and what the barriers ask for.
 *
 * @author cbartram
 */
class FeroxEnclaveTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun load() = InventoryProductionFixtures.initialize()
    }

    private val barriers = AreaCrossing.FEROX_BARRIERS.lanes

    private val map by lazy {
        TestCache.require377()
        NewerMap(setOf(48 to 56, 48 to 57, 49 to 56, 49 to 57))
    }

    private fun free(tile: Position): Boolean {
        val solid = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK
        return map.flags(tile.x, tile.y, tile.z) and solid == 0
    }

    @Test
    fun onlyTheBarriersLeadOut() {
        val start = Position(3130, 3628)
        val seen = hashSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty() && seen.size < 2000) {
            val from = open.removeFirst()
            for (direction in listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                val to = from.translate(1, direction)
                if (to !in seen && map.canStep(from, direction)) {
                    seen += to
                    open += to
                }
            }
        }
        assertEquals(emptyList<Position>(), seen.filterNot(FeroxEnclave::contains))
        assertTrue(seen.containsAll(barriers.map { it.inside }))
        for (lane in barriers) {
            assertTrue(free(lane.outside), "${lane.outside}")
            assertFalse(FeroxEnclave.contains(lane.outside), "${lane.outside}")
        }
        assertTrue(listOf(Position(3130, 3631), Position(3127, 3635), Position(3128, 3634)).any { it in seen })
    }

    @Test
    fun theEnclaveIsNotWilderness() {
        for (tile in listOf(Position(3130, 3628), Position(3134, 3639), Position(3154, 3634), Position(3134, 3617, 2))) {
            assertEquals(0, WildernessLocatableController.levelAt(tile), "$tile")
            assertFalse(WildernessLocatableController.inside(tile), "$tile")
        }
        for (lane in barriers) {
            assertTrue(WildernessLocatableController.levelAt(lane.outside) in 13..16, "${lane.outside}")
        }
    }

    @Test
    fun aFightWithAPlayerOrATeleblockKeepsAPlayerOutButNeverIn() {
        val rule = AreaCrossing.FEROX_BARRIERS.rule
        val world = mock(World::class.java)
        val fighter = mock(Player::class.java)
        val status = mock(StatusAction::class.java)
        var tick = 100L
        `when`(world.currentTick).thenAnswer { tick }
        `when`(fighter.world).thenReturn(world)
        `when`(fighter.status).thenReturn(status)
        `when`(fighter.attributes()).thenReturn(AttributeMap())

        assertTrue(rule.admit(fighter, true))
        FeroxEnclave.fought(fighter)
        tick += FeroxEnclave.FIGHT_KEEPS_OUT_TICKS - 1
        assertFalse(rule.admit(fighter, true))
        assertTrue(rule.admit(fighter, false))
        tick += 1
        assertTrue(rule.admit(fighter, true))

        `when`(status.isTeleBlocked()).thenReturn(true)
        assertFalse(rule.admit(fighter, true))
        assertTrue(rule.admit(fighter, false))
    }

    @Test
    fun aFightBetweenTheClickAndTheStepKeepsAPlayerOut() {
        val world = mock(World::class.java)
        val fighter = mock(Player::class.java)
        val status = mock(StatusAction::class.java)
        `when`(world.currentTick).thenReturn(100L)
        `when`(fighter.world).thenReturn(world)
        `when`(fighter.status).thenReturn(status)
        `when`(fighter.attributes()).thenReturn(AttributeMap())
        `when`(fighter.state).thenReturn(EntityState.ACTIVE)
        `when`(fighter.isAlive).thenReturn(true)

        val lane = barriers.first()
        val inwards = CrossingMove.BARRIER.start(fighter, lane.outside, lane.inside)
        val outwards = CrossingMove.BARRIER.start(fighter, lane.inside, lane.outside)
        assertTrue(inwards.beforeLock())
        FeroxEnclave.fought(fighter)
        assertFalse(inwards.beforeLock())
        assertTrue(outwards.beforeLock())
    }

    @Test
    fun botsOnlyPlanTheWayOut() {
        val ferox = AreaPassageSpec.ALL.filter { FeroxEnclave.contains(it.from) || FeroxEnclave.contains(it.to) }
        assertEquals(barriers.map { it.inside to it.outside }.toSet(), ferox.map { it.from to it.to }.toSet())
    }

    @Test
    fun theStairsAndTheTilesOfScriptsAroundAreFree() {
        val landings = listOf(3132, 3137).flatMap { x ->
            listOf(Position(x, 3618, 1), Position(x, 3621), Position(x, 3625, 1), Position(x, 3622))
        } + (3636..3637).flatMap { y ->
            listOf(Position(3137, y, 1), Position(3140, y), Position(3146, y, 1), Position(3143, y))
        } + (3141..3142).flatMap { listOf(Position(it, 3637, 2), Position(it, 3634, 1)) }
        // The teleport and the clues of these squares, then the tiles that bot scripts and zones name in them.
        val scripted = listOf(
            3158 to 3666, 3168 to 3677, 3174 to 3663, 3113 to 3602, 3079 to 3620, 3100 to 3633, 3164 to 3616,
            3198 to 3618, 3162 to 3668, 3102 to 3671, 3143 to 3677, 3140 to 3705, 3151 to 3697, 3160 to 3707,
            3176 to 3695, 3189 to 3699, 3193 to 3676, 3192 to 3655, 3182 to 3651, 3145 to 3654, 3144 to 3668,
            3154 to 3670, 3163 to 3670, 3178 to 3671, 3172 to 3678, 3185 to 3672, 3078 to 3707, 3100 to 3707,
            3102 to 3698, 3120 to 3699, 3118 to 3685, 3132 to 3695, 3143 to 3701, 3155 to 3706, 3153 to 3699,
            3170 to 3708, 3176 to 3696, 3188 to 3699, 3082 to 3681, 3073 to 3594, 3072 to 3642, 3077 to 3665,
            3098 to 3684, 3107 to 3698, 3112 to 3710, 3144 to 3594, 3151 to 3618, 3166 to 3642, 3194 to 3662,
            3141 to 3690
        ).map { (x, y) -> Position(x, y) }
        assertEquals(emptyList<Position>(), (landings + scripted).filterNot(::free))
        assertEquals(emptyList<Position>(), scripted.filter(FeroxEnclave::contains))
    }
}

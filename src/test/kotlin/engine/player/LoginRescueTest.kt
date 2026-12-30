package engine.player

import engine.controllers.WildernessLocatableController
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.chunk.Chunk
import io.luna.game.model.chunk.ChunkManager
import io.luna.game.model.chunk.ChunkRepository
import io.luna.game.model.collision.CollisionFlag
import io.luna.game.model.collision.CollisionManager
import io.luna.game.model.collision.CollisionMatrix
import io.luna.game.model.collision.CollisionUpdate
import io.luna.game.model.collision.CollisionUpdateType
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.GameObjectList
import io.luna.game.model.`object`.ObjectType
import com.google.common.collect.ImmutableList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.util.stream.Stream

/**
 * Tests [LoginRescue] on a small open map held in memory.
 *
 * @author cbartram
 */
class LoginRescueTest {

    private val matrices = HashMap<Chunk, Array<CollisionMatrix>>()
    private val objects = HashMap<Position, GameObject>()
    private val untraversable = HashSet<Chunk>()
    private val world: World = Mockito.mock(World::class.java)
    private val home = Position(3222, 3218)

    init {
        val chunks = Mockito.mock(ChunkManager::class.java)
        val list = Mockito.mock(GameObjectList::class.java)
        Mockito.`when`(world.chunks).thenReturn(chunks)
        Mockito.`when`(world.objects).thenReturn(list)
        Mockito.`when`(list.findAll(Mockito.any(Position::class.java) ?: home)).thenAnswer {
            Stream.ofNullable(objects[it.getArgument<Position>(0)])
        }
        Mockito.`when`(chunks.load(Mockito.any(Position::class.java) ?: home)).thenAnswer {
            repository(it.getArgument<Position>(0).chunk)
        }
        Mockito.`when`(chunks.load(Mockito.any(Chunk::class.java) ?: home.chunk)).thenAnswer {
            repository(it.getArgument<Chunk>(0))
        }
        val manager = CollisionManager(world)
        Mockito.`when`(world.collisionManager).thenReturn(manager)
    }

    private fun repository(chunk: Chunk): ChunkRepository {
        val repository = Mockito.mock(ChunkRepository::class.java)
        val planes = matrices.getOrPut(chunk) { CollisionMatrix.createMatrices(4, 8, 8) }
        Mockito.`when`(repository.matrices).thenReturn(planes)
        Mockito.`when`(repository.isUntraversable).thenReturn(chunk in untraversable)
        Mockito.`when`(repository.traversable(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean()))
            .thenAnswer {
                val next = it.getArgument<Position>(0)
                !matrices.getOrPut(next.chunk) { CollisionMatrix.createMatrices(4, 8, 8) }[next.z]
                    .untraversable(next.x % 8, next.y % 8, it.getArgument(1), it.getArgument(2))
            }
        return repository
    }

    private fun flag(position: Position, flag: Int, type: CollisionUpdateType = CollisionUpdateType.ADDING) {
        val update = CollisionUpdate.Builder()
        update.type(type)
        update.flag(position, flag)
        world.collisionManager.apply(update.build(), false)
    }

    /** Fills every tile within [radius] of [centre] with something solid, such as a row of counters. */
    private fun solid(centre: Position, radius: Int) {
        for (x in -radius..radius) {
            for (y in -radius..radius) {
                flag(centre.translate(x, y), CollisionFlag.LOC)
            }
        }
    }

    private fun move(start: Position) = LoginRescue.destination(world, start, home)

    private fun steps(a: Position, b: Position) = Math.abs(a.x - b.x) + Math.abs(a.y - b.y)

    @Test
    fun aSealedTileOfTheShadeCatacombsLeadsIntoTheHall() {
        assertEquals(Position(3515, 9686), move(Position(3516, 9687)))
    }

    @Test
    fun onACounterGoesToTheNearestFreeTile() {
        val start = Position(3233, 3242)
        solid(start, 1)
        val to = requireNotNull(move(start))
        assertEquals(2, steps(start, to))
    }

    @Test
    fun aTileWithOneExitStays() {
        val start = Position(3233, 3242)
        solid(start, 1)
        flag(start.translate(0, 1), CollisionFlag.LOC, CollisionUpdateType.REMOVING)
        assertNull(move(start))
    }

    @Test
    fun aWallIsNeverCrossed() {
        val start = Position(3233, 3242)
        solid(start, 1)
        for (x in -2..2) {
            flag(start.translate(x, 1), CollisionFlag.WALL_NORTH)
        }
        val to = requireNotNull(move(start))
        assert(to.y <= start.y + 1) { "went through the wall to $to" }
    }

    @Test
    fun theWildernessIsNotLeftForSafety() {
        var start = Position(3100, 3521)
        while (WildernessLocatableController.levelAt(start) == 0) start = start.translate(0, 1)
        solid(start, 1)
        val to = requireNotNull(move(start))
        assert(WildernessLocatableController.levelAt(to) > 0) { "left the Wilderness to $to" }
    }

    @Test
    fun withoutAFreeTileTheyGoHomeButStayInTheWilderness() {
        val safe = Position(3233, 3242)
        solid(safe, LoginRescue.RADIUS + 1)
        assertEquals(home, move(safe))
        val wild = Position(3100, 3600)
        solid(wild, LoginRescue.RADIUS + 1)
        assertNull(move(wild))
    }

    @Test
    fun anUpperFloorStaysOnThatFloor() {
        val start = Position(3208, 3219, 2)
        solid(start, 1)
        val to = requireNotNull(move(start))
        assertEquals(2, to.z)
    }

    private fun door(position: Position) {
        val definition = Mockito.mock(GameObjectDefinition::class.java)
        Mockito.`when`(definition.actions).thenReturn(ImmutableList.of("Open"))
        val door = Mockito.mock(GameObject::class.java)
        Mockito.`when`(door.objectType).thenReturn(ObjectType.STRAIGHT_WALL)
        Mockito.`when`(door.def()).thenReturn(definition)
        objects[position] = door
    }

    /** Puts a wall on every side of [position]. */
    private fun wallIn(position: Position) {
        flag(position, CollisionFlag.WALL_NORTH or CollisionFlag.WALL_EAST or CollisionFlag.WALL_SOUTH or
                CollisionFlag.WALL_WEST)
        flag(position.translate(0, 1), CollisionFlag.WALL_SOUTH)
        flag(position.translate(1, 0), CollisionFlag.WALL_WEST)
        flag(position.translate(0, -1), CollisionFlag.WALL_NORTH)
        flag(position.translate(-1, 0), CollisionFlag.WALL_EAST)
    }

    @Test
    fun behindAClosedDoorTheyStay() {
        val start = Position(3233, 3242)
        wallIn(start)
        door(start)
        assertNull(move(start))
    }

    @Test
    fun aDoorBesideACounterDoesNotHoldThem() {
        val start = Position(3233, 3242)
        solid(start, 1)
        door(start.translate(1, 0))
        assertNotNull(move(start))
    }

    @Test
    fun somethingTemporaryLeavesThemWhereTheyAre() {
        val start = Position(3233, 3242)
        solid(start, 1)
        val fire = Mockito.mock(GameObject::class.java)
        Mockito.`when`(fire.isDynamic).thenReturn(true)
        objects[start] = fire
        assertNull(move(start))
        objects.clear()
        assertNotNull(move(start))
    }

    @Test
    fun aGapOfAFewTilesIsNotChosen() {
        val start = Position(3233, 3242)
        solid(start, 3)
        flag(start.translate(0, 1), CollisionFlag.LOC, CollisionUpdateType.REMOVING)
        flag(start.translate(0, 2), CollisionFlag.LOC, CollisionUpdateType.REMOVING)
        flag(start, CollisionFlag.WALL_NORTH)
        flag(start.translate(0, 1), CollisionFlag.WALL_SOUTH)
        flag(start.translate(1, 1), CollisionFlag.LOC)
        val to = requireNotNull(move(start))
        assert(to != start.translate(0, 1) && to != start.translate(0, 2)) { "moved into the gap at $to" }
    }

    @Test
    fun aChunkWithoutMapDataIsLeftAlone() {
        val start = Position(3233, 3242)
        solid(start, 1)
        untraversable += start.chunk
        assertNull(move(start))
    }
}

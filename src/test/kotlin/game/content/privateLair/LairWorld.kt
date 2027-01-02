package game.content.privateLair

import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableMap
import io.luna.LunaContext
import io.luna.game.cache.map.MapIndex
import io.luna.game.cache.map.MapIndexTable
import io.luna.game.cache.map.MapObjectSet
import io.luna.game.cache.map.MapTile
import io.luna.game.cache.map.MapTileGrid
import io.luna.game.cache.map.MapTileGridSet
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.chunk.ChunkManager
import io.luna.game.model.collision.CollisionManager
import io.luna.game.model.map.DynamicMap
import io.luna.game.model.map.DynamicMapSpacePool
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import io.luna.game.model.mob.controller.ControllerManager
import io.luna.game.model.`object`.GameObjectList
import io.luna.game.task.Task
import io.luna.game.task.TaskState
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.concurrent.atomic.AtomicReference

/**
 * A world with real copies of a map that has open floor everywhere and no objects, for tests of private lairs.
 *
 * @param inside A tile of the map square that the lair is in.
 * @author cbartram
 */
class LairWorld(inside: Position = Position(3091, 9815)) {

    val context: LunaContext = mock(LunaContext::class.java, RETURNS_DEEP_STUBS)
    val world: World = mock(World::class.java, RETURNS_DEEP_STUBS)
    val pool: DynamicMapSpacePool
    private val tasks = LinkedHashMap<Task, Int>()

    init {
        `when`(context.world).thenReturn(world)
        `when`(world.context).thenReturn(context)
        val index = MapIndex(inside.region, 1, 2, false)
        val open = MapTile(0, 0, 0, 0, 0, 0, 0, 0, 0)
        val grid = mock(MapTileGrid::class.java) { open }
        `when`(context.cache.mapIndexTable).thenReturn(
            MapIndexTable(ImmutableMap.of(inside.region, index), MapObjectSet(ImmutableList.of()),
                          MapTileGridSet(ImmutableMap.of(index, grid))))
        val chunks = ChunkManager(world)
        `when`(world.chunks).thenReturn(chunks)
        val collision = CollisionManager(world)
        `when`(world.collisionManager).thenReturn(collision)
        val objects = GameObjectList(world)
        `when`(world.objects).thenReturn(objects)
        pool = DynamicMapSpacePool(context)
        `when`(world.dynamicMapSpacePool).thenReturn(pool)
        doAnswer { call ->
            val task = call.getArgument<Task>(0)
            tasks[task] = task.delay
            null
        }.`when`(world).schedule(any(Task::class.java))
    }

    /**
     * Returns somebody in front of the gate whose moves, controllers, attributes and map are real.
     */
    fun player(player: Player = mock(Player::class.java, RETURNS_DEEP_STUBS)): Player {
        val map = AtomicReference<DynamicMap?>()
        val position = AtomicReference(Position(3096, 9832))
        `when`(player.context).thenReturn(context)
        `when`(player.world).thenReturn(world)
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        `when`(player.username).thenReturn("visitor")
        `when`(player.attributes()).thenReturn(AttributeMap())
        doAnswer { map.set(it.getArgument(0)); null }.`when`(player).setDynamicMap(any())
        `when`(player.dynamicMap).thenAnswer { map.get() }
        `when`(player.position).thenAnswer { position.get() }
        val controllers = ControllerManager(player)
        `when`(player.controllers).thenReturn(controllers)
        doAnswer {
            position.set(it.getArgument(0))
            controllers.primary.move()
            null
        }.`when`(player).move(any(Position::class.java))
        return player
    }

    /**
     * Lets [ticks] ticks pass for everything that was put off.
     */
    fun tick(ticks: Int = 1) = repeat(ticks) {
        for ((task, left) in LinkedHashMap(tasks)) {
            if (left > 1) {
                tasks[task] = left - 1
                continue
            }
            tasks[task] = task.delay
            Task::class.java.getDeclaredMethod("execute").apply { isAccessible = true }.invoke(task)
            if (task.state == TaskState.CANCELLED) tasks.remove(task)
        }
    }
}

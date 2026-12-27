package game.content.randomEvents

import api.predef.ext.addObject
import game.obj.crossings.ImportedObjects
import game.skill.mining.Ore
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.LunaContext
import io.luna.game.cache.codec.ItemDefinitionDecoder
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.cache.codec.NpcDefinitionDecoder
import io.luna.game.cache.codec.ObjectDefinitionDecoder
import io.luna.game.cache.codec.VarBitDefinitionDecoder
import io.luna.game.cache.codec.VarpDefinitionDecoder
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectDirection
import io.luna.game.model.`object`.ObjectType
import io.luna.game.plugin.PluginBootstrap
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock

/**
 * Turns old and imported trees into Ents and old and imported rocks into smoking rocks, and waits for them to come
 * back. It runs in a process of its own, because it needs the definitions of the whole cache.
 *
 * @author cbartram
 */
object ImportedResourceHazards {

    /**
     * Says so when the checks are done. Everything printed after a "PROBLEM" is a failure.
     */
    const val DONE = "HAZARDS DONE"
    const val PROBLEM = "PROBLEM"

    @JvmStatic
    fun main(args: Array<String>) {
        val context = LunaContext::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        PluginBootstrap::class.java.getDeclaredMethod("setBindings", LunaContext::class.java).apply {
            isAccessible = true
            invoke(null, context)
        }
        val cache = context.cache
        cache.open()
        cache.runDecoders(context, ItemDefinitionDecoder(), NpcDefinitionDecoder(), ObjectDefinitionDecoder(),
                          VarBitDefinitionDecoder(), VarpDefinitionDecoder(), MapDecoder())
        cache.waitForDecoders()

        val player = mock(Player::class.java)
        `when`(player.world).thenReturn(context.world)
        `when`(player.context).thenReturn(context)
        ents(context, player)
        rocks(context, player)
        println(DONE)
        Runtime.getRuntime().halt(0)
    }

    private fun place(context: LunaContext, id: Int, position: Position): GameObject {
        val obj = GameObject.createDynamic(context, id, position, ObjectType.DEFAULT, ObjectDirection.WEST,
                                           ChunkUpdatableView.globalView())
        check(context.world.addObject(obj))
        return obj
    }

    private fun stands(context: LunaContext, id: Int, position: Position) =
        context.world.objects.findAll(position).anyMatch { it.id == id }

    private fun ents(context: LunaContext, player: Player) {
        var column = 0
        for (kind in Tree.entries) {
            val trees = TreeStump.ALIVE_TREE_MAP[kind]
            val old = trees.firstOrNull { it < ImportedObjects.FIRST && WoodcuttingRandomEvents.entFor(it) != null }
                ?: continue
            val imported = trees.filter { it >= ImportedObjects.FIRST }
            println("$kind: 377 tree $old, ${imported.size} imported")
            for (id in listOf(old) + imported) {
                val position = Position(3000 + column++ * 8, 3900)
                val ent = WoodcuttingRandomEvents.entFor(id)
                if (ent != WoodcuttingRandomEvents.entFor(old)) println("$PROBLEM $kind $id has the Ent $ent")
                val tree = place(context, id, position)
                if (!WoodcuttingRandomEvents.startEnt(player, tree)) {
                    println("$PROBLEM $kind $id turns into no Ent")
                    continue
                }
                val npc = context.world.npcs.first { it.position == position }
                if (npc.id != ent || stands(context, id, position)) println("$PROBLEM $kind $id was not replaced")
                WoodcuttingRandomEvents.finishEnt(npc)
                if (!stands(context, id, position)) println("$PROBLEM $kind $id did not come back")
            }
        }
    }

    private fun rocks(context: LunaContext, player: Player) {
        var column = 0
        val waiting = ArrayList<Pair<Int, Position>>()
        for (ore in Ore.entries) {
            val rocks = Ore.ORE_MAP[ore]
            val old = rocks.firstOrNull { it < ImportedObjects.FIRST && it in MiningRandomEvents.GAS_ROCKS } ?: continue
            val imported = rocks.filter { it >= ImportedObjects.FIRST }
            println("$ore: 377 rock $old, ${imported.size} imported")
            for (id in listOf(old) + imported) {
                val position = Position(3000 + column++ * 4, 3950)
                val rock = place(context, id, position)
                if (!MiningRandomEvents.startGas(player, rock)) {
                    println("$PROBLEM $ore $id does not smoke")
                    continue
                }
                val gas = MiningRandomEvents.hazardAt(position)?.id
                if (gas != MiningRandomEvents.gasRockFor(old)) println("$PROBLEM $ore $id smokes as $gas")
                waiting += id to position
            }
        }
        repeat(70) { context.world.tasks.runTaskIteration() }
        for ((id, position) in waiting) {
            if (!stands(context, id, position)) println("$PROBLEM rock $id did not come back")
        }
    }
}

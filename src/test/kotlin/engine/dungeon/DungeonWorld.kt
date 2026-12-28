package engine.dungeon

import api.event.Matcher
import io.github.classgraph.ClassGraph
import io.luna.LunaContext
import io.luna.game.event.EventListenerPipelineSet
import io.luna.game.event.impl.ObjectClickEvent.ObjectFifthClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectFirstClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectFourthClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectSecondClickEvent
import io.luna.game.event.impl.ObjectClickEvent.ObjectThirdClickEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.def.MusicDefinition
import io.luna.game.plugin.PluginBootstrap
import io.luna.util.parser.impl.AmmoDefinitionFileParser
import io.luna.util.parser.impl.BossFileParser
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import io.luna.util.parser.impl.CombatSpellDefinitionFileParser
import io.luna.util.parser.impl.EquipmentDefinitionFileParser
import io.luna.util.parser.impl.EquipmentPoisonDefinitionFileParser
import io.luna.util.parser.impl.ItemEconomyDefinitionFileParser
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import io.luna.util.parser.impl.ItemNicknameDefinitionFileParser
import io.luna.util.parser.impl.MusicDefinitionFileParser
import io.luna.util.parser.impl.NpcCombatDefinitionFileParser
import io.luna.util.parser.impl.WantedItemDefinitionFileParser
import io.luna.util.parser.impl.WeaponAnimationDefinitionFileParser
import io.luna.util.parser.impl.WeaponDefinitionFileParser
import io.luna.util.parser.impl.WeaponSoundDefinitionFileParser
import io.luna.util.parser.impl.WeaponTypeDefinitionFileParser
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The world as the server has it when it starts, without a network and without a tick: the installed cache, the
 * definitions, every script and the collision of the whole map.
 *
 * @author cbartram
 */
object DungeonWorld {

    private val clicks = listOf(ObjectFirstClickEvent::class, ObjectSecondClickEvent::class,
        ObjectThirdClickEvent::class, ObjectFourthClickEvent::class, ObjectFifthClickEvent::class)

    val context: LunaContext by lazy { load() }

    /**
     * The objects that have a script, for each of the five options.
     */
    lateinit var handlers: List<Set<Int>>
        private set

    /**
     * The squares of 64 tiles that have a music track, by x and y.
     */
    val trackedSquares: Set<Pair<Int, Int>> by lazy {
        val parser = MusicDefinitionFileParser()
        Files.newBufferedReader(parser.filePath).use { reader ->
            parser.newParser(reader).map { parser.convert(it.asJsonObject) as MusicDefinition }
        }.flatMap { it.musicRegions }.map { (it.id() shr 8) to (it.id() and 255) }.toSet()
    }

    private fun Any.call(name: String) =
        javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(this)

    private fun load(): LunaContext {
        val context = LunaContext::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val server = context.server
        ClassGraph().enableClassInfo().scan().use { classpath ->
            server.javaClass.getDeclaredField("classpath").apply { isAccessible = true }.set(server, classpath)
            server.call("initCache")
            // The definitions of LunaServer.initLaunchTasks, without the bots, whose saves and files stay untouched.
            listOf<Runnable>(
                EquipmentDefinitionFileParser(), WeaponTypeDefinitionFileParser(),
                WeaponDefinitionFileParser(), NpcCombatDefinitionFileParser(),
                CombatSpellDefinitionFileParser(), AmmoDefinitionFileParser(), BossFileParser(),
                EquipmentPoisonDefinitionFileParser(), WeaponAnimationDefinitionFileParser(),
                WeaponSoundDefinitionFileParser(), ItemNicknameDefinitionFileParser(),
                WantedItemDefinitionFileParser()
            ).forEach { it.run() }
            context.cache.waitForDecoders()
            listOf<Runnable>(
                MusicDefinitionFileParser(), ItemEconomyDefinitionFileParser(),
                ItemExchangeDefinitionFileParser(), ChargedWeaponDefinitionFileParser()
            ).forEach { it.run() }
            val plugins = PluginBootstrap(context)
            plugins.call("loadPlugins")
            // Ladders, stairs and trapdoors register their objects when the server launches.
            val bindings = PluginBootstrap::class.java.getDeclaredField("bindings").apply { isAccessible = true }
                .get(null)
            val pipelines = bindings.javaClass.getMethod("getPipelines").invoke(bindings) as EventListenerPipelineSet
            val tasks = Executors.newFixedThreadPool(4)
            pipelines.get(ServerLaunchEvent::class.java).post(ServerLaunchEvent(tasks))
            tasks.shutdown()
            tasks.awaitTermination(2, TimeUnit.MINUTES)
            // The door files are parsed in those tasks, and their scripts are registered on the game thread.
            context.game.javaClass.getDeclaredMethod("runSynchronizationTasks").apply { isAccessible = true }
                .invoke(context.game)
        }
        context.world.collisionManager.build(false)
        val actions = Matcher::class.java.getDeclaredField("actions").apply { isAccessible = true }
        handlers = clicks.map { type ->
            @Suppress("UNCHECKED_CAST")
            val matcher = Matcher.ALL.getValue(type)
            (actions.get(matcher) as com.google.common.collect.Multimap<Int, *>).keySet().toSet()
        }
        return context
    }
}

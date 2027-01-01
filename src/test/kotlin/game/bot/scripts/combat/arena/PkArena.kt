package game.bot.scripts.combat.arena

import api.bot.webwalk.generate.WebWalkGenerationRunner
import api.predef.ext.*
import engine.bot.event.BotEventParticipant
import engine.bot.event.applyEventKit
import engine.controllers.MultiCombatAreaListener
import engine.dungeon.DungeonWorld
import game.bot.scripts.combat.CombatBotScript
import game.bot.scripts.combat.PkBotScript
import game.bot.scripts.combat.PkPatrolArea
import io.luna.LunaContext
import io.luna.game.GameService
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.BotClanRegistry
import io.luna.game.model.mob.bot.brain.BotBrain
import io.luna.game.model.mob.bot.brain.BotBrain.BotCoordinator
import io.luna.game.model.mob.bot.brain.BotPersonality
import io.luna.game.model.mob.bot.brain.BotPersonalityManager.PersonalityTemplateType
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPreference
import io.luna.game.plugin.PluginBootstrap
import io.luna.game.event.EventListenerPipelineSet
import io.luna.util.parser.impl.MessageRepositoryFileParser
import java.nio.file.Files
import java.nio.file.Path

/**
 * The real world of the server, without a network, without monsters and without waiting: bots log in, fight with the code
 * that runs on the live server, and a game tick takes as long as it takes to compute.
 *
 * It needs a process of its own, because scripts and definitions load only once. That is why the Gradle task `pkFights`
 * runs the tests of this package and `test` leaves them out.
 *
 * @author cbartram
 */
internal object PkArena {

    /**
     * What a fighter is able to do and brings along.
     */
    class Kit(val pk: BotPkPreference, val levels: Map<Int, Int>, val gear: Map<Int, Item>, val supplies: List<Item>,
              val spellbook: Spellbook = Spellbook.REGULAR)

    private class IdleBrain : BotBrain() {
        override fun process(bot: Bot): BotCoordinator? = null
    }

    /**
     * The names that are free. Two in a row belong to different clans, and a name is used again long after it was left.
     */
    private val names = ArrayDeque((0 until 300).map { "pker$it" })

    val context: LunaContext by lazy { start() }
    val world get() = context.world

    private val gameTick by lazy { GameService::class.java.getDeclaredMethod("process").apply { isAccessible = true } }

    /**
     * Places in the Wilderness, out of sight of each other, with room to move and without other fighters joining in.
     */
    val rings: List<Position> by lazy {
        context
        val found = ArrayList<Position>()
        for (x in 2960..3380 step 4) for (y in 3540..3900 step 4) {
            val center = Position(x, y)
            if (found.any { it.computeLongestDistance(center) < 36 } || MultiCombatAreaListener.inside(center)) continue
            val area = PkPatrolArea.at(center)
            val oneArea = (-16..16 step 16).all { dx -> (-16..16 step 16).all { dy -> PkPatrolArea.at(center.translate(dx, dy)) == area } }
            if (oneArea && isOpen(center)) found += center
        }
        check(found.size >= 20) { "Found only ${found.size} open places." }
        found
    }

    /**
     * Whether nothing stands around [center], and no wall between the places where two fighters start.
     */
    private fun isOpen(center: Position): Boolean = (-4..6).all { dx -> (-4..4).all { dy -> isFree(center.translate(dx, dy)) } } &&
        (-2..4).all { dx -> (-2..2).all { dy -> Direction.ALL_EXCEPT_NONE.all {
            world.collisionManager.traversable(center.translate(dx, dy), EntityType.PLAYER, it)
        } } }

    private fun isFree(tile: Position): Boolean = !world.collisionManager.isBlocked(tile, false)

    private fun start(): LunaContext {
        // Only the game thread may log a bot in, so this thread becomes it.
        val loaded = DungeonWorld.context
        GameService::class.java.getDeclaredMethod("startUp").apply { isAccessible = true }.invoke(loaded.game)
        val bindings = PluginBootstrap::class.java.getDeclaredField("bindings").apply { isAccessible = true }.get(null)
        loaded.plugins.pipelines.replaceAll(
            bindings.javaClass.getMethod("getPipelines").invoke(bindings) as EventListenerPipelineSet)
        // Bots act through the readers of client messages, like a player does.
        MessageRepositoryFileParser(loaded.server.messageRepository).run()
        // A server writes the walking graph when it starts. Bots need it to run away.
        if (!Files.exists(Path.of("data/game/bots/webwalk/walk_graph.jsonc"))) WebWalkGenerationRunner.generate { it.run() }
        loaded.world.botManager.personalityManager.load()
        // Every player killer wears the cape of its clan. The list of clans on disk stays as it is.
        val clans = BotClanRegistry(Files.createTempDirectory("pkArena").resolve("clans.json"))
        clans.load(emptyList()) { null }
        names.forEach { clans.update(it, true) }
        loaded.world.botManager.javaClass.getDeclaredField("clanRegistry").apply { isAccessible = true }
            .set(loaded.world.botManager, clans)
        loaded.world.logoutService.startAsync().awaitRunning()
        loaded.world.npcs.toList().forEach { loaded.world.npcs.remove(it) }
        return loaded
    }

    /**
     * Lets [count] game ticks pass.
     */
    fun tick(count: Int = 1) = repeat(count) { gameTick.invoke(context.game) }

    /**
     * Logs a bot in at [position].
     */
    fun bot(kit: Kit, skill: BotPkSkill, position: Position): Bot {
        val manager = context.world.botManager.personalityManager
        val personality = BotPersonality.Builder(manager).template(PersonalityTemplateType.PKER).build()
        val preferences = BotPreference.Builder(manager, personality).setPk(kit.pk).build()
        preferences.pkSkill = skill
        val bot = Bot.Builder(context).setUsername(freeName()).setSpawnPosition(position).setEventBot { true }
            .setBrain(IdleBrain()).setPersonality(personality).setPreferences(preferences).build()
        val cape = checkNotNull(context.world.botManager.clanRegistry.capeFor(bot.username))
        val gear = kit.gear + (Equipment.CAPE to Item(cape))
        bot.loginForEvent {
            it.applyEventKit(BotEventParticipant(0, position) { true }, kit.levels, gear, kit.supplies, outfit = null)
            it.spellbook = kit.spellbook
        }
        return bot
    }

    private fun freeName(): String {
        val free = names.first { !world.playerMap.containsKey(it) && !world.logoutService.isSavePending(it) }
        names.remove(free)
        return free
    }

    /**
     * Sends [bot] at [enemy], the way a patrol does.
     */
    fun fight(bot: Bot, enemy: Bot): CombatBotScript {
        val session = PkBotScript.forEvent(bot, BotEventParticipant(0, bot.position) { true }, PkPatrolArea.at(bot.position))
        val script = CombatBotScript(bot, enemy, pkSession = session, allowPlayerRetargeting = false)
        bot.scriptStack.pushHead(script)
        return script
    }

    /**
     * Logs [bots] out without a word.
     */
    fun leave(vararg bots: Bot) = bots.forEach {
        if (it.state == EntityState.ACTIVE) it.forceLogout()
        names.addLast(it.username)
    }
}

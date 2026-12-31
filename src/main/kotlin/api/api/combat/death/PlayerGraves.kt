package api.combat.death

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.combat.death.DeathHookHandler.deathItems
import api.predef.*
import api.predef.ext.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import engine.controllers.Controllers.inWilderness
import engine.controllers.WildernessDitch
import game.player.QuestJournalInterface
import engine.coins.CoinLedger
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.item.IndexedItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GraveObject
import io.luna.game.model.`object`.ObjectType
import io.luna.game.task.Task
import io.luna.net.msg.out.PositionHintMessageWriter
import io.luna.util.parser.impl.ImportedNpcs
import kotlin.math.abs

/**
 * The graves of players. A player who dies to a monster or another cause outside the Wilderness finds their lost items
 * in a grave where they died. Only they can take from it, for [DURATION_TICKS] ticks of time spent online. Items that
 * are still inside when the time ends, or when a later death makes a new grave, drop to the floor at its place with the
 * same owner, lifetime and visibility as items lost on death.
 *
 * The items and the time left are a persistent attribute of the owner, so they are saved in one piece with their
 * containers. The object that marks the grave is added at login and removed at logout.
 *
 * Deaths to players, deaths in the Wilderness and deaths of bots make no grave. A developer who is logged in through a
 * client is a player here, although the server holds them as a [io.luna.game.model.mob.bot.Bot].
 *
 * @author cbartram
 */
object PlayerGraves {

    /**
     * How long a grave lasts, which is 15 minutes.
     */
    const val DURATION_TICKS = 1500

    /**
     * The ticks left at which the owner is warned.
     */
    private val WARNINGS = mapOf(500 to "5 minutes", 100 to "1 minute")

    /**
     * How far north of the surface the underground areas are.
     */
    private const val UNDERGROUND_OFFSET = 6400

    /**
     * The most item lines that the check of a grave shows.
     */
    private const val CHECK_LINES = 90

    /**
     * The wooden cross of the 377 cache, which marks a grave when the cache has no grave of its own.
     */
    const val CROSS_OBJECT = 5169

    /**
     * The Old School NPC that the grave of the cache looks like.
     */
    private const val GRAVE_NPC = 9856

    /**
     * The object that marks a grave: the imported one if the cache has it, else [CROSS_OBJECT]. The first option of
     * either one checks the grave, and the second takes from it.
     */
    val graveObject: Int by lazy {
        val imported = ImportedNpcs.grave(GRAVE_NPC)
        // The number of an object that the cache does not have is out of the bounds of the definitions.
        val definition = imported.let {
            if (it.isPresent) runCatching { GameObjectDefinition.ALL.get(it.asInt).orElse(null) }.getOrNull() else null
        }
        if (definition?.name == "Grave") imported.asInt else CROSS_OBJECT
    }

    /**
     * The saved grave. It is a plain JSON object, so that a server that knows nothing of graves keeps it in the save.
     */
    var Player.graveData by Attr.nullableObj(JsonObject::class).persist("grave")

    private var Player.graveMarker by Attr.nullableObj(GraveObject::class)
    private var Player.graveTask by Attr.nullableObj(Task::class)
    private var Player.graveIsNew by Attr.boolean()

    /**
     * What a grave holds.
     *
     * @property position Where the grave stands.
     * @property ticks How many ticks of online time are left.
     * @property items The items inside, the most valuable first.
     */
    class Grave(val position: Position, val ticks: Int, val items: List<Item>)

    /**
     * Whether a death of [victim] to [source] puts the lost items into a grave.
     */
    fun appliesTo(victim: Player, source: Mob?): Boolean =
        !victim.isRealBot() && (source === victim || source !is Player) && !victim.inWilderness()

    /**
     * Returns the grave of [player], or `null` if they have none.
     */
    fun read(player: Player): Grave? {
        val data = player.graveData ?: return null
        val items = data.getAsJsonArray("items").map {
            Attr.gson().fromJson(it, IndexedItem::class.java).toItem()
        }
        // A grave on a tile of the Wilderness Ditch stands beside it.
        val position = WildernessDitch.clear(Position(data["x"].asInt, data["y"].asInt, data["z"].asInt))
        return Grave(position, data["ticks"].asInt, items)
    }

    /**
     * The coins that lie in a grave, which are still the player's.
     */
    private fun coins(items: List<Item>?): Long = items.orEmpty().filter { it.id == 995 }.sumOf { it.amount.toLong() }

    private fun write(player: Player, position: Position, ticks: Int, items: List<Item>) {
        CoinLedger.live.observed(player, coins(items) - coins(read(player)?.items))
        val data = JsonObject()
        data.addProperty("x", position.x)
        data.addProperty("y", position.y)
        data.addProperty("z", position.z)
        data.addProperty("ticks", ticks)
        // Through text, because the item adapter cannot write into a JSON tree.
        val list = items.mapIndexed { index, item -> Attr.gson().toJson(item.withIndex(index), IndexedItem::class.java) }
        data.add("items", JsonParser.parseString(list.joinToString(",", "[", "]")))
        player.graveData = data
    }

    /**
     * Puts the [items] that [player] lost into a new grave where they died. An older grave drops what it holds first.
     * Nothing changes if there are no items.
     */
    fun bury(player: Player, items: List<Item>) {
        if (items.isEmpty()) return
        val old = read(player)
        remove(player)
        if (old != null) {
            drop(player, old)
            player.sendMessage("Your old grave has collapsed. What was in it is on the ground where it stood.")
        }
        write(player, graveTile(player), DURATION_TICKS, items)
        player.graveIsNew = true
        // The old items are in the world now, so the save must not hold them any longer.
        if (old != null) player.save()
    }

    /**
     * Where a grave of [player] stands. A private area is gone once its owner leaves it, so the grave stands where the
     * area puts them back. A tile with scenery on it is passed over for a free one beside it.
     */
    private fun graveTile(player: Player): Position {
        val map = player.dynamicMap
        val death = map?.getRecoveryPosition(player) ?: player.position
        val tiles = listOf(death) + Direction.ALL_EXCEPT_NONE
            .filter { player.world.collisionManager.traversable(death, EntityType.PLAYER, it) }
            .map { death.translate(1, it) }
        return tiles.firstOrNull { tile ->
            player.world.objects.findAll(tile).noneMatch {
                it !is GraveObject && (it.objectType == ObjectType.DEFAULT || it.objectType == ObjectType.DIAGONAL_DEFAULT)
            }
        } ?: death
    }

    /**
     * Drops the items of [grave] to the floor, visible at first to [player] alone.
     */
    private fun drop(player: Player, grave: Grave) {
        val view = ChunkUpdatableView.localView(player)
        for (item in grave.items.flatMap { PlayerDeathItems.fallApart(it) }) {
            if (item.amount <= 0) continue
            // Only a stackable item lies on the ground as one pile.
            val piles = if (item.itemDef.isStackable) listOf(item.amount) else List(item.amount) { 1 }
            for (amount in piles) {
                val groundItem = DeathGroundItem(player.context, item.id, amount, grave.position, view, player)
                player.world.addItem(groundItem)
                player.deathItems += groundItem
            }
        }
    }

    /**
     * Tells [player] where the grave of their last death is, once they are back at the respawn point, and marks it.
     */
    fun respawned(player: Player) {
        // A bot never has a grave, and reading would add an empty one to its save.
        if (player.isRealBot()) return
        val grave = read(player) ?: return
        appear(player)
        if (player.graveIsNew) {
            player.graveIsNew = false
            player.sendMessage("Your items are in a grave ${describe(player.position, grave.position)}.")
            player.sendMessage("You have ${timeText(grave.ticks)} to take them. The time stops while you are logged out.")
        }
    }

    /**
     * Marks the grave of [player] in the world and starts its timer. This does nothing without a grave.
     */
    fun appear(player: Player) {
        val grave = read(player) ?: return
        unmark(player)
        val marker = GraveObject(player.context, graveObject, grave.position, player)
        player.world.objects.register(marker)
        player.graveMarker = marker
        player.queue(PositionHintMessageWriter(grave.position, 120))
        val task = object : Task(false, 1) {
            override fun execute() {
                if (player.graveTask !== this) cancel() else tick(player)
            }
        }
        player.graveTask = task
        player.world.schedule(task)
    }

    /**
     * Tells [player] at login about the grave that waits for them.
     */
    fun loggedIn(player: Player) {
        if (player.isRealBot()) return
        val grave = read(player) ?: return
        appear(player)
        player.sendMessage("Your grave is ${describe(player.position, grave.position)}. " +
                "It collapses in ${timeText(grave.ticks)}.")
    }

    /**
     * Counts one tick of the grave of [player] down. The time stands still while they are dead.
     */
    fun tick(player: Player) {
        val data = player.graveData
        if (data == null) {
            unmark(player)
            return
        }
        if (player.health < 1) return
        val ticks = data["ticks"].asInt - 1
        if (ticks <= 0) {
            val grave = read(player)!!
            remove(player)
            drop(player, grave)
            player.sendMessage("Your grave has collapsed. What was in it is on the ground where it stood.")
            player.save()
            return
        }
        // A save that is being written may hold the old object, so it is replaced and never changed.
        player.graveData = JsonObject().also { next ->
            data.entrySet().forEach { (key, value) -> next.add(key, value) }
            next.addProperty("ticks", ticks)
        }
        WARNINGS[ticks]?.let { player.sendMessage("@red@Your grave collapses in $it.") }
    }

    /**
     * Takes the grave of [player] out of the world, but keeps what it holds. This is for a player who logs out.
     */
    fun unmark(player: Player) {
        player.graveTask?.cancel()
        player.graveTask = null
        player.graveMarker?.let {
            player.world.objects.unregister(it)
            player.graveMarker = null
        }
    }

    /**
     * Removes the grave of [player] with the hint that points at it.
     */
    private fun remove(player: Player) {
        if (player.graveData == null) return
        unmark(player)
        CoinLedger.live.observed(player, -coins(read(player)?.items))
        player.graveData = null
        player.queue(PositionHintMessageWriter(null))
    }

    /**
     * Gives [player] everything from their grave that fits into their inventory. The rest stays inside.
     */
    fun loot(player: Player) {
        val grave = read(player) ?: return
        if (player.health < 1) return
        val left = ArrayList<Item>()
        for (item in grave.items) {
            val amount = player.inventory.computeAddableAmount(item)
            val taken = amount > 0 && player.inventory.add(item.withAmount(amount))
            if (!taken) left += item
            else if (amount < item.amount) left += item.withAmount(item.amount - amount)
        }
        if (left.isEmpty()) {
            remove(player)
            player.sendMessage("You take everything from your grave.")
        } else {
            write(player, grave.position, grave.ticks, left)
            player.sendMessage("Your inventory is full. The rest stays in your grave.")
        }
    }

    /**
     * Shows [player] what their grave holds and how long it lasts.
     */
    fun check(player: Player) {
        val grave = read(player) ?: return
        val journal = QuestJournalInterface("Your grave")
        journal.addLine("Time left: ${timeText(grave.ticks)}")
        journal.newLine()
        val amounts = LinkedHashMap<String, Long>()
        for (item in grave.items) {
            amounts.merge(item.itemDef.name, item.amount.toLong(), Long::plus)
        }
        amounts.entries.take(CHECK_LINES).forEach { (name, amount) -> journal.addLine("$amount x $name") }
        if (amounts.size > CHECK_LINES) journal.addLine("and ${amounts.size - CHECK_LINES} more")
        player.overlays.open(journal)
    }

    /**
     * Says where [grave] is for somebody who stands at [from].
     */
    fun describe(from: Position, grave: Position): String {
        fun surface(y: Int) = if (y >= UNDERGROUND_OFFSET) y - UNDERGROUND_OFFSET else y
        val east = grave.x - from.x
        val north = surface(grave.y) - surface(from.y)
        val distance = maxOf(abs(east), abs(north))
        val ns = if (north > distance / 3) "north" else if (north < -distance / 3) "south" else ""
        val ew = if (east > distance / 3) "east" else if (east < -distance / 3) "west" else ""
        val where = if (distance == 0) "right here" else
            "$distance ${if (distance == 1) "tile" else "tiles"} ${listOf(ns, ew).filter { it.isNotEmpty() }.joinToString(" ")} of here"
        val level = when {
            grave.y >= UNDERGROUND_OFFSET && from.y < UNDERGROUND_OFFSET -> ", underground"
            grave.z > from.z -> ", upstairs"
            else -> ""
        }
        return where + level
    }

    /**
     * The time of [ticks] ticks in minutes and seconds.
     */
    fun timeText(ticks: Int): String {
        val seconds = (ticks * 3 + 4) / 5
        val minutes = seconds / 60
        val rest = seconds % 60
        val minuteText = "$minutes ${if (minutes == 1) "minute" else "minutes"}"
        return when {
            minutes == 0 -> "$rest seconds"
            rest == 0 -> minuteText
            else -> "$minuteText $rest seconds"
        }
    }
}

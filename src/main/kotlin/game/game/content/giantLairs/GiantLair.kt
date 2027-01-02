package game.content.giantLairs

import api.bot.isRealBot
import api.collectionlog.CollectionLog
import api.drops.BossLootBroadcast
import api.drops.DropTableHandler
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.ext.addItem
import api.predef.ext.addObject
import api.predef.ext.animation
import api.predef.ext.scheduleOnce
import api.predef.itemName
import engine.bot.speech.BotReactions
import game.content.privateLair.LairCopy
import game.content.privateLair.PrivateLair
import game.player.Animations
import game.player.Sound
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.DeathGroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import java.util.WeakHashMap

/**
 * The private lair of a giant, with a gate and a chest for the same key.
 *
 * The key unlocks the gate once and for all, and stays with the player. The chest opens once after each kill, which uses
 * the key up and counts as the kill. Trying the chest also calls the giant back, whether it opens or not, so that
 * somebody without a key can fight on for one. The loot of the chest is the `chest_drops` of the giant in
 * `data/game/def/npcs/drops`.
 *
 * @author cbartram
 */
abstract class GiantLair : PrivateLair() {

    companion object {

        /**
         * Ticks from trying the chest until the giant is back.
         */
        const val RETURN_TICKS = 15

        /**
         * How long the giant attacks by itself after somebody has come in, in ticks. This is the ten minutes after which
         * monsters lose interest everywhere.
         */
        const val INTEREST_TICKS = 1000

        /**
         * From which price on a bot is excited about an item out of the chest.
         */
        private const val RARE_PRICE = 10_000
    }

    /**
     * What happens in one copy.
     */
    private class Visit {

        /**
         * The giant, also after its death.
         */
        lateinit var giant: Npc

        /**
         * Whether the chest has been opened since the giant came.
         */
        var looted = false

        /**
         * Whether the giant is on its way back.
         */
        var returning = false

        /**
         * The shut chest, while an open one stands in its place.
         */
        var shutChest: GameObject? = null
    }

    private val visits = HashMap<LairCopy, Visit>()

    /**
     * The copy in which each giant lives, also for a while after everybody has left it.
     */
    private val homes = WeakHashMap<Npc, LairCopy>()

    /**
     * Who lives here.
     */
    abstract val boss: CountedBoss

    /**
     * The number of the giant in the cache.
     */
    abstract val npc: Int

    /**
     * Where the giant appears, as the south western tile of its feet in the real lair.
     */
    abstract val spawn: Position

    /**
     * The item that opens the gate and the chest.
     */
    abstract val key: Int

    /**
     * The object that stands in the place of the chest from its loot until the return of the giant, or `null` if the chest
     * always looks the same.
     */
    open val openChest: Int? get() = null

    /**
     * What a player reads who tries the chest.
     */
    abstract val chestMessage: String

    /**
     * Whether a player has unlocked the gate. It has to be saved.
     */
    abstract var Player.gateUnlocked: Boolean

    /**
     * Returns whether the giant and a player on the tile [real] of the real lair leave each other alone.
     */
    open fun isSafe(real: Position): Boolean = false

    /**
     * Called when the giant has come to [copy], on the first time and on every return.
     */
    open fun arrived(copy: LairCopy, giant: Npc) {}

    override fun controller(player: Player, copy: LairCopy): GiantLairController = GiantLairController(player, copy, this)

    override fun opened(copy: LairCopy) {
        val visit = Visit()
        visits[copy] = visit
        callGiant(copy, visit)
    }

    override fun closed(copy: LairCopy) {
        visits.remove(copy)
    }

    /**
     * Returns the living giant in [copy], or `null` if it is dead.
     */
    fun giantIn(copy: LairCopy): Npc? =
        visits[copy]?.giant?.takeIf { it.isAlive && it.state == EntityState.ACTIVE }

    /**
     * Returns whether [giant] can fight [target] where it stands, which has to be in the same copy. A giant that somebody
     * called without a lair can fight everywhere.
     */
    fun canFight(giant: Npc, target: Mob): Boolean {
        val home = homes[giant] ?: return true
        val real = home.real(target.position) ?: return false
        return !isSafe(real)
    }

    /**
     * Whether the chest in [copy] would open for a key now.
     */
    fun isChestReady(copy: LairCopy): Boolean = visits[copy]?.let { !it.giant.isAlive && !it.looted } == true

    /**
     * Returns whether the gate would let [player] in.
     */
    fun canEnter(player: Player): Boolean = player.gateUnlocked || player.inventory.contains(key)

    /**
     * Answers a click of [player] on the gate outside.
     */
    fun knock(player: Player) {
        when {
            !canEnter(player) -> {
                player.playSound(Sound.LOCKED)
                player.sendMessage("The gate is locked shut.")
            }
            player.isBot -> enter(player)
            else -> player.newDialogue().options("Enter ${boss.title}'s lair.", {
                it.overlays.closeWindows()
                enter(it)
            }, "Stay outside.", { it.overlays.closeWindows() }).open()
        }
    }

    /**
     * Takes [player] in, and unlocks the gate for good on the first time.
     */
    private fun enter(player: Player) {
        if (!canEnter(player)) return
        if (!player.gateUnlocked) {
            player.gateUnlocked = true
            player.sendMessage("Your key fits the gate, causing it to swing open.")
        }
        open(player)
    }

    /**
     * Answers a click of [player] on the way out, after a question unless they are [quick].
     */
    fun exit(player: Player, quick: Boolean = false) {
        if (quick || player.isBot) return leave(player)
        player.newDialogue().options("Exit the lair.", {
            it.overlays.closeWindows()
            leave(it)
        }, "Stay.", { it.overlays.closeWindows() }).open()
    }

    private fun leave(player: Player) = LairCopy.of(player)?.leave(player) ?: player.move(outside)

    /**
     * Sends the giant in the copy of [player] after them, unless it is busy, they are out of its reach, or they have been
     * in there for [ticks] ticks and it has lost interest. Called every tick.
     */
    internal fun watch(copy: LairCopy, player: Player, ticks: Int) {
        val giant = giantIn(copy) ?: return
        val safe = copy.real(player.position)?.let(::isSafe) != false
        if (safe) {
            if (giant.combat.target === player) giant.combat.target = null
        } else if (giant.combat.target == null && ticks <= INTEREST_TICKS && player.isAlive) {
            giant.combat.attack(player)
        }
    }

    /**
     * Answers a click of [player] on the [chest].
     */
    fun search(player: Player, chest: GameObject) {
        val copy = LairCopy.of(player) ?: return
        val visit = visits[copy] ?: return
        if (visit.giant.isAlive) {
            player.sendMessage("You can't loot the chest whilst ${boss.title} is still attacking you!")
            return
        }
        if (!visit.returning) player.sendMessage(chestMessage)
        if (visit.looted) {
            player.sendMessage("The chest is empty.")
        } else if (player.inventory.remove(Item(key))) {
            visit.looted = true
            loot(player, chest)
            openChest?.let {
                visit.shutChest = chest
                replace(chest, it)
            }
        } else {
            player.playSound(Sound.LOCKED)
            player.sendMessage("You need a ${itemName(key)} to open this chest.")
        }
        if (!visit.returning) {
            visit.returning = true
            player.world.scheduleOnce(RETURN_TICKS) { if (!copy.isClosed) callGiant(copy, visit) }
        }
    }

    /**
     * Puts an object of the number [id] where [chest] stands.
     */
    private fun replace(chest: GameObject, id: Int) {
        chest.world.addObject(GameObject.createDynamic(chest.context, id, chest.position, chest.objectType,
                                                       chest.direction, ChunkUpdatableView.globalView()))
    }

    /**
     * Puts a new giant into [copy].
     */
    protected open fun createGiant(copy: LairCopy): Npc = copy.spawn(npc, spawn)

    private fun callGiant(copy: LairCopy, visit: Visit) {
        visit.giant = createGiant(copy).also { it.combat.retreatPolicy = RetreatPolicy.NONE }
        homes[visit.giant] = copy
        visit.shutChest?.let { replace(it, it.id) }
        visit.shutChest = null
        visit.looted = false
        visit.returning = false
        arrived(copy, visit.giant)
    }

    /**
     * Rolls the loot of the [chest] and spills it at the feet of [player].
     */
    private fun loot(player: Player, chest: GameObject) {
        player.animation(Animations.PICKPOCKET)
        player.playSound(Sound.CHEST_OPEN)
        player.sendMessage("The loot spills out as you open the chest.")
        KillCounts.record(player, boss)
        if (player.isEventBot) return
        val items = DropTableHandler.getChestTable(npc)?.roll(player, chest).orEmpty()
        val view = ChunkUpdatableView.localView(player)
        for (item in items) {
            player.world.addItem(DeathGroundItem(player.context, item.id, item.amount, player.position, view, player))
            CollectionLog.received(player, boss, item)
        }
        // Nobody else is in here, so those in front of the gate hear of it.
        BossLootBroadcast.announce(player, boss.title, outside, items)
        if (player.isRealBot()) {
            items.firstOrNull { player.world.economy.getPrice(it.id) > RARE_PRICE }
                ?.let { BotReactions.reactToRareDrop(player, it) }
        }
    }
}

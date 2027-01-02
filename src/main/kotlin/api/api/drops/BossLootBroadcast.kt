package api.drops

import api.bot.isRealBot
import api.bot.social.BotNoticeLines
import api.predef.*
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * Tells the players around a dead boss what it dropped for one of the players who fought it.
 *
 * Boss loot is only visible to its owner at first, so this lets everybody who shared the fight see what was received.
 *
 * @author cbartram
 */
object BossLootBroadcast {

    /**
     * How far from the boss players still hear of its loot, in tiles. It is wider than the view of a player, so that it
     * covers a whole boss lair.
     */
    const val RADIUS = 32

    private const val COLOR = "@dre@"

    /**
     * Sends the loot of [boss] to every player within [RADIUS] tiles of it, except [owner] and autonomous bots. Does
     * nothing if [boss] is not a boss or dropped nothing.
     *
     * @param owner The player who owns the loot, which can be a bot.
     * @param boss The dead NPC, still at the position where it died.
     * @param loot Everything that was dropped for [owner].
     */
    fun announce(owner: Player, boss: Npc, loot: List<Item>) {
        if (boss.isBoss) announce(boss.world, owner, boss.def().name, boss.position, loot)
    }

    /**
     * Sends the loot of a boss to every player within [RADIUS] tiles of [position], except [owner] and autonomous bots.
     * Does nothing if there is no loot. This is for loot that does not fall where the boss died, such as that of a chest.
     *
     * @param owner The player who owns the loot, which can be a bot.
     * @param boss The name of the boss.
     * @param position Where the loot is.
     * @param loot Everything that [owner] got.
     */
    fun announce(owner: Player, boss: String, position: Position, loot: List<Item>) =
        announce(owner.world, owner, boss, position, loot)

    private fun announce(world: World, owner: Player, boss: String, position: Position, loot: List<Item>) {
        if (loot.isEmpty()) return
        val listeners = world.locator.findPlayers(position, RADIUS) { it != owner && !it.isRealBot() }
        if (listeners.isEmpty()) return
        val lines = lines(owner.username, boss, loot)
        for (player in listeners) {
            lines.forEach { player.sendMessage(it) }
        }
    }

    /**
     * Builds the chatbox lines that name [loot]. Drops of the same item are added up.
     */
    internal fun lines(owner: String, boss: String, loot: List<Item>): List<String> {
        val amounts = LinkedHashMap<Int, Long>()
        for (item in loot) amounts.merge(item.id, item.amount.toLong(), Long::plus)
        val items = amounts.entries.joinToString(", ") { (id, amount) ->
            if (amount == 1L) itemName(id) else "${numF(amount)} x ${itemName(id)}"
        }
        return BotNoticeLines.wrap("$owner received loot from $boss: $items.", firstPrefix = "").map { COLOR + it }
    }
}

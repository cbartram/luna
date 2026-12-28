package api.collectionlog

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import game.content.barrows.BarrowsRewardData
import game.content.fightCave.FightCave
import game.player.QuestJournalInterface
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * The special drops of bosses and Barrows that each player has received, saved with their character. Only loot that the
 * game hands to its owner counts, so an item that was traded, bought or picked up from somebody else never does.
 *
 * As in Old School, the log follows the item: one that several bosses drop is found on the pages of all of them.
 *
 * @author cbartram
 */
object CollectionLog {

    /**
     * The entries of the page of one boss.
     *
     * @property command What a player types behind `::log` to open the page.
     * @property items The ids of the items of the page: what Old School lists for the boss, as far as Luna drops it.
     */
    class Page(val command: String, val items: List<Int>)

    /**
     * The pages in the order of the overview.
     */
    val PAGES: Map<CountedBoss, Page> = CountedBoss.entries.associateWith { pageOf(it) }

    /**
     * The received amounts by [CountedBoss.key] and item id. A new object replaces it on every entry, so that a save
     * which is being written never changes. Item ids stay the same in every newer cache.
     *
     * The name of this class is part of the save, as a saved attribute is keyed by `key@class name`. Renaming or moving
     * it, or [CollectionLog], drops the logs of all players.
     */
    data class Log(val bosses: Map<String, Map<Int, Int>> = emptyMap())

    private var Player.savedLog by Attr.obj { Log() }.persist("collection_log")

    private fun pageOf(boss: CountedBoss): Page = when (boss) {
        CountedBoss.BARROWS -> Page("barrows", BarrowsRewardData.uniqueItems.values.flatten() + 4740) // Bolt rack
        CountedBoss.CHAOS_ELEMENTAL -> Page("chaos", listOf(7963, 7158)) // Dragon pickaxe, dragon 2h sword
        // Seers ring, mud battlestaff, dragon axe
        CountedBoss.DAGANNOTH_PRIME -> Page("prime", listOf(6731, 6562, 6739))
        // Berserker ring, warrior ring, dragon axe
        CountedBoss.DAGANNOTH_REX -> Page("rex", listOf(6737, 6735, 6739))
        // Archers ring, seercull, dragon axe
        CountedBoss.DAGANNOTH_SUPREME -> Page("supreme", listOf(6733, 6724, 6739))
        CountedBoss.GIANT_MOLE -> Page("mole", listOf(7416, 7418)) // Mole claw, mole skin
        // Dragon chainbody, dragon 2h sword, dragon pickaxe
        CountedBoss.KALPHITE_QUEEN -> Page("kq", listOf(3140, 7158, 7963))
        CountedBoss.KING_BLACK_DRAGON -> Page("kbd", listOf(7963)) // Dragon pickaxe
        CountedBoss.SCURRIUS -> Page("scurrius", listOf(7959)) // Scurrius' spine
        CountedBoss.TZTOK_JAD -> Page("jad", listOf(FightCave.FIRE_CAPE))
    }

    /**
     * Returns how many of the item [id] are in the log of [player].
     */
    fun count(player: Player, id: Int): Int =
        player.savedLog.bosses.values.sumOf { (it[id] ?: 0).toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /**
     * Enters [item], which the death of [victim] gave to [owner]. Does nothing unless the owner is a player and the
     * victim a counted boss.
     */
    fun looted(owner: Mob?, victim: Npc, item: Item) {
        if (owner !is Player) return
        received(owner, CountedBoss.of(victim.id) ?: return, item)
    }

    /**
     * Enters [item], which [player] has just received from [boss], if it is on the page of the boss. A player is told
     * about an item that is new to their log. Autonomous bots collect without a message, event bots not at all.
     */
    fun received(player: Player, boss: CountedBoss, item: Item) {
        if (player.isEventBot || item.id !in PAGES.getValue(boss).items) return
        val isNew = count(player, item.id) == 0
        val bosses = player.savedLog.bosses
        val page = bosses[boss.key].orEmpty()
        val total = minOf((page[item.id] ?: 0).toLong() + item.amount, Int.MAX_VALUE.toLong()).toInt()
        player.savedLog = Log(bosses + (boss.key to (page + (item.id to total))))
        if (isNew && !player.isRealBot()) {
            player.sendMessage("New item added to your collection log: @red@${itemName(item.id)}@bla@.")
        }
    }

    /**
     * Opens the overview of the log of [player], or the page that [name] names.
     */
    fun show(player: Player, name: String = "") {
        if (name.isBlank()) {
            showOverview(player)
            return
        }
        val wanted = name.trim().replace('_', ' ')
        val boss = PAGES.entries.firstOrNull { (boss, page) ->
            listOf(page.command, boss.title, boss.key.replace('_', ' ')).any { it.equals(wanted, ignoreCase = true) }
        }?.key
        if (boss == null) {
            player.sendMessage("There is no collection log page called '$wanted'. Type ::log for the list.")
            return
        }
        showPage(player, boss)
    }

    private fun showOverview(player: Player) {
        val all = PAGES.values.flatMap { it.items }.distinct()
        val journal = QuestJournalInterface("@dbl@Collection log")
        journal.addLine("Items found: @dre@${all.count { count(player, it) > 0 }}/${all.size}")
        journal.addLine("Type ::log and a name for its page.")
        journal.newLine()
        for ((boss, page) in PAGES) {
            val found = page.items.count { count(player, it) > 0 }
            journal.addLine("${boss.title}: @dre@$found/${page.items.size}@bla@ (::log ${page.command})")
        }
        player.overlays.open(journal)
    }

    private fun showPage(player: Player, boss: CountedBoss) {
        val items = PAGES.getValue(boss).items
        val journal = QuestJournalInterface("@dbl@${boss.title}")
        val counter = if (boss == CountedBoss.BARROWS) "Chests opened" else "Kills"
        journal.addLine("$counter: @dre@${numF(KillCounts.get(player, boss))}")
        journal.addLine("Items found: @dre@${items.count { count(player, it) > 0 }}/${items.size}")
        journal.newLine()
        for (id in items) {
            val amount = count(player, id)
            journal.addLine(if (amount > 0) "@dbl@${itemName(id)}: @dre@${numF(amount)}" else "@red@${itemName(id)}")
        }
        player.overlays.open(journal)
    }
}

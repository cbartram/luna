package api.collectionlog

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.killcount.CountedBoss
import api.killcount.KillCounts
import api.predef.*
import game.content.barrows.BarrowsRewardData
import game.content.bryophyta.BryophytaLair
import game.content.fightCave.FightCave
import game.content.obor.OborLair
import game.content.treasureTrails.EasyTrailRewards
import game.content.treasureTrails.TrailCounts
import game.content.treasureTrails.TrailRewards
import game.content.treasureTrails.TrailTier
import game.player.QuestJournalInterface
import game.skill.magic.BryophytasStaff
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * The special drops of bosses and Barrows and the rewards of Treasure Trails that each player has received, saved with
 * their character. Only loot that the game hands to its owner counts, so an item that was traded, bought or picked up
 * from somebody else never does.
 *
 * As in Old School, the log follows the item: one that several bosses or trails give is found on all of their pages.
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
     * A page of Treasure Trail rewards.
     *
     * @property command What a player types behind `::log` to open the page.
     * @property title The heading of the page.
     * @property tier The level whose finished trails the page counts, or `null` for the rewards that all levels share.
     * @property items The ids of the items of the page: what Old School lists, as far as Luna gives it.
     */
    class TrailPage(val command: String, val title: String, val tier: TrailTier?, val items: List<Int>)

    /**
     * The boss pages in the order of the overview.
     */
    val PAGES: Map<CountedBoss, Page> = CountedBoss.entries.associateWith { pageOf(it) }

    private const val WIZARD_BOOTS = 2579

    /**
     * The Treasure Trail pages, which follow the boss pages in the overview. Wizard boots are listed for medium trails
     * only, though easy caskets give them too.
     */
    val TRAIL_PAGES: List<TrailPage> = listOf(
        TrailPage("easy", "Easy Treasure Trails", TrailTier.EASY,
                  EasyTrailRewards.rare.map { it.id } - WIZARD_BOOTS),
        TrailPage("medium", "Medium Treasure Trails", TrailTier.MEDIUM, TrailRewards.mediumRare.map { it.id }),
        TrailPage("hard", "Hard Treasure Trails", TrailTier.HARD, TrailRewards.hardRare.map { it.id }),
        TrailPage("shared", "Shared Trail rewards", null,
                  EasyTrailRewards.GOD_PAGES + EasyTrailRewards.FIRELIGHTERS))

    private val TRAIL_ITEMS: Set<Int> = TRAIL_PAGES.flatMap { it.items }.toSet()

    /**
     * The received amounts by [CountedBoss.key], or the level of a trail, and item id. A new object replaces it on every entry, so that a save
     * which is being written never changes. Item ids stay the same in every newer cache.
     *
     * The name of this class is part of the save, as a saved attribute is keyed by `key@class name`. Renaming or moving
     * it, or [CollectionLog], drops the logs of all players.
     */
    data class Log(val bosses: Map<String, Map<Int, Int>> = emptyMap())

    private var Player.savedLog by Attr.obj { Log() }.persist("collection_log")

    private fun pageOf(boss: CountedBoss): Page = when (boss) {
        // Claws of Callisto, tyrannical ring, voidwaker hilt, dragon pickaxe, dragon 2h sword
        CountedBoss.ARTIO -> Page("artio", listOf(8170, 8174, 8164, 7963, 7158))
        CountedBoss.BARROWS -> Page("barrows", BarrowsRewardData.uniqueItems.values.flatten() + 4740) // Bolt rack
        // Giant champion scroll last, which other giants drop too
        CountedBoss.BRYOPHYTA -> Page("bryophyta", listOf(BryophytasStaff.ESSENCE, BryophytaLair.MOSSY_KEY, 6800))
        // Claws of Callisto, tyrannical ring, voidwaker hilt, dragon pickaxe, dragon 2h sword
        CountedBoss.CALLISTO -> Page("callisto", listOf(8170, 8174, 8164, 7963, 7158))
        // Skull of Vet'ion, ring of the gods, voidwaker blade, dragon pickaxe, dragon 2h sword
        CountedBoss.CALVARION -> Page("calvarion", listOf(8155, 8160, 8166, 7963, 7158))
        CountedBoss.CHAOS_ELEMENTAL -> Page("chaos", listOf(7963, 7158)) // Dragon pickaxe, dragon 2h sword
        // Odium shard 2, malediction shard 2, fedora
        CountedBoss.CRAZY_ARCHAEOLOGIST -> Page("archaeologist", listOf(8149, 8153, 8055))
        // Odium shard 1, malediction shard 1
        CountedBoss.CHAOS_FANATIC -> Page("fanatic", listOf(8147, 8151))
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
        CountedBoss.OBOR -> Page("obor", listOf(OborLair.CLUB, OborLair.GIANT_KEY, 6800)) // And the scroll of the giants
        CountedBoss.SCURRIUS -> Page("scurrius", listOf(7959)) // Scurrius' spine
        // Fangs of Venenatis, treasonous ring, voidwaker gem, dragon pickaxe, dragon 2h sword
        CountedBoss.SPINDEL -> Page("spindel", listOf(8172, 8176, 8168, 7963, 7158))
        CountedBoss.TZTOK_JAD -> Page("jad", listOf(FightCave.FIRE_CAPE))
        CountedBoss.VENENATIS -> Page("venenatis", listOf(8172, 8176, 8168, 7963, 7158)) // The same as Spindel.
        // The skull, the dragon weapons, the Voidwaker blade and the ring of the gods.
        CountedBoss.VETION -> Page("vetion", listOf(8155, 7158, 7963, 8166, 8160))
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
        if (item.id !in PAGES.getValue(boss).items) return
        enter(player, boss.key, item)
    }

    /**
     * Enters [item], which [player] has just received for finishing a trail of [tier], if it is on any Treasure Trail
     * page. Who is told is the same as for the loot of a boss.
     */
    fun received(player: Player, tier: TrailTier, item: Item) {
        if (item.id !in TRAIL_ITEMS) return
        enter(player, "${tier.name.lowercase()}_trails", item)
    }

    private fun enter(player: Player, key: String, item: Item) {
        if (player.isEventBot) return
        val isNew = count(player, item.id) == 0
        val bosses = player.savedLog.bosses
        val page = bosses[key].orEmpty()
        val total = minOf((page[item.id] ?: 0).toLong() + item.amount, Int.MAX_VALUE.toLong()).toInt()
        player.savedLog = Log(bosses + (key to (page + (item.id to total))))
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
        val trail = TRAIL_PAGES.firstOrNull { page ->
            listOf(page.command, page.title).any { it.equals(wanted, ignoreCase = true) }
        }
        if (trail != null) {
            showTrailPage(player, trail)
            return
        }
        if (boss == null) {
            player.sendMessage("There is no collection log page called '$wanted'. Type ::log for the list.")
            return
        }
        showPage(player, boss)
    }

    private fun showOverview(player: Player) {
        val all = (PAGES.values.flatMap { it.items } + TRAIL_ITEMS).distinct()
        val journal = QuestJournalInterface("@dbl@Collection log")
        journal.addLine("Items found: @dre@${all.count { count(player, it) > 0 }}/${all.size}")
        journal.addLine("Type ::log and a name for its page.")
        journal.newLine()
        for ((boss, page) in PAGES) {
            journal.addLine(overviewLine(player, boss.title, page.command, page.items))
        }
        for (page in TRAIL_PAGES) {
            journal.addLine(overviewLine(player, page.title, page.command, page.items))
        }
        player.overlays.open(journal)
    }

    private fun overviewLine(player: Player, title: String, command: String, items: List<Int>): String {
        val found = items.count { count(player, it) > 0 }
        return "$title: @dre@$found/${items.size}@bla@ (::log $command)"
    }

    private fun showPage(player: Player, boss: CountedBoss) {
        val counter = if (boss.counter == "chest") "Chests opened" else "Kills"
        openPage(player, boss.title, "$counter: @dre@${numF(KillCounts.get(player, boss))}",
                 PAGES.getValue(boss).items)
    }

    private fun showTrailPage(player: Player, page: TrailPage) {
        val completed = page.tier?.let { "Clues completed: @dre@${numF(TrailCounts.get(player, it))}" }
        openPage(player, page.title, completed, page.items)
    }

    private fun openPage(player: Player, title: String, counter: String?, items: List<Int>) {
        val journal = QuestJournalInterface("@dbl@$title")
        if (counter != null) journal.addLine(counter)
        journal.addLine("Items found: @dre@${items.count { count(player, it) > 0 }}/${items.size}")
        journal.newLine()
        for (id in items) {
            val amount = count(player, id)
            journal.addLine(if (amount > 0) "@dbl@${itemName(id)}: @dre@${numF(amount)}" else "@red@${itemName(id)}")
        }
        player.overlays.open(journal)
    }
}

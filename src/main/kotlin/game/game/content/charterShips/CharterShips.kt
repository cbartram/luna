package game.content.charterShips

import api.predef.ext.*
import game.content.quests.QuestGates
import game.content.sailing.Sailing
import game.npc.spawn.GeneralStore
import game.obj.entrances.Entrances
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder.DialogueOption
import io.luna.game.model.mob.dialogue.Expression
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Trader Stan's charter ships. Any member of the crew sells a trip to every other [CharterPort].
 *
 * @author cbartram
 */
object CharterShips {

    /**
     * The name of the shop that the crew runs at every port.
     */
    const val SHOP = "Trader Stan's Trading Post"

    /**
     * The option that asks for a trip.
     */
    const val CHARTER = "I'd like to charter a ship."

    /**
     * The option that shows the next ports, because a dialogue has room for five options.
     */
    const val MORE = "More destinations..."

    private const val PORTS_PER_PAGE = 4

    /**
     * How long a trip takes, in ticks.
     */
    const val SAIL_TICKS = 5

    /**
     * The Old School numbers of the crew.
     */
    val CREW_NUMBERS = intArrayOf(1331, 1334)

    /**
     * The numbers of the crew in the cache.
     */
    val CREW: Set<Int> by lazy { CREW_NUMBERS.map { ImportedNpcs.npc(it) }.toSet() }

    /**
     * Returns the ports that ships from [from] sail to, as the crew lists them on each page.
     */
    fun pages(from: CharterPort): List<List<CharterPort>> =
        CharterPort.entries.filter { it != from }.chunked(PORTS_PER_PAGE)

    /**
     * Returns the option for a trip from [from] to [to].
     */
    fun option(from: CharterPort, to: CharterPort) = "${to.place} (${from.fareTo(to)} coins)"

    /**
     * Whether ships take [plr] to [port].
     */
    fun isOpen(plr: Player, port: CharterPort) = port.quest == null || QuestGates.passes(plr, port.quest)

    /**
     * Lets [plr] talk to [crew], who sells trips and goods.
     */
    fun talk(plr: Player, crew: Npc) {
        val port = CharterPort.near(crew.position)
        if (port == null) {
            GeneralStore.greet(plr, crew.id, SHOP)
            return
        }
        plr.newDialogue()
            .npc(crew.id, "Can I help you?")
            .options(CHARTER, { offerTrips(it, crew.id, port) },
                     "What are you selling?", { GeneralStore.open(it, SHOP) },
                     "Who are you?", { introduce(it, crew.id, port) },
                     "No thanks.", { it.newDialogue().player("No thanks.").open() })
            .open()
    }

    private fun introduce(plr: Player, crew: Int, port: CharterPort) {
        plr.newDialogue()
            .player(Expression.QUIZZICAL, "Who are you?")
            .npc(crew, "I'm one of Trader Stan's crew. We run the largest fleet of",
                 "trading ships that ever sailed the seven seas.")
            .npc(crew, "If you're in a hurry to get to a port, you can charter one",
                 "of our ships, as long as you can pay the fare.")
            .options(CHARTER, { offerTrips(it, crew, port) },
                     "Thanks for telling me.", { it.newDialogue().player("Thanks for telling me.").open() })
            .open()
    }

    private fun offerTrips(plr: Player, crew: Int, from: CharterPort) {
        plr.newDialogue()
            .npc(crew, "Certainly. Where would you like to go?")
            .then { showPage(it, crew, from, 0) }
            .open()
    }

    private fun showPage(plr: Player, crew: Int, from: CharterPort, page: Int) {
        val pages = pages(from)
        val options = pages[page].map { to -> DialogueOption(option(from, to)) { sail(it, crew, from, to) } } +
            DialogueOption(MORE) { showPage(it, crew, from, (page + 1) % pages.size) }
        plr.newDialogue().options(options).open()
    }

    /**
     * Takes the fare from [plr] and sails, or lets [crew] say why not.
     */
    internal fun sail(plr: Player, crew: Int, from: CharterPort, to: CharterPort) {
        if (plr.isLocked || !plr.isAlive || CharterPort.near(plr.position) != from) {
            return
        }
        if (!isOpen(plr, to)) {
            plr.newDialogue().npc(crew, "We can't take you to ${to.place} yet. There's a quest you",
                                  "need to finish first.").open()
            return
        }
        if (from.search.turnsAway(plr)) {
            plr.newDialogue().npc(crew, "Not with that rum in your bag. The customs officers", "would have our ship for it.").open()
            return
        }
        val fare = Item(Sailing.COINS, from.fareTo(to))
        if (plr.inventory.computeAmountForId(fare.id) < fare.amount || !plr.inventory.remove(fare)) {
            plr.newDialogue().player(Expression.SAD, "Oh dear, I don't actually seem to have enough money.").open()
            return
        }
        plr.overlays.closeWindows()
        Entrances.travel(plr, to.dock, "You pay ${fare.amount} coins and board the ship.", delay = SAIL_TICKS,
                         arrival = "The ship arrives at ${to.place}.")
    }
}

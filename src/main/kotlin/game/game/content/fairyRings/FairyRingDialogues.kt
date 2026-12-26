package game.content.fairyRings

import api.predef.ext.*
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder.DialogueOption
import io.luna.game.model.`object`.GameObject

/**
 * Chooses a fairy ring code in the chatbox: letter by letter, from the latest destinations, or from the travel log. The
 * chosen code goes to [FairyRings.travel].
 *
 * @author cbartram
 */
object FairyRingDialogues {

    const val ENTER_CODE = "Enter a code."
    const val RECENT = "Recent destinations."
    const val TRAVEL_LOG = "Travel log."
    const val NEVER_MIND = "Never mind."
    const val MORE = "More..."
    const val EMPTY_LOG_MESSAGE = "Your travel log is empty. Codes you travel to are written in it."

    /**
     * The letters on each of the three dials.
     */
    val DIALS = listOf("ABCD", "IJKL", "PQRS")

    /**
     * The most options a dialogue can show.
     */
    private const val MAX_OPTIONS = 5

    /**
     * How many of the latest destinations are offered.
     */
    private const val RECENT_CODES = MAX_OPTIONS - 1

    /**
     * Asks [plr] at [ring] how to choose a code.
     */
    fun configure(plr: Player, ring: GameObject) {
        if (!FairyRings.checkAccess(plr)) return
        plr.newDialogue()
            .options(ENTER_CODE, { dial(it, ring, "") },
                     RECENT, { recent(it, ring) },
                     TRAVEL_LOG, { travelLog(it, ring) },
                     NEVER_MIND, { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Turns the next dial, after the letters in [code].
     */
    private fun dial(plr: Player, ring: GameObject, code: String) {
        val options = DIALS[code.length].map { letter ->
            DialogueOption("$code$letter") { player ->
                val chosen = code + letter
                if (chosen.length < DIALS.size) dial(player, ring, chosen) else choose(player, ring, chosen)
            }
        }
        show(plr, options + DialogueOption(NEVER_MIND) { it.overlays.closeWindows() })
    }

    /**
     * Offers the latest destinations of [plr].
     */
    private fun recent(plr: Player, ring: GameObject) {
        val sites = FairyRings.visited(plr).take(RECENT_CODES)
        if (sites.isEmpty()) {
            plr.newDialogue().text(EMPTY_LOG_MESSAGE).open()
            return
        }
        show(plr, sites.map { option(ring, it) } + DialogueOption(NEVER_MIND) { it.overlays.closeWindows() })
    }

    /**
     * Shows the travel log of [plr], which is grouped by the first letter of the codes.
     */
    fun travelLog(plr: Player, ring: GameObject) {
        val groups = FairyRings.visited(plr).sortedBy { it.code }.groupBy { it.code.first() }
        if (groups.isEmpty()) {
            plr.newDialogue().text(EMPTY_LOG_MESSAGE).open()
            return
        }
        val options = groups.map { (letter, sites) ->
            DialogueOption("$letter codes (${sites.size})") { showPage(it, ring, sites) }
        }
        show(plr, options + DialogueOption(NEVER_MIND) { it.overlays.closeWindows() })
    }

    /**
     * Shows one page of [sites], starting at [from]. A list that does not fit ends with an option that turns the page. A
     * list that leaves room ends with the way out, because a dialogue has at least two options.
     */
    private fun showPage(plr: Player, ring: GameObject, sites: List<FairyRingSite>, from: Int = 0) {
        val options = if (sites.size < MAX_OPTIONS) {
            sites.map { option(ring, it) } + DialogueOption(NEVER_MIND) { it.overlays.closeWindows() }
        } else {
            val page = sites.drop(from).take(MAX_OPTIONS - 1)
            val next = if (from + page.size < sites.size) from + page.size else 0
            page.map { option(ring, it) } + DialogueOption(MORE) { showPage(it, ring, sites, next) }
        }
        show(plr, options)
    }

    private fun option(ring: GameObject, site: FairyRingSite) =
        DialogueOption("${site.code}: ${site.title}") { choose(it, ring, site.code) }

    private fun choose(plr: Player, ring: GameObject, code: String) {
        plr.overlays.closeWindows()
        FairyRings.travel(plr, ring, code)
    }

    private fun show(plr: Player, options: List<DialogueOption>) = plr.newDialogue().options(options).open()
}

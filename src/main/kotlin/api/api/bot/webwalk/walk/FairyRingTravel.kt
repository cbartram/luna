package api.bot.webwalk.walk

import api.bot.Suspendable.waitFor
import api.bot.webwalk.plan.PlanLeg
import api.predef.ext.*
import game.content.biohazard.Biohazard
import game.content.fairyRings.FairyRingDialogues
import game.content.fairyRings.FairyRingSite
import game.content.fairyRings.FairyRings
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.OptionDialogue
import io.luna.game.model.`object`.GameObject
import kotlin.time.Duration.Companion.seconds

/**
 * Takes a bot through a fairy ring by the clicks of a player: the ring's option, and for a new code the dialogues that
 * ask for its letters. A carried Dramen staff is wielded for the trip and the old weapon taken up again after it (see
 * [DramenStaff]).
 *
 * A ring cannot be walked onto, so the web has the tile beside each ring, where the bot clicks it. A trip ends on the ring
 * itself, which is one tile from the tile of the web, and can be walked off.
 *
 * @author cbartram
 */
object FairyRingTravel {

    /**
     * Whether the bot can use the rings: it may (see [permitted]), and it wields or carries the staff.
     */
    fun ready(bot: Bot): Boolean = permitted(bot) &&
        (FairyRings.wieldsStaff(bot) || bot.inventory.contains(FairyRings.DRAMEN_STAFF))

    /**
     * Whether the bot may use the rings, leaving the staff aside. Like the other teleports, the rings are left alone while
     * it is teleblocked or carries the plague sample, which does not survive the trip.
     */
    fun permitted(bot: Bot): Boolean = FairyRings.hasAccess(bot) && !bot.status.isTeleBlocked() &&
        !bot.inventory.contains(Biohazard.SAMPLE)

    /**
     * Travels the fairy ring [leg].
     *
     * @return `null` if the bot arrived, or why it didn't.
     */
    suspend fun travel(context: LegContext, leg: PlanLeg): String? {
        val code = leg.fairyRing?.code ?: return "the leg has no fairy ring"
        val site = FairyRingSite.of(code) ?: return "there is no fairy ring '$code'"
        val bot = context.bot
        val from = FairyRingSite.entries.firstOrNull { it.ring.z == leg.from.z && it.ring.computeLongestDistance(leg.from) <= 1 }
        val ring = from?.let { context.find(it.ring, *FairyRings.ringIds.toIntArray()) }
            ?: return "there is no fairy ring at ${leg.from}"
        if (!ready(bot)) return "the bot has no Dramen staff"
        if (!context.closeLeftoverWindows()) return "could not close a window before using the fairy ring"
        try {
            if (!DramenStaff.wield(bot, context.handler)) return "could not wield the carried Dramen staff"
            val failure = dial(context, leg, ring, site)
            if (!DramenStaff.putAway(bot, context.handler)) {
                return failure ?: "could not take up the weapon after the fairy ring"
            }
            return failure
        } finally {
            DramenStaff.handBack(bot)
        }
    }

    /**
     * Clicks the option of [ring] that leads to [site] with the fewest dialogues, and waits for the arrival.
     */
    private suspend fun dial(context: LegContext, leg: PlanLeg, ring: GameObject, site: FairyRingSite): String? {
        val bot = context.bot
        val option = when {
            site == FairyRingSite.ZANARIS && ring.position != FairyRingSite.ZANARIS.ring -> 1
            FairyRings.lastDestination(bot) == site -> 3
            else -> 2
        }
        if (!context.handler.interactions.interactOnLeg(option, ring)) return "could not reach the fairy ring"
        if (option == 2) {
            val letters = (1..site.code.length).map { site.code.take(it) }
            for (text in listOf(FairyRingDialogues.ENTER_CODE) + letters) {
                if (!waitFor(5.seconds) { bot.overlays[OptionDialogue::class]?.options?.contains(text) == true } ||
                    !context.handler.widgets.clickDialogueOption(text)) {
                    return "could not dial '$text' on the fairy ring"
                }
            }
        }
        return if (context.awaitArrival(leg, 1, 10.seconds)) null else
            "the fairy ring did not take the bot to ${leg.to}, it is at ${bot.position}"
    }
}

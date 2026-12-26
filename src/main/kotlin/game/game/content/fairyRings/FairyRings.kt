package game.content.fairyRings

import api.attr.Attr
import api.attr.getValue
import api.predef.*
import api.predef.ext.*
import game.content.quests.Quest
import game.content.quests.QuestGates
import game.obj.crossings.ImportedObjects
import game.player.Sound
import game.skill.magic.teleportSpells.TeleportAction
import game.skill.magic.teleportSpells.TeleportSequence
import io.luna.game.model.LocalSound
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.`object`.GameObject

/**
 * Travel by fairy ring. Which code a player wants is chosen elsewhere (see [FairyRingDialogues]); [travel] takes the
 * code and does the rest, so bots, dialogues and any other way of choosing a code share one set of rules.
 *
 * @author cbartram
 */
object FairyRings {

    /**
     * The fairy rings of the newer map, with the options "Zanaris", "Configure", "Last-destination" and "Favourites". The
     * map importer numbers them, so they are found by name. There are none in a cache without the newer areas.
     */
    val ringIds: Set<Int> by lazy {
        ImportedObjects.named(setOf("Fairy ring"), "Configure").map { it.id() }.toSet()
    }

    /**
     * The ring in Zanaris that only leads to Al Kharid.
     */
    const val MARKET_RING = 12003

    const val DRAMEN_STAFF = 772

    private const val DEPARTURE_ANIMATION = 3265
    private const val ARRIVAL_ANIMATION = 3266
    private const val DEPARTURE_GRAPHIC = 569

    /**
     * How many ticks after the departure the player arrives.
     */
    private const val TRAVEL_TICKS = 3

    const val NO_STAFF_MESSAGE = "The fairy rings only work for those who wield fairy magic."
    const val HARDLY_MOVED_MESSAGE = "Wow, fairy magic sure is useful, I hardly moved at all!"
    const val NO_LAST_MESSAGE = "You have not travelled by fairy ring yet."

    /**
     * The codes the player has dialled and arrived at, the latest first. Saved with the player.
     */
    private val Player.fairyRingLog by Attr.list<String>().persist("fairy_ring_log")

    /**
     * The codes [plr] has dialled, the latest first.
     */
    fun visited(plr: Player): List<FairyRingSite> = plr.fairyRingLog.mapNotNull(FairyRingSite::of)

    /**
     * The code [plr] last dialled.
     */
    fun lastDestination(plr: Player): FairyRingSite? = visited(plr).firstOrNull()

    /**
     * Whether [plr] may use the rings at all, leaving the staff aside. The rings come with Fairytale II, which this game
     * does not have, so with quest gates on it is Lost City, the start of that story, that is needed.
     */
    fun hasAccess(plr: Player): Boolean = QuestGates.passes(plr, Quest.LOST_CITY)

    /**
     * Whether [plr] may travel to [site].
     */
    fun hasAccess(plr: Player, site: FairyRingSite): Boolean = site.quest?.let { QuestGates.passes(plr, it) } ?: true

    /**
     * Whether [plr] wields the fairy magic that works the rings.
     */
    fun wieldsStaff(plr: Player): Boolean = plr.equipment[Equipment.WEAPON]?.id == DRAMEN_STAFF

    /**
     * Sends [plr] from [ring] to the ring of [code]. The code is written in the travel log if [dialled], which the way to
     * Zanaris without dialling is not, so that the last destination stays.
     *
     * The staff is not needed to leave for Zanaris from a ring that cannot be left on foot, so that nobody is stuck there.
     *
     * @return The teleport, or `null` if it was refused.
     */
    fun travel(plr: Player, ring: GameObject, code: String, dialled: Boolean = true): TeleportAction? {
        if (!canStart(plr, ring)) return null
        val from = FairyRingSite.at(ring.position)
        val escape = code == FairyRingSite.ZANARIS.code && from?.ringOnly == true
        if (!escape && !checkAccess(plr)) return null
        val site = FairyRingSite.of(code)
        if (site == null || site == from) {
            plr.sendMessage(HARDLY_MOVED_MESSAGE)
            return null
        }
        if (!hasAccess(plr, site)) {
            plr.sendMessage("The fairy magic will not take you there yet.")
            return null
        }
        return Travel(plr, site, dialled).also(plr::submitAction).takeUnless { it.isFinished }
    }

    /**
     * Takes [plr] out of Zanaris by the ring of the market, which needs no staff.
     */
    fun leaveByMarketRing(plr: Player, ring: GameObject) {
        if (!canStart(plr, ring)) return
        plr.submitAction(Travel(plr, null, false))
    }

    /**
     * Whether [plr] may work the ring, telling them why not.
     */
    fun checkAccess(plr: Player): Boolean {
        if (!hasAccess(plr)) {
            plr.sendMessage("You need to have started the Fairytale of the fairies to use this.")
            return false
        }
        if (!wieldsStaff(plr)) {
            plr.sendMessage(NO_STAFF_MESSAGE)
            return false
        }
        return true
    }

    /**
     * Whether [plr] is free to step into [ring] and is still standing by it. A player that is already travelling is
     * locked.
     */
    private fun canStart(plr: Player, ring: GameObject): Boolean = plr.isAlive && !plr.isLocked &&
        plr.z == ring.position.z && plr.position.isWithinDistance(ring.position, 2)

    /**
     * The trip itself, with the restrictions of every teleport. A `null` [site] is the way out of the market ring.
     */
    private class Travel(plr: Player, private val site: FairyRingSite?, private val dialled: Boolean) :
        TeleportAction(plr, destination = site?.ring ?: FairyRingSite.MARKET_EXIT, style = SEQUENCE) {

        override fun onLock() {
            super.onLock()
            mob.overlays.closeWindows()
            mob.walking.clear()
        }

        override fun onLand() {
            val code = site?.code?.takeIf { dialled } ?: return
            mob.fairyRingLog.remove(code)
            mob.fairyRingLog.add(0, code)
        }
    }

    private val SEQUENCE = TeleportSequence { action ->
        val plr = action.mob
        when (action.executions) {
            0 -> {
                LocalSound.of(ctx, Sound.FT_FAIRY_TELEPORT, plr.position, ChunkUpdatableView.globalView()).display()
                plr.animation(Animation(DEPARTURE_ANIMATION))
                plr.graphic(Graphic(DEPARTURE_GRAPHIC))
                true
            }

            TRAVEL_TICKS -> {
                action.land()
                plr.animation(Animation(ARRIVAL_ANIMATION))
                false
            }

            else -> true
        }
    }
}

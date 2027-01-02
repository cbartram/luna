package game.content.wildernessLairs

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.isRealBot
import api.predef.*
import api.predef.ext.*
import game.content.wildernessLairs.WildernessLair.*
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights

/**
 * The doors of the lairs of the Wilderness bosses and of the Escape Caves between them. A door tells a player once what
 * there is to lose, and takes the [LairFee]. Every way out is open and free.
 *
 * @author cbartram
 */
object WildernessLairs {

    /**
     * A way that using an object takes.
     *
     * @param id The number of the object on the newer map.
     * @param obj The south west tile of the object.
     * @param from The tile that bots use it from.
     * @param to Where it leads.
     * @param lair The lair that it leads into or out of, or `null` for the cave of the Corporeal Beast.
     */
    data class Way(val id: Int, val obj: Position, val from: Position, val to: Position, val lair: WildernessLair?)

    /**
     * An exit of a large lair, which leads to one of the [ESCAPE_POINTS].
     *
     * @param id The number of the object on the newer map.
     * @param obj The south west tile of the object.
     * @param from The tile that bots use it from.
     */
    data class DenExit(val id: Int, val obj: Position, val from: Position)

    /** The answer of a closed entrance. */
    const val CLOSED = "The way is not open yet."

    /** Where the exits of the large lairs let out, one of them at random. */
    val ESCAPE_POINTS = listOf(Position(3346, 10290), Position(3374, 10290), Position(3347, 10251))

    /** The ways in from the surface. */
    val ENTRANCES = listOf(
        Way(26762, Position(3231, 3936), Position(3232, 3938), Position(3233, 10332), SCORPIA),
        Way(26762, Position(3231, 3951), Position(3233, 3950), Position(3232, 10351), SCORPIA),
        Way(26762, Position(3241, 3949), Position(3242, 3948), Position(3243, 10351), SCORPIA),
        Way(46995, Position(3221, 3787), VETION.outside, Position(3295, 10193, 1), VETION),
        Way(47140, Position(3291, 3849), CALLISTO.outside, Position(3359, 10334), CALLISTO),
        Way(47077, Position(3321, 3794), VENENATIS.outside, Position(3423, 10185, 2), VENENATIS),
        Way(46996, Position(3180, 3683), CALVARION.outside, Position(1887, 11536, 1), CALVARION),
        Way(47141, Position(3115, 3676), ARTIO.outside, Position(1759, 11533), ARTIO),
        Way(47078, Position(3183, 3744), SPINDEL.outside, Position(1631, 11529, 2), SPINDEL),
        Way(47175, Position(3282, 3774), Position(3283, 3773), Position(3359, 10246), ESCAPE_CAVES),
        Way(47175, Position(3260, 3832), Position(3261, 3831), Position(3338, 10287), ESCAPE_CAVES),
        Way(47175, Position(3320, 3830), Position(3321, 3829), Position(3380, 10287), ESCAPE_CAVES),
        Way(47175, Position(3284, 3807), Position(3285, 3806), Position(3360, 10273), ESCAPE_CAVES),
        // The Corporeal Beast.
        Way(678, Position(3201, 3679), Position(3206, 3681), Position(2964, 4382, 2), null))

    /** The ways out to the surface. */
    val EXITS = listOf(
        Way(26763, Position(3233, 10331), Position(3233, 10332), Position(3232, 3938), SCORPIA),
        Way(26763, Position(3232, 10352), Position(3232, 10351), Position(3233, 3950), SCORPIA),
        Way(26763, Position(3243, 10352), Position(3243, 10351), Position(3242, 3948), SCORPIA),
        Way(46925, Position(1886, 11534, 1), Position(1887, 11536, 1), CALVARION.outside, CALVARION),
        Way(47122, Position(1758, 11531), Position(1759, 11533), ARTIO.outside, ARTIO),
        Way(47000, Position(1630, 11527, 2), Position(1631, 11528, 2), SPINDEL.outside, SPINDEL),
        Way(47147, Position(3358, 10244), Position(3359, 10246), Position(3283, 3773), ESCAPE_CAVES),
        Way(47148, Position(3336, 10287), Position(3338, 10287), Position(3261, 3831), ESCAPE_CAVES),
        Way(47148, Position(3382, 10287), Position(3381, 10287), Position(3321, 3829), ESCAPE_CAVES),
        Way(47149, Position(3361, 10273), Position(3360, 10273), Position(3285, 3806), ESCAPE_CAVES),
        Way(679, Position(2963, 4382, 2), Position(2964, 4382, 2), Position(3206, 3681), null))

    /** The exits of the large lairs, which lead into the Escape Caves. */
    val DEN_EXITS = listOf(
        DenExit(46925, Position(3294, 10190, 1), Position(3295, 10192, 1)),
        DenExit(47122, Position(3358, 10315), Position(3359, 10317)),
        DenExit(47000, Position(3422, 10183, 2), Position(3423, 10184, 2)))

    /** The passage in front of the Corporeal Beast. */
    const val PASSAGE = 677

    /** The two sides of the passage in front of the Corporeal Beast. */
    val PASSAGE_WEST = Position(2970, 4384, 2)
    val PASSAGE_EAST = Position(2974, 4384, 2)

    /** The highest Wilderness levels at which a common teleport and the best jewellery work. */
    private const val TELEPORT_LEVEL = 20
    private const val JEWELLERY_LEVEL = 30

    /** Whether a door has told the player what there is to lose. */
    internal var Player.warnedOfLairs by Attr.boolean().persist("wilderness_lairs_warned")

    /** When the player last died in a lair, in milliseconds. */
    internal var Player.lairDiedAt by Attr.long().persist("wilderness_lairs_died_at")

    /** Whether the last death of the player was in a lair. */
    internal var Player.diedInLair by Attr.boolean()

    /**
     * Registers the saved attributes of the lairs before any player is loaded.
     */
    fun initialize() {
        LairFee
        EscapeCaves
    }

    /**
     * Takes [plr] through the entrance [way], after the warning and the fee. Only staff can enter a closed lair.
     */
    fun enter(plr: Player, way: Way) {
        val lair = way.lair
        if (lair == null || !lair.isOpen) {
            if (plr.rights >= PlayerRights.MODERATOR) arrive(plr, way) else plr.sendMessage(CLOSED)
            return
        }
        val due = if (lair.charges) LairFee.due(plr) else 0
        when {
            lair.charges && !LairFee.canPay(plr) ->
                plr.sendMessage("You need ${coins(due)}, carried or in your bank, to enter ${lair.title}.")

            plr.isRealBot() || plr.warnedOfLairs && due == 0 -> payAndEnter(plr, way, due)
            else -> ask(plr, way, due)
        }
    }

    private fun ask(plr: Player, way: Way, due: Int) {
        val at = plr.position
        val dialogue = plr.newDialogue()
        if (!plr.warnedOfLairs) warning(way).forEach { dialogue.text(*it.toTypedArray()) }
        if (due > 0) {
            dialogue.text("Entering costs ${coins(due)}, carried or in your bank. All",
                          "of these lairs share the fee. You only pay again if another",
                          "player kills you in there or on your way home.")
        }
        dialogue.options(if (due > 0) "Pay ${coins(due)} and enter." else "Enter.", {
                             it.overlays.closeWindows()
                             it.warnedOfLairs = true
                             if (it.position == at) payAndEnter(it, way, due)
                         },
                         "Stay outside.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * What the door of [way] says to somebody who has not been in a lair before, page by page.
     */
    internal fun warning(way: Way): List<List<String>> {
        val lair = way.lair ?: return emptyList()
        val level = lair.levelAt(way.to)
        val crowd = if (lair.multi) "several at a time" else "one at a time"
        val teleports = when {
            level <= TELEPORT_LEVEL -> "Teleports work in there."
            level <= JEWELLERY_LEVEL -> "Only the best teleport jewellery works in there."
            else -> "No teleport works in there."
        }
        return listOf(listOf("Warning! Behind this door is level $level Wilderness.",
                             "Other players can attack you, $crowd."),
                      listOf("If you die, you lose all but three of your items, and all of",
                             "them with a skull. There is no gravestone.", teleports))
    }

    private fun payAndEnter(plr: Player, way: Way, expected: Int) {
        val lair = way.lair ?: return
        if (lair.charges) {
            // The price can change while the door waits for an answer.
            if (LairFee.due(plr) > expected || !LairFee.pay(plr)) return
            if (expected > 0) plr.sendMessage("You pay ${coins(expected)} and make your way in.")
        }
        arrive(plr, way)
    }

    private fun arrive(plr: Player, way: Way) {
        if (way.lair == ESCAPE_CAVES) EscapeCaves.fromSurface(plr)
        plr.move(way.to)
    }

    private fun coins(amount: Int) = "${numF(amount)} coins"

    /**
     * Notes whether the death of [victim] was in a lair, and settles the fee with [source], who killed it.
     */
    fun died(victim: Player, source: Mob?) {
        victim.diedInLair = WildernessLair.at(victim.position) != null
        if (victim.diedInLair) victim.lairDiedAt = System.currentTimeMillis()
        LairFee.died(victim, source)
    }

    /**
     * Where a player who logs out at [position] comes back, which is in front of the door for the lair of a boss.
     */
    fun exitFor(position: Position): Position =
        WildernessLair.BOSS_LAIRS.firstOrNull { position in it.area }?.outside ?: position

    /**
     * Puts [plr] in front of the door, if the player logged in inside the lair of a boss.
     */
    fun login(plr: Player) {
        val exit = exitFor(plr.position)
        if (exit != plr.position) plr.move(exit)
    }

    /**
     * @return Where the passage takes [plr], which is the other side.
     */
    fun throughPassage(plr: Player) = if (plr.position.x < PASSAGE_EAST.x - 1) PASSAGE_EAST else PASSAGE_WEST
}

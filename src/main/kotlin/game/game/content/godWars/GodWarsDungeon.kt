package game.content.godWars

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import game.combat.npcHooks.godWars.GodWarsArmies
import game.combat.npcHooks.godWars.GodWarsArmies.God
import game.skill.agility.AgilityAction
import game.skill.agility.AgilityStep
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * The ways into and through the God Wars Dungeon, and the kill counts of its four armies, which a player keeps until
 * they leave the dungeon.
 *
 * @author cbartram
 */
object GodWarsDungeon {

    val AREA: Area = Area.of(2816, 5248, 2943, 5375, -1)

    /** Where the rope lets a player down, and where the rope out leaves them. */
    val INSIDE = Position(2882, 5311, 2)
    val OUTSIDE = Position(2916, 3745)

    /** The Old School numbers of the hole on the surface and of the rope below it. */
    const val HOLE = 26417
    const val ROPE_OUT = 26370

    /** The kills that a general's door asks for. */
    const val KILLS_NEEDED = 40

    /** The most kills that are counted for one god. */
    const val MOST_KILLS = 4000

    private const val ROPE = 954
    private const val HAMMER = 2347
    private const val AGILITY_LEVEL = 70
    private const val HITPOINTS_LEVEL = 70
    private const val RANGED_LEVEL = 70
    private const val STRENGTH_LEVEL = 70

    private var Player.holeRope by Attr.boolean().persist("god_wars_hole_rope")
    private var Player.upperRope by Attr.boolean().persist("god_wars_upper_rope")
    private var Player.lowerRope by Attr.boolean().persist("god_wars_lower_rope")

    private var Player.saradominKills by Attr.int().persist("god_wars_saradomin_kills")
    private var Player.zamorakKills by Attr.int().persist("god_wars_zamorak_kills")
    private var Player.bandosKills by Attr.int().persist("god_wars_bandos_kills")
    private var Player.armadylKills by Attr.int().persist("god_wars_armadyl_kills")

    /** The two rocks of the way down to Saradomin's camp, each with the tiles above and below it. */
    enum class Rock(val top: Position, val bottom: Position, val up: Position) {
        UPPER(Position(2912, 5300, 2), Position(2915, 5300, 1), Position(2912, 5299, 2)),
        LOWER(Position(2920, 5276, 1), Position(2919, 5274, 0), Position(2919, 5276, 1))
    }

    /** The doors of the four generals, by where they stand. */
    val GENERALS_DOORS = mapOf(
        Position(2839, 5295, 2) to God.ARMADYL,
        Position(2863, 5354, 2) to God.BANDOS,
        Position(2908, 5265, 0) to God.SARADOMIN,
        Position(2925, 5332, 2) to God.ZAMORAK
    )

    fun kills(player: Player, god: God): Int = when (god) {
        God.SARADOMIN -> player.saradominKills
        God.ZAMORAK -> player.zamorakKills
        God.BANDOS -> player.bandosKills
        God.ARMADYL -> player.armadylKills
    }

    private fun setKills(player: Player, god: God, amount: Int) {
        when (god) {
            God.SARADOMIN -> player.saradominKills = amount
            God.ZAMORAK -> player.zamorakKills = amount
            God.BANDOS -> player.bandosKills = amount
            God.ARMADYL -> player.armadylKills = amount
        }
    }

    /** Counts the death of [npc] for [player], if it was a soldier of this dungeon. The overlay shows the new count. */
    fun record(player: Player, npc: Npc) {
        val god = GodWarsArmies.godOf(npc.id) ?: return
        if (npc.position !in AREA) return
        val total = minOf(kills(player, god) + 1, MOST_KILLS)
        setKills(player, god, total)
        GodWarsOverlay.refresh(player)
    }

    /**
     * Takes the counts from every player who is not in the dungeon any more. The others get theirs sent again, which a
     * client that reconnected does not have.
     */
    fun forgetLeavers() {
        for (player in world.players) {
            if (player.position in AREA) {
                GodWarsOverlay.refresh(player)
                continue
            }
            for (god in God.values()) {
                if (kills(player, god) != 0) setKills(player, god, 0)
            }
        }
    }

    fun canClimbIn(player: Player): Boolean = player.holeRope || player.inventory.contains(ROPE)

    /** Ties a rope to the hole if [plr] has not done so yet, and lets them down. */
    fun climbIn(plr: Player) {
        if (!plr.holeRope) {
            if (!plr.inventory.contains(ROPE)) {
                plr.sendMessage("You need a rope to tie to the hole.")
                return
            }
            plr.inventory.remove(ROPE)
            plr.holeRope = true
            plr.sendMessage("You tie your rope to the hole.")
        }
        move(plr, INSIDE, ShortcutMoves.CLIMB_DOWN)
    }

    fun climbOut(plr: Player) = move(plr, OUTSIDE, ShortcutMoves.REACH_FOR_LADDER)

    /** Climbs down [rock], after tying a rope to it the first time. */
    fun climbRock(plr: Player, rock: Rock) {
        val tied = if (rock == Rock.UPPER) plr.upperRope else plr.lowerRope
        if (!tied) {
            if (plr.agility.level < AGILITY_LEVEL) {
                plr.sendMessage("You need an Agility level of $AGILITY_LEVEL to use this rock.")
                return
            }
            if (!plr.inventory.contains(ROPE)) {
                plr.sendMessage("You need a rope to tie to the rock.")
                return
            }
            plr.inventory.remove(ROPE)
            if (rock == Rock.UPPER) plr.upperRope = true else plr.lowerRope = true
            plr.sendMessage("You tie your rope to the rock.")
        }
        move(plr, rock.bottom, ShortcutMoves.CLIMB_DOWN)
    }

    /** Climbs the rope back up to the rock. Nothing is asked, so that nobody is left below. */
    fun climbRope(plr: Player) {
        val rock = if (plr.position.z == 0) Rock.LOWER else Rock.UPPER
        move(plr, rock.up, ShortcutMoves.REACH_FOR_LADDER)
    }

    /** Swims under the ice bridge to its other end. */
    fun crossIce(plr: Player) {
        val north = plr.position.y < 5339
        if (plr.hitpoints.staticLevel < HITPOINTS_LEVEL) {
            plr.sendMessage("You need a Hitpoints level of $HITPOINTS_LEVEL to swim in this icy water.")
            return
        }
        move(plr, Position(2885, if (north) 5345 else 5332, 2), ShortcutMoves.CLIMB_DOWN)
    }

    /** Swings across the chasm on a grapple. */
    fun grapple(plr: Player) {
        if (plr.ranged.level < RANGED_LEVEL) {
            plr.sendMessage("You need a Ranged level of $RANGED_LEVEL to grapple across.")
            return
        }
        val north = plr.position.y < 5274
        move(plr, Position(2871, if (north) 5279 else 5269, 2), ShortcutMoves.REACH_FOR_LADDER)
    }

    /** Passes through the big door of Bandos, which only asks for something on the way in, from the east. */
    fun bandosDoor(plr: Player) {
        val entering = plr.position.x >= 2851
        if (entering) {
            if (plr.strength.level < STRENGTH_LEVEL) {
                plr.sendMessage("You need a Strength level of $STRENGTH_LEVEL to open this door.")
                return
            }
            if (!plr.inventory.contains(HAMMER)) {
                plr.sendMessage("You need a hammer to bang on the door.")
                return
            }
        }
        move(plr, Position(if (entering) 2850 else 2851, 5333, 2), -1)
    }

    /** What the door of a general says. */
    fun generalsDoor(plr: Player, god: God) {
        val count = kills(plr, god)
        plr.sendMessage("This door asks for $KILLS_NEEDED ${god.title} kills, and you have $count.")
        plr.sendMessage("The ${god.title} general's chamber is not open yet.")
    }

    private fun move(plr: Player, to: Position, animation: Int) {
        plr.submitAction(AgilityAction(plr, listOf(AgilityStep(to, 2, animation = animation, jump = true)), null,
                                       valid = { ShortcutMoves.active(plr) }))
    }
}

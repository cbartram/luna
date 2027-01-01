package engine.controllers

import api.bot.isRealBot
import api.bot.social.BotWildernessLures

import api.attr.Attr
import api.predef.*
import com.google.common.collect.ImmutableSet
import engine.combat.status.StatusEffectType
import game.content.wildernessLairs.LairFee
import io.luna.game.model.Locatable
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.brain.BotEmotion.EmotionalTrigger
import io.luna.game.model.mob.bot.brain.BotEmotion.EmotionType
import io.luna.game.model.mob.controller.PlayerAreaListener
import io.luna.game.model.mob.overlay.WalkableInterface

/**
 * The valley behind the Black Knights' Fortress, which lies north of the ditch's line without being Wilderness. It is
 * reached from the south without a jump.
 */
private val FORTRESS_VALLEY = listOf(
    Area.of(2997, 3525, 3030, 3533),
    Area.of(3000, 3534, 3004, 3538),
    Area.of(3005, 3534, 3025, 3543),
    Area.of(3031, 3525, 3032, 3526)
)

/**
 * The Wilderness on the surface, north of the ditch, without the safe town of [FeroxEnclave] and the valley behind the
 * Black Knights' Fortress.
 */
private val SURFACE = object : Locatable {
    private val box = Area.of(2944, 3525, 3392, 3966)

    override fun contains(position: Position) = box.contains(position) && !FeroxEnclave.contains(position) &&
        FORTRESS_VALLEY.none { it.contains(position) }

    override fun abs(): Position = box.abs()

    override fun getX(): Int = box.x

    override fun getY(): Int = box.y
}

/**
 * A [PlayerAreaListener] that manages wilderness-specific state while a player is inside the wilderness.
 *
 * @author lare96
 */
object WildernessLocatableController : PlayerAreaListener() {

    /**
     * The player's current wilderness level.
     *
     * This value should be {@code 0} whenever the player is outside the wilderness.
     */
    var Player.wildernessLevel by Attr.int()

    /**
     * Computes the wilderness level at a position. On the surface it rises every eight tiles north of the ditch's line,
     * and below ground [WildernessDungeons] gives it for each dungeon.
     *
     * @param position The position.
     * @return The wilderness level, or `0` outside the wilderness.
     */
    fun levelAt(position: Position): Int {
        if (SURFACE.contains(position)) {
            return ((position.y - 3520) / 8) + 1
        }
        return WildernessDungeons.levelAt(position)
    }

    override fun enter(plr: Player) {
        plr.overlays.open(WalkableInterface(197))
        plr.contextMenu.show(OPTION_ATTACK)
        plr.controllers.register(WildernessController(plr))
        if(plr.isRealBot()) {
            // Less confident = more scared when in the wilderness.
            plr.emotions.add(EmotionalTrigger(EmotionType.SCARED, 0.25 * (1.0 - plr.personality.confidence)))
        }
    }

    override fun exit(plr: Player) {
        BotWildernessLures.onWildernessExit(plr)
        LairFee.leftWilderness(plr)
        plr.contextMenu.hide(OPTION_ATTACK)
        plr.overlays.closeWalkable()
        plr.wildernessLevel = 0
        plr.status.remove(StatusEffectType.TELEBLOCK)
        plr.controllers.unregister()
    }

    override fun computeLocatables(): ImmutableSet<Locatable> = ImmutableSet.of(
        SURFACE,
        WildernessDungeons
    )
}

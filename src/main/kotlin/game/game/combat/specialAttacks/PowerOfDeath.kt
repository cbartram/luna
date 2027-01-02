package game.combat.specialAttacks

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import api.predef.ext.*
import game.item.toxic.ToxicStaff
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The staff of the dead and the staff of light: the special attack Power of Death, and what both do for their
 * wielder's spells.
 *
 * Power of Death halves the melee damage that its user takes for [DURATION] ticks. A hit that lands while neither
 * staff is wielded ends it. Using it again starts the time over.
 *
 * @author cbartram
 */
object PowerOfDeath {

    /**
     * What one staff shows, in Old School numbers.
     */
    data class Looks(val animation: Int, val graphic: Int, val blockGraphic: Int)

    const val STAFF_OF_THE_DEAD = 8261
    const val STAFF_OF_LIGHT = 8269

    val STAVES = mapOf(STAFF_OF_THE_DEAD to Looks(7083, 1228, 1229),
                       STAFF_OF_LIGHT to Looks(7967, 1516, 1517),
                       ToxicStaff.UNCHARGED to Looks(1720, 1228, 1229),
                       ToxicStaff.CHARGED to Looks(1720, 1228, 1229))

    const val DURATION = 100L

    private const val MAGIC_DAMAGE_PERCENT = 115

    /**
     * One cast in this many takes no runes.
     */
    private const val FREE_CAST_ONE_IN = 7

    private var Player.powerOfDeathEnd by Attr.long { 0L }

    /**
     * Starts the protection for [plr] and shows it, as the staff in their hand does.
     */
    fun activate(plr: Player) {
        val looks = STAVES[weaponOf(plr)] ?: return
        plr.powerOfDeathEnd = plr.world.currentTick + DURATION
        plr.animation(Animation(ImportedNpcs.animation(looks.animation), AnimationPriority.HIGH))
        plr.graphic(Graphic(ImportedNpcs.graphic(looks.graphic)))
        plr.sendMessage("@gre@Spirits of deceased evildoers offer you their protection.")
    }

    /** Whether the protection of [plr] is running. */
    fun isActive(plr: Player): Boolean = plr.world.currentTick < plr.powerOfDeathEnd

    /**
     * Whether [damage] on [plr] is halved or ends the protection. Only reads.
     */
    fun applies(plr: Player, damage: CombatDamage): Boolean =
        isActive(plr) && damage.rawAmount > 0 &&
                (damage.type == CombatDamageType.MELEE || weaponOf(plr) !in STAVES)

    /**
     * The hit that reaches [plr] instead of [damage], for which [applies] holds.
     */
    fun reduce(plr: Player, damage: CombatDamage): CombatDamage {
        val looks = STAVES[weaponOf(plr)]
        if (looks == null) {
            plr.powerOfDeathEnd = 0L
            plr.sendMessage("The protection of the staff fades.")
            return damage
        }
        plr.graphic(Graphic(ImportedNpcs.graphic(looks.blockGraphic)))
        return damage.cappedAt(damage.rawAmount / 2)
    }

    /** The largest hit of a spell that [weapon] casts, whose largest hit without it is [maxHit]. */
    fun boostMagic(weapon: Int, maxHit: Int): Int =
        if (weapon in STAVES) maxHit * MAGIC_DAMAGE_PERCENT / 100 else maxHit

    /** Whether this cast with [weapon] keeps its runes. */
    fun savesRunes(weapon: Int): Boolean = weapon in STAVES && rand(1, FREE_CAST_ONE_IN) == 1

    private fun weaponOf(plr: Player): Int = plr.equipment[Equipment.WEAPON]?.id ?: -1
}

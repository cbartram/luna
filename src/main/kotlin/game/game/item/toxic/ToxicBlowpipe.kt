package game.item.toxic

import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.KrakenWeapons
import game.player.Sound
import io.luna.game.model.LocalProjectile
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatFormula.PhysicalType
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The toxic blowpipe. It shoots the darts that are inside it, and needs a scale for two of three shots. Its special attack is
 * Toxic Siphon.
 *
 * @author cbartram
 */
object ToxicBlowpipe {

    const val EMPTY = 8286
    const val CHARGED = 8288

    /**
     * The ranged strength that the blowpipe adds to that of its darts.
     */
    const val STRENGTH = 20

    /**
     * The ranged strength of the darts inside the blowpipe, by their numbers. Darts that somebody throws keep the lower one
     * that they have in the 377 game, but the blowpipe was made for those of Old School.
     */
    val DARTS = mapOf(806 to 1, 807 to 2, 808 to 3, 3093 to 6, 809 to 9, 810 to 17, 811 to 26)

    /**
     * How many ticks longer every shot takes against another player.
     */
    const val SLOWER_AGAINST_PLAYERS = 1

    /**
     * Percentage of a full special bar that Toxic Siphon takes, and its accuracy and damage in percent of a normal shot.
     */
    const val SIPHON_COST = 50
    const val SIPHON_ACCURACY = 200
    const val SIPHON_DAMAGE = 150

    private val siphon by lazy { ImportedNpcs.graphic(1043) }

    /**
     * Whether [plr] makes an ordinary shot with the blowpipe, rather than its special attack or a spell.
     */
    fun shoots(plr: Player): Boolean =
        plr.equipment.weapon?.id == CHARGED && !plr.combat.magic.isCasting && !isSiphoning(plr)

    private fun isSiphoning(plr: Player): Boolean = plr.combat.specialBar.let { it.isActivated || it.isForced }

    /**
     * Why [plr] can't shoot, or `null` if they can.
     */
    fun refusal(plr: Player): String? {
        val weapon = plr.equipment.weapon
        if (weapon?.id != CHARGED || plr.combat.magic.isCasting || ChargedWeapons.chargesLeft(weapon) > 0) return null
        val scales = ChargedWeapons.contents(weapon).any { it.id == ZulrahScales.SCALES }
        return if (scales) "Your blowpipe has no darts left." else "Your blowpipe needs to be charged with Zulrah's scales."
    }

    /**
     * The ranged strength of the blowpipe [item] with the darts inside it.
     */
    fun strength(item: Item?): Int =
        STRENGTH + (ChargedWeapons.contents(item).firstNotNullOfOrNull { DARTS[it.id] } ?: 0)

    fun shot(plr: Player, victim: Mob): CombatAttack<Player> = Shot(plr, victim)

    fun siphon(plr: Player, victim: Mob): CombatAttack<Player> = Siphon(plr, victim)

    /**
     * Puts [dart], which an Ava's device brought back to [plr], into their blowpipe again.
     *
     * @return `false` if they wield no blowpipe that takes it.
     */
    @JvmStatic
    fun takeBack(plr: Player, dart: Item): Boolean {
        val weapon = plr.equipment.weapon?.takeIf { it.id == CHARGED } ?: return false
        val result = ChargedWeapons.load(weapon, dart.id, dart.amount)
        if (result.loaded < dart.amount) return false
        plr.equipment[Equipment.WEAPON] = result.weapon
        return true
    }

    /**
     * Takes the darts out of the blowpipe at [index] of the inventory of [plr], and leaves the scales inside.
     */
    fun unloadDarts(plr: Player, index: Int) {
        val weapon = plr.inventory[index]?.takeIf { it.id == CHARGED } ?: return
        val (scales, darts) = ChargedWeapons.contents(weapon).partition { it.id == ZulrahScales.SCALES }
        if (darts.isEmpty()) {
            plr.sendMessage("There are no darts in your blowpipe.")
            return
        }
        if (!plr.inventory.hasSpaceForAll(darts)) {
            plr.sendMessage("You do not have enough room in your inventory to unload that.")
            return
        }
        plr.inventory[index] = scales.fold(ChargedWeapons.unload(weapon).weapon) { rest, item ->
            ChargedWeapons.load(rest, item.id, item.amount).weapon
        }
        plr.inventory.addAll(darts)
        plr.sendMessage("You take the darts out of your blowpipe.")
    }

    private open class Shot(attacker: Player, victim: Mob) : PlayerRangedCombatAttack(attacker, victim) {

        init {
            if (victim is Player) delay += SLOWER_AGAINST_PLAYERS
        }

        /**
         * The most that an ordinary shot with the dart inside hits.
         */
        protected fun mostDamage(): Int =
            CombatFormula.calculatePhysicalMaxHit(attacker, PhysicalType.RANGED, attacker.combat.styleDef.stance,
                                                  strength(attacker.equipment.weapon))

        override fun calculateDamage(other: Mob): CombatDamage =
            CombatDamageRequest.builder(attacker, other, CombatDamageType.RANGED).setBaseMaxHit(mostDamage()).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            // The blowpipe hides the dart until it leaves it, and no hand throws it.
            val projectile = ammo.projectile
            val end = ammo.endGraphic
            val launched = super.onAttack(damage) ?: return null
            setEffects(null, projectile, end)
            when {
                attacker.equipment.weapon?.id != CHARGED ->
                    attacker.sendMessage("Your blowpipe has run out of darts and scales.")
                ChargedWeapons.chargesLeft(attacker.equipment.weapon) == 0 -> attacker.sendMessage(refusal(attacker)!!)
            }
            return launched
        }
    }

    /**
     * Toxic Siphon, which heals the shooter by half of what it would do to somebody with enough hitpoints.
     */
    private class Siphon(attacker: Player, victim: Mob) : Shot(attacker, victim) {

        private var heals = 0

        override fun calculateDamage(other: Mob): CombatDamage =
            CombatDamageRequest.builder(attacker, other, CombatDamageType.RANGED)
                .setBaseAccuracy(CombatFormula.calculateHitChance(attacker, other, CombatDamageType.RANGED, SIPHON_ACCURACY))
                .setBaseMaxHit(mostDamage() * SIPHON_DAMAGE / 100)
                .build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!attacker.combat.specialBar.checkEnergy(SIPHON_COST)) return null
            val launched = super.onAttack(damage) ?: return null
            attacker.combat.specialBar.drain(SIPHON_COST, true)
            attacker.playSound(Sound.SNAKE_HIT)
            heals = launched.rawAmount.coerceAtLeast(0) / 2
            setEffects(null, { source, target -> venom(source, target) }, null)
            return launched
        }

        override fun onDamageApplied(damage: CombatDamage) {
            super.onDamageApplied(damage)
            if (heals > 0 && attacker.isAlive) attacker.addHealth(minOf(heals, attacker.totalHealth - attacker.health).coerceAtLeast(0))
            heals = 0
        }

        private fun venom(source: Mob, target: Mob): LocalProjectile {
            val distance = source.position.computeLongestDistance(target.position)
            return LocalProjectile.followEntity(source.context)
                .setSourceEntity(source)
                .setTargetEntity(target)
                .setId(siphon)
                .setTiming(32, 37 + distance * 5)
                .setStartHeight(40)
                .setEndHeight(36)
                .setInitialSlope(5)
                .build()
        }
    }

    /**
     * Whether [victim] can be attacked at all, which a gargoyle that waits for the rock hammer can't.
     */
    fun mayHit(victim: Mob): Boolean = !KrakenWeapons.isBroken(victim)
}

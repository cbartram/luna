package game.combat.npcHooks.revenants

import api.item.charge.ChargedWeapons
import api.predef.*
import engine.controllers.Controllers.inWilderness
import io.luna.game.model.LocalProjectile
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.CombatStyle
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMagicCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import java.util.function.BiFunction

/**
 * The three weapons that revenants drop, Craw's bow, Viggora's chainmace and Thammaron's sceptre, and the better ones that
 * [WebweaverBow], [UrsineChainmace] and [AccursedSceptre] make of them. They only attack with [ETHER] inside, one for each attack, and
 * are [BONUS_PERCENT] percent more accurate and stronger against the monsters of the Wilderness. What they hold and what
 * it takes to activate them is in `charged_weapons.jsonc`.
 *
 * @author cbartram
 */
object RevenantWeapons {

    const val BOW = 8120
    const val CHAINMACE = 8123
    const val SCEPTRE = 8126

    /**
     * The revenant ether that charges the weapons.
     */
    const val ETHER = 8127

    val CHARGED = setOf(BOW, CHAINMACE, SCEPTRE, AccursedSceptre.CHARGED, UrsineChainmace.CHARGED,
                        WebweaverBow.CHARGED)

    /**
     * The bows with ether inside, which shoot [BOW_RANGE] tiles far.
     */
    val BOWS = setOf(BOW, WebweaverBow.CHARGED)

    /**
     * The weapons that revenants drop.
     */
    val DROPPED = setOf(8118, 8121, 8124)

    /**
     * The weapons without ether, which can be worn but not used.
     */
    val UNCHARGED = DROPPED + AccursedSceptre.UNCHARGED + UrsineChainmace.UNCHARGED + WebweaverBow.UNCHARGED

    /**
     * What the weapons add to the accuracy and the highest hit against a monster in the Wilderness.
     */
    const val BONUS_PERCENT = 50

    /**
     * How far the bows shoot, in tiles. The long range style adds one.
     */
    const val BOW_RANGE = 9

    private const val SCEPTRE_SPEED = 4
    private const val SCEPTRE_RANGE = 7

    private val FIRE_BLAST get() = CombatSpell.FIRE_BLAST.def

    /**
     * Whether the cache has the weapons. Older ones have another item, or none, under their numbers.
     */
    fun inCache(): Boolean = ItemDefinition.ALL.get(BOW).filter { it.name == "Craw's bow" }.isPresent

    /**
     * Whether [plr] wields one of the weapons and can't attack with it. The sceptre never stops a spell of their own.
     */
    fun isPowerless(plr: Player): Boolean {
        val weapon = plr.equipment.weapon ?: return false
        if (weapon.id !in UNCHARGED && weapon.id !in CHARGED || plr.combat.magic.isCasting) return false
        return ChargedWeapons.chargesLeft(weapon) == 0
    }

    /**
     * What to tell [plr], whose weapon [isPowerless].
     */
    fun powerlessMessage(plr: Player): String =
        if (ChargedWeapons.isCharged(plr.equipment.weapon)) "Your weapon is out of charges. Add revenant ether, or uncharge it."
        else "You need to use at least 1,000 revenant ether on your weapon to activate it."

    /**
     * Whether [plr] wields one of the weapons with a charge left.
     */
    fun isPowered(plr: Player): Boolean =
        plr.equipment.weapon.let { it != null && it.id in CHARGED && ChargedWeapons.chargesLeft(it) > 0 }

    /**
     * Whether the weapons are stronger against [victim].
     */
    fun hasBonus(victim: Mob): Boolean = victim is Npc && victim.inWilderness()

    /**
     * The highest hit of the sceptre's own spell for somebody with [magic], without the bonus.
     */
    fun sceptreMaxHit(magic: Int): Int = (magic / 3 - 8).coerceAtLeast(1)

    /**
     * Returns the attack of [plr] on [victim], or `null` if they cast a spell of their own or use a special attack.
     */
    fun attack(plr: Player, victim: Mob): CombatAttack<Player>? = when {
        plr.combat.magic.isCasting || AccursedSceptre.isCondemning(plr) || UrsineChainmace.isBearingDown(plr) ||
                WebweaverBow.isSwarming(plr) -> null
        plr.equipment.weapon?.id in BOWS -> BowAttack(plr, victim)
        plr.equipment.weapon?.id.let { it == CHAINMACE || it == UrsineChainmace.CHARGED } -> ChainmaceAttack(plr, victim)
        plr.equipment.weapon?.id == AccursedSceptre.CHARGED -> AccursedSceptre.attack(plr, victim)
        else -> SceptreAttack(plr, victim, FIRE_BLAST.castAnimation, FIRE_BLAST.startGraphic, FIRE_BLAST.projectile,
                              FIRE_BLAST.endGraphic)
    }

    /**
     * Returns how accurate an attack on [victim] is, in percent of an ordinary one. The bonus against the monsters of
     * the Wilderness multiplies the [own] accuracy of the attack.
     */
    fun accuracyPercent(victim: Mob, own: Int = 100): Int = if (hasBonus(victim)) own * (100 + BONUS_PERCENT) / 100 else own

    /**
     * The damage of an attack on [victim], with the bonus if it applies.
     *
     * @param accuracy How accurate the attack is by itself, in percent of an ordinary one.
     * @param defence The defence that the attack is rolled against if that is not the one of its style.
     */
    internal fun request(attacker: Player, victim: Mob, type: CombatDamageType, accuracy: Int = 100,
                         defence: EquipmentBonus? = null): CombatDamageRequest.Builder {
        val request = CombatDamageRequest.builder(attacker, victim, type)
        val percent = accuracyPercent(victim, accuracy)
        if (percent != 100) {
            request.setBaseAccuracy(CombatFormula.calculateHitChance(attacker, victim, type, percent, defence))
        }
        if (hasBonus(victim)) {
            request.setPercentBonusStrength(BONUS_PERCENT / 100.0)
        }
        return request
    }

    /**
     * Takes the ether of one attack.
     *
     * @return `false` if there is none left, and the attack can't happen.
     */
    internal fun useEther(attacker: Player): Boolean {
        if (ChargedWeapons.use(attacker) == null) return false
        if (ChargedWeapons.chargesLeft(attacker.equipment.weapon) == 0) {
            attacker.sendMessage("Your weapon has used its last charge.")
        }
        return true
    }

    private class ChainmaceAttack(attacker: Player, victim: Mob) :
        PlayerMeleeCombatAttack(attacker, victim, attacker.combat.styleDef) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MELEE).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? =
            if (useEther(attacker)) super.onAttack(damage) else null
    }

    /**
     * Returns [style] with the range of the bows, which is longer than that of other short bows.
     */
    fun bowStyle(style: CombatStyleDefinition) = CombatStyleDefinition(
        style.type, style.speed, style.attackAnimation, style.defenceAnimation, style.config, style.bonus, style.button,
        style.stance, if (style.type == CombatStyle.SHORTBOW_LONGRANGE) BOW_RANGE + 1 else BOW_RANGE, style.exp)

    /**
     * A shot of a bow, which makes its own arrows.
     */
    open class BowAttack(attacker: Player, victim: Mob) :
        PlayerRangedCombatAttack(attacker, victim, bowStyle(attacker.combat.styleDef), attacker.combat.ammoDef) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.RANGED).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? =
            if (useEther(attacker)) super.onAttack(damage) else null
    }

    /**
     * The spell of a sceptre, which needs no runes and sounds like Fire Blast.
     */
    open class SceptreAttack(attacker: Player, victim: Mob, cast: Animation, start: Graphic?,
                             projectile: BiFunction<Mob, Mob, LocalProjectile>, end: Graphic?) :
        PlayerMagicCombatAttack(attacker, victim, cast, start, projectile, end, FIRE_BLAST.endSound, null, SCEPTRE_SPEED,
                                SCEPTRE_RANGE) {

        /**
         * How accurate the spell is by itself, in percent of an ordinary one.
         */
        protected open val accuracy: Int get() = 100

        /**
         * The highest hit of the spell, without the bonus against monsters of the Wilderness.
         */
        protected open fun maxHit(): Int = sceptreMaxHit(attacker.magic.level)

        override fun usesProjectileTiming() = true

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MAGIC, accuracy).setBaseMaxHit(maxHit()).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!useEther(attacker)) return null
            FIRE_BLAST.startSound?.let { attacker.playSound(it) }
            return damage
        }
    }
}

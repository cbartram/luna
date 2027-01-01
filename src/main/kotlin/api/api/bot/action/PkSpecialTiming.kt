package api.bot.action

import api.bot.action.PkSkillTuning.SpecialPlan
import api.combat.specialAttack.SpecialAttackHandler
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PrayerIcon
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatFormula.PhysicalType
import io.luna.game.model.mob.combat.damage.CombatDamageType
import kotlin.math.roundToInt

/**
 * Decides when a special attack is worth its energy in a fight against a player.
 *
 * Everything about the opponent comes from what a client shows: the health bar as of the last hit, the armour, the prayer
 * and the combat level. What a bot makes of that depends on its skill.
 *
 * @param bot The fighting bot.
 * @param skill Its skill in this fight.
 * @author cbartram
 */
class PkSpecialTiming(private val bot: Bot, private val skill: PkFightSkill) {

    private var plan = SpecialPlan.HEALTH_BAR
    private var health = 0
    private var comboUntil = -1L

    init {
        think()
    }

    /**
     * Returns whether the bot would use the special attack of [weapon] on [target] now.
     */
    fun wants(target: Player, weapon: Int): Boolean {
        if (now() <= comboUntil && target.look.healthPercent <= PkSkillTuning.COMBO_HEALTH) return true
        if (plan != SpecialPlan.KILL) return target.look.healthPercent <= health
        val level = skill.level(Area.SPECIALS)
        val needed = PkSkillTuning.killChance(level) * if (isOpen(target, weapon)) PkSkillTuning.OPENING else 1.0
        return killChance(target, weapon) >= needed
    }

    /**
     * Makes a new plan after a special attack. A bot that knows combos goes on with the next one while it has the energy.
     */
    fun used() {
        think()
        if (PkSkillTuning.combines(skill.level(Area.SPECIALS))) comboUntil = now() + COMBO_TICKS
    }

    private fun now(): Long = bot.world.currentTick

    /**
     * Whether [target] cannot answer well at the moment: it is held in place, or it just changed its prayer and that does not
     * stop [weapon].
     */
    private fun isOpen(target: Player, weapon: Int): Boolean {
        val look = target.look
        if (look.isHeld) return true
        return look.overheadTick >= 0 && now() - look.overheadTick <= OPENING_TICKS && !isStopped(target, PkSpecial.of(weapon) ?: return false)
    }

    private fun isStopped(target: Player, special: PkSpecial): Boolean = target.look.overhead ==
        (if (special.type == CombatDamageType.RANGED) PrayerIcon.PROTECT_FROM_MISSILES else PrayerIcon.PROTECT_FROM_MELEE)

    private fun think() {
        plan = PkSkillTuning.specialPlan(skill.level(Area.SPECIALS), skill.random)
        health = PkSkillTuning.specialHealth(plan, skill.random)
    }

    /**
     * Estimates the chance that the special attack of [weapon] kills [target]. A bot that knows combos counts its own attack
     * that is about to land, and a second special attack. An opponent may eat before that, unless it comes at once.
     */
    fun killChance(target: Player, weapon: Int): Double {
        val special = PkSpecial.of(weapon) ?: return 0.0
        val combines = PkSkillTuning.combines(skill.level(Area.SPECIALS))
        val hits = List(special.hits) { Hit(maximumHit(target, weapon, special), accuracy(target, weapon, special)) } +
            if (combines && special.instant) listOfNotNull(landing(target)) else emptyList()
        val health = healthLeft(target)
        val once = chanceOfAtLeast(health, hits)
        if (!combines || bot.combat.specialBar.energy < 2 * SpecialAttackHandler.getDrain(weapon)) return once
        val twice = chanceOfAtLeast(health, hits + hits.take(special.hits))
        return maxOf(once, twice * if (special.instant) 1.0 else PkSkillTuning.SECOND_SPECIAL)
    }

    /**
     * Returns the bot's own melee attack of this tick or the last one, which no client has shown to land yet. The time until
     * the next attack tells when it was.
     */
    private fun landing(target: Player): Hit? {
        val since = bot.combat.weapon.styleDef.speed - bot.combat.attackDelay
        if (since !in 0..1 || bot.combat.target !== target || bot.combat.weapon.isRanged || bot.combat.magic.isAutocasting) return null
        val weapon = bot.equipment.weapon?.id ?: return null
        val plain = PkSpecial.PLAIN
        return Hit(maximumHit(target, weapon, plain), accuracy(target, weapon, plain))
    }

    /**
     * Estimates the hitpoints that [target] has left, from its combat level and its health bar. A bot with good judgement
     * counts a meal that it saw since.
     */
    fun healthLeft(target: Player): Int {
        val look = target.look
        val maximum = (HEALTH_BASE + target.combatLevel * HEALTH_PER_LEVEL).coerceIn(10.0, 99.0)
        val bar = (maximum * look.healthPercent / 100).roundToInt().coerceAtLeast(1)
        val ate = look.consumeTick > look.healthTick && PkSkillTuning.countsMeals(skill.level(Area.JUDGEMENT))
        return if (ate) (bar + MEAL).coerceAtMost(maximum.roundToInt()) else bar
    }

    private fun maximumHit(target: Player, weapon: Int, special: PkSpecial): Int {
        val ranged = special.type == CombatDamageType.RANGED
        // The strength of a shot is that of the arrows, which the bot wears whatever it holds.
        val usual = if (ranged) CombatFormula.calculatePhysicalMaxHit(bot, PhysicalType.RANGED) else
            CombatFormula.calculatePhysicalMaxHit(bot, PhysicalType.MELEE, bot.combat.weapon.styleDef.stance,
                with(weapon, EquipmentBonus.STRENGTH))
        val maximum = usual * special.damage
        return (if (isStopped(target, special)) maximum * PROTECTED_SHARE else maximum).toInt().coerceAtLeast(1)
    }

    private fun accuracy(target: Player, weapon: Int, special: PkSpecial): Double {
        val ranged = special.type == CombatDamageType.RANGED
        val (attacks, defences, level) = if (ranged)
            Triple(listOf(EquipmentBonus.RANGED_ATTACK), listOf(EquipmentBonus.RANGED_DEFENCE), bot.skill(Skill.RANGED).level)
            else Triple(MELEE_ATTACKS, MELEE_DEFENCES, bot.skill(Skill.ATTACK).level)
        val best = attacks.indices.maxBy { with(weapon, attacks[it]) }
        val attack = (level + 8) * (with(weapon, attacks[best]) + 64.0).coerceAtLeast(1.0) * special.accuracy
        val defence = (defenceLevel(target) + 8) * (shown(target, defences[best]) + 64.0).coerceAtLeast(1.0)
        return if (attack > defence) 1 - (defence + 2) / (2 * (attack + 1)) else attack / (2 * (defence + 1))
    }

    /**
     * Returns the bot's own [bonus] as it would be with [weapon] in its hand.
     */
    private fun with(weapon: Int, bonus: EquipmentBonus): Int {
        fun of(id: Int?) = id?.let { EquipmentDefinition.ALL.get(it).orElse(null)?.getBonus(bonus.index) } ?: 0
        return bot.equipment.getBonus(bonus) - of(bot.equipment.weapon?.id) + of(weapon)
    }

    internal data class Hit(val maximum: Int, val accuracy: Double)

    companion object {
        private const val HEALTH_BASE = 10.0
        private const val HEALTH_PER_LEVEL = 0.8
        private const val MEAL = 14
        private const val PROTECTED_SHARE = 0.6

        /**
         * How long a bot goes on with its combo, and how long a changed prayer counts as an opening.
         */
        private const val COMBO_TICKS = 6
        private const val OPENING_TICKS = 3
        private val MELEE_ATTACKS = listOf(EquipmentBonus.STAB_ATTACK, EquipmentBonus.SLASH_ATTACK, EquipmentBonus.CRUSH_ATTACK)
        private val MELEE_DEFENCES = listOf(EquipmentBonus.STAB_DEFENCE, EquipmentBonus.SLASH_DEFENCE, EquipmentBonus.CRUSH_DEFENCE)

        /**
         * Returns the sum of [bonus] over the armour that a client shows on [target].
         */
        fun shown(target: Player, bonus: EquipmentBonus): Int = worn(target).sumOf { it.getBonus(bonus.index) }

        private fun worn(target: Player): List<EquipmentDefinition> = (0..Equipment.AMMUNITION).mapNotNull { slot ->
            EquipmentDefinition.ALL.get(target.look.getEquipment(slot)).orElse(null)
        }

        /**
         * Guesses the Defence level of [target]. Somebody whose armour needs none is taken for a pure.
         */
        private fun defenceLevel(target: Player): Double {
            val needed = worn(target).flatMap { it.requirements }.filter { it.id == Skill.DEFENCE }.maxOfOrNull { it.level } ?: 1
            return if (needed <= 10) 10.0 else maxOf(needed.toDouble(), target.combatLevel * 0.65)
        }

        /**
         * Returns the chance that [hits] add up to at least [needed]. Each hit deals anything up to its maximum alike.
         */
        internal fun chanceOfAtLeast(needed: Int, hits: List<Hit>): Double {
            var totals = doubleArrayOf(1.0)
            for (hit in hits) {
                val next = DoubleArray(totals.size + hit.maximum)
                val each = hit.accuracy / (hit.maximum + 1)
                for (total in totals.indices) {
                    next[total] += totals[total] * (1 - hit.accuracy)
                    for (damage in 0..hit.maximum) next[total + damage] += totals[total] * each
                }
                totals = next
            }
            return (needed.coerceAtLeast(0) until totals.size).sumOf { totals[it] }
        }
    }
}

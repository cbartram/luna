package api.bot.action

import api.bot.action.trading.BotTradeIntentions
import api.predef.ext.*
import game.skill.magic.Magic
import game.skill.magic.RuneRequirement
import game.skill.magic.SpellCost
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.Weapon
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * Decides when a bot holds its opponent in place, and with which spell.
 *
 * A bot only knows what it saw: when its opponent stopped, which spell did it, and when it walked again. A good one knows
 * how long the spell lasts and that nothing holds the opponent for a moment after it, so its next one comes in time.
 * Others cast too early or too late.
 *
 * @param bot The fighting bot.
 * @param skill Its skill in this fight.
 * @author cbartram
 */
class PkFreezing(private val bot: Bot, private val skill: PkFightSkill) {

    private var opponent: Player? = null
    private var held = false
    private var freedAt = -1L
    private var nextThought = 0L
    private var casting: CombatSpellDefinition? = null
    private var castingUntil = 0L

    /**
     * Whether the bot is about to cast a spell that holds. It keeps its gear until then.
     */
    fun isCasting(target: Player): Boolean {
        val spell = casting ?: return false
        if (bot.combat.magic.selectedSpell == spell && bot.world.currentTick <= castingUntil && opponent === target &&
            target.isViewableFrom(bot)) return true
        if (bot.combat.magic.selectedSpell == spell) bot.combat.magic.selectedSpell = CombatSpellDefinition.NONE
        casting = null
        return false
    }

    /**
     * Makes the next attack on [target] a spell that holds it, if the bot wants that now.
     */
    fun cast(target: Player): Boolean {
        val now = bot.world.currentTick
        look(target, now)
        if (now < nextThought || bot.combat.attackDelay > 1) return false
        nextThought = now + skill.reaction(Area.FREEZING)
        if (held || !skill.roll(PkSkillTuning.freezes(skill.level(Area.FREEZING)))) return false
        if (now < freedAt + immuneTicks() || !helps(target)) return false
        val spell = spell(target) ?: return false
        if (!bot.actionHandler.combat.selectAndUseSpell(spell.spell)) return false
        bot.log("Holding ${target.username} with ${spell.spell.name.lowercase()}.")
        casting = spell
        castingUntil = now + CASTING_TICKS
        return true
    }

    /**
     * Takes in whether [target] stands still against its will.
     */
    private fun look(target: Player, now: Long) {
        if (opponent !== target) {
            opponent = target
            held = false
            freedAt = -IMMUNE_TICKS
            nextThought = now + skill.reaction(Area.FREEZING)
        }
        val holds = target.look.isHeld
        if (held && !holds) freedAt = now
        held = holds
    }

    /**
     * How long the bot waits after its opponent walked again. Who does not know better tries at once, for nothing.
     */
    private fun immuneTicks(): Long =
        if (skill.roll(PkSkillTuning.knowsImmunity(skill.level(Area.FREEZING)))) IMMUNE_TICKS else 0

    /**
     * Whether a held [target] is worth an attack: it could not reach the bot, could not get away from it, or the bot gets the
     * time it needs to eat.
     */
    private fun helps(target: Player): Boolean {
        if (bot.spellbook == Spellbook.ANCIENT) return true
        val shoots = bot.combat.weapon.isRanged || bot.combat.magic.isAutocasting
        val enemyShoots = WeaponDefinition.ALL.get(target.look.getEquipment(Equipment.WEAPON))
            .map { it.type in Weapon.BOWS || it.type in CombatLoadout.thrown || it.type == Weapon.STAFF }.orElse(false)
        val near = bot.position.isWithinDistance(target.position, 1)
        return shoots && !enemyShoots || !shoots && !near || bot.healthPercent <= PkSkillTuning.FREEZE_TO_EAT
    }

    /**
     * Returns the strongest spell that holds and that the bot can cast now with some hope to hit.
     */
    private fun spell(target: Player): CombatSpellDefinition? {
        val spells = if (bot.spellbook == Spellbook.ANCIENT) ICE else HOLDS
        val spell = spells.map { it.def }.firstOrNull { spell ->
            spell.spellbook == bot.spellbook && BotCombatActionHandler.mayGainExperience(bot, Skill.MAGIC) && bot.skill(Skill.MAGIC).level >= spell.level &&
                BotCombatActionHandler.canUseSpellbook(bot, spell.spellbook) &&
                Magic.spellCost(bot, spell.level, spell.required) is SpellCost.Castable
        } ?: return null
        return spell.takeIf { CombatFormula.calculateHitChance(bot, target, CombatDamageType.MAGIC) >= PkSkillTuning.FREEZE_ACCURACY }
    }

    companion object {
        val HOLDS = listOf(CombatSpell.ENTANGLE, CombatSpell.SNARE, CombatSpell.BIND)
        val ICE = listOf(CombatSpell.ICE_BARRAGE, CombatSpell.ICE_BLITZ, CombatSpell.ICE_BURST, CombatSpell.ICE_RUSH)

        /**
         * For how long nothing holds somebody again after a spell ended.
         */
        private const val IMMUNE_TICKS = 5L
        private const val CASTING_TICKS = 6L
        private const val CASTS = 10

        /**
         * Puts runes for the best spell of [bot] that holds on its shopping list, so that it has them on its next trip. Ancient
         * casters have them already, because their ice is a spell like their others.
         */
        fun wantRunes(bot: Bot) {
            if (bot.preferences.pk?.styles()?.uses(Skill.MAGIC) != true || bot.spellbook != Spellbook.REGULAR ||
                !BotCombatActionHandler.mayGainExperience(bot, Skill.MAGIC)) return
            val spell = HOLDS.map { it.def }.firstOrNull { bot.skill(Skill.MAGIC).staticLevel >= it.level } ?: return
            for (rune in spell.required.filterIsInstance<RuneRequirement>()) {
                if (bot.totalItemAmount(rune.rune.id) < rune.amount * CASTS) {
                    BotTradeIntentions.recordStockTarget(bot, rune.rune.id, rune.amount * CASTS)
                }
            }
        }
    }
}

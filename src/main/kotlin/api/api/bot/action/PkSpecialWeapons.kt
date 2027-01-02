package api.bot.action

import api.bot.action.trading.BotGearDemand
import api.bot.action.trading.BotSavingGoal
import api.bot.action.trading.BotTradeIntentions
import api.predef.ext.*
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build

/**
 * The second weapons that a player killer wants for their special attacks: which ones fit its build, which one it still
 * lacks, and which ones it brings along.
 *
 * @author cbartram
 */
object PkSpecialWeapons {

    private val DAGGER = PkSpecial.DRAGON_DAGGER
    private val MAUL = PkSpecial.GRANITE_MAUL
    private val SHORTBOW = PkSpecial.MAGIC_SHORTBOW

    /**
     * Returns the special weapons that fit the build of [bot], the one it wants most first. Levels do not count here.
     */
    fun ofBuild(bot: Bot): List<PkSpecial> {
        val pk = bot.preferences.pk ?: return emptyList()
        if (bot.preferences.isSkiller) return emptyList()
        val melee = when {
            !pk.styles().uses(Skill.ATTACK) -> emptyList()
            pk.build() == Build.GMAUL_PURE -> listOf(MAUL, DAGGER)
            else -> listOf(DAGGER, MAUL)
        }
        // The bow is also the main weapon of an archer, and no second one.
        val ranged = if (pk.styles().uses(Skill.RANGED)) listOf(SHORTBOW) else emptyList()
        return if (pk.build() == Build.RANGER_PURE || pk.build() == Build.RANGED_TANK) ranged + melee else melee + ranged
    }

    /**
     * Returns the versions of [special] that [bot] may wield, the best first.
     */
    fun wieldable(bot: Bot, special: PkSpecial): List<Int> = special.weapons.filter { id ->
        EquipmentDefinition.ALL.get(id).map { it.meetsAllRequirements(bot) }.orElse(false)
    }.sortedDescending()

    /**
     * Returns the version of [special] that [bot] has on it or in its bank, if any.
     */
    fun owned(bot: Bot, special: PkSpecial): Int? = wieldable(bot, special).firstOrNull { bot.totalItemAmount(it) > 0 }

    /**
     * Returns the weapon that [bot] should get next, or `null` if it has all that it can wield.
     */
    fun wanted(bot: Bot): Int? = missing(bot).firstOrNull()

    /**
     * Returns all weapons that [bot] can wield and does not own, the one it wants most first. Nobody may sell that one, and
     * then the next will do. Poison is for the bot to put on, so it looks for the plain version.
     */
    fun missing(bot: Bot): List<Int> = ofBuild(bot).mapNotNull { special ->
        special.weapons.min().takeIf { id ->
            owned(bot, special) == null && id in wieldable(bot, special) && ItemDefinition.ALL.get(id).map { it.isTradeable }.orElse(false)
        }
    }

    /**
     * Puts the missing weapons on the shopping list of [bot] once they fit in the ordinary gear budget. A dearer one is a saving
     * goal first. It is a need of its own, because a better main weapon in the same slot does not replace it.
     */
    fun remember(bot: Bot, now: Long) {
        for (id in missing(bot)) {
            val price = bot.world.economy.getPrice(id)
            val goal = BotSavingGoal.current(bot)
            if (goal != null && goal.itemId != id && BotSavingGoal.delays(bot, id, price)) continue
            if (bot.canUseWantedItem(id) && price <= BotGearDemand.equipmentAllowance(bot)) {
                BotTradeIntentions.recordStockTarget(bot, id, 1, now)
            }
        }
    }

    /**
     * Returns the special weapons that [bot] has on it now, whatever its build.
     */
    fun carried(bot: Bot): List<Int> = (bot.inventory.filterNotNull() + bot.equipment.filterNotNull())
        .map { it.id }.distinct().filter { PkSpecial.of(it) != null }

    /**
     * Returns the special weapons among the belongings of [bot] that it does not sell.
     */
    fun kept(bot: Bot): Set<Int> = ofBuild(bot).mapNotNullTo(LinkedHashSet()) { owned(bot, it) }
}

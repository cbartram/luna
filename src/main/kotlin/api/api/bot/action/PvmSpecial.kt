package api.bot.action

import api.attr.Attr
import api.combat.specialAttack.SpecialAttackHandler
import api.predef.*
import engine.controllers.Controllers.inMultiArea
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.SpecialAttackType
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Uses the special attack of a bot's weapon against monsters, by clicking the special bar of its combat tab.
 *
 * What a special is for decides when it is used:
 * - **Damage** (dragon dagger, longsword, mace and halberd, granite maul, abyssal whip, magic shortbow and longbow,
 * seercull): whenever there is energy and the monster has enough hitpoints left for it to matter.
 * - **Draining** (Darklight): only on a boss or a monster with many hitpoints, early in the fight, while its Defence
 * is not lowered far yet.
 * - **Crowd** (dragon two handed sword, rune throwing axe): only with a second attacker beside the bot in a multi
 * combat area, since against one monster it is an ordinary hit.
 * - **Self** (Excalibur, dragon battleaxe): only early against a boss, while the boost would not overwrite a better one.
 *
 * Left out, because they do nothing useful against a monster: the dragon scimitar (it only stops protection prayers),
 * the dragon spear (no damage, and it drops the bot's own target), the dragon axe (Woodcutting), the rune claws (the
 * slower swing costs more than the extra damage) and the rod of Ivandis (holds a juvinate, which its own activity does).
 *
 * A dextrous bot clicks almost at once. Others are later, and a clumsy one sometimes forgets for a while. The wait is
 * rolled for each bot and chance, so a group does not fire together.
 *
 * A bot carrying a special weapon beside its main one can switch to it through [switchTo]. What it owes is kept on the
 * bot, so [check] gives it back even when the script that switched is gone.
 *
 * @author cbartram
 */
class PvmSpecial(private val bot: Bot, private val random: Random = Random.Default) {

    companion object {

        /**
         * A monster with fewer hitpoints than this is as good as dead.
         */
        const val MINIMUM_HITPOINTS = 20

        /**
         * The hitpoints from which a monster that is not a boss is worth draining.
         */
        const val TOUGH_HITPOINTS = 100

        /**
         * Below this share of its own hitpoints a bot has eating or leaving to think about.
         */
        const val BUSY_HEALTH_PERCENT = 40

        private val USES = mapOf(
            SpecialAttackType.DRAGON_DAGGER to Use.DAMAGE,
            SpecialAttackType.DRAGON_LONGSWORD to Use.DAMAGE,
            SpecialAttackType.DRAGON_MACE to Use.DAMAGE,
            SpecialAttackType.DRAGON_HALBERD to Use.DAMAGE,
            SpecialAttackType.GRANITE_MAUL to Use.DAMAGE,
            SpecialAttackType.ABYSSAL_WHIP to Use.DAMAGE,
            SpecialAttackType.MAGIC_SHORTBOW to Use.DAMAGE,
            SpecialAttackType.MAGIC_LONGBOW to Use.DAMAGE,
            SpecialAttackType.DARK_BOW to Use.DAMAGE,
            SpecialAttackType.SEERCULL to Use.DAMAGE,
            SpecialAttackType.VOIDWAKER to Use.DAMAGE,
            SpecialAttackType.DARKLIGHT to Use.DRAIN,
            SpecialAttackType.DRAGON_2H_SWORD to Use.CROWD,
            SpecialAttackType.RUNE_THROWN_AXE to Use.CROWD,
            SpecialAttackType.EXCALIBUR to Use.DEFENCE,
            SpecialAttackType.DRAGON_BATTLE_AXE to Use.STRENGTH
        )

        /**
         * The specials of bows, which shoot nothing without arrows that fit.
         */
        private val BOWS = setOf(SpecialAttackType.MAGIC_SHORTBOW, SpecialAttackType.MAGIC_LONGBOW,
            SpecialAttackType.SEERCULL, SpecialAttackType.DARK_BOW)

        /**
         * The specials that fire two arrows and do nothing with one.
         */
        private val TWO_ARROWS = setOf(SpecialAttackType.MAGIC_SHORTBOW, SpecialAttackType.DARK_BOW)

        /**
         * The weapon and shield to put back on after a switch for a special attack.
         */
        private var Bot.specialReturn by Attr.nullableObj(Return::class)

        private val buttons = HashMap<Int, Int?>()

        /**
         * Whether the special of [weapon] is ever used against monsters.
         */
        fun usable(weapon: Int): Boolean = SpecialAttackType.IDS[weapon] in USES

        /**
         * The special button inside the special bar [bar].
         */
        private fun buttonIn(bar: Int): Int? = buttons.getOrPut(bar) {
            val pending = ArrayDeque<Int>().apply { add(bar) }
            val visited = HashSet<Int>()
            while (pending.isNotEmpty()) {
                val id = pending.removeFirst()
                if (id in SpecialAttackHandler.BUTTONS) return@getOrPut id
                if (visited.add(id)) WidgetDefinition.ALL[id].orElse(null)?.children?.let(pending::addAll)
            }
            null
        }
    }

    private enum class Use { DAMAGE, DRAIN, CROWD, DEFENCE, STRENGTH }

    private class Return(val weapon: Int, val shield: Int?, val special: Int)

    /**
     * The monster that the current chance to use a special is against.
     */
    private var opponent: Npc? = null

    /**
     * The tick from which the bot clicks, or `-1` while it has no chance to.
     */
    private var readyAt = -1L

    /**
     * No click before this tick: a click is on its way, or the bot forgot.
     */
    private var quietUntil = 0L

    /**
     * Whether a switch to a special weapon is waiting to be undone.
     */
    val switched: Boolean get() = bot.specialReturn != null

    /**
     * Looks at the worn weapon once, and clicks the special bar when it is time.
     *
     * @param fight The monsters the bot is fighting, or `null` if it isn't fighting.
     */
    fun check(fight: PvmFight?) {
        val weapon = bot.equipment.weapon?.id
        if (switched && (fight == null || weapon == null || !wants(weapon, fight))) {
            giveBack()
            return
        }
        if (weapon == null) return
        val target = fight?.primary
        if (target == null || !wants(weapon, fight) || bot.combat.target !== target) {
            readyAt = -1L
            return
        }
        val bar = bot.combat.specialBar
        if (bar.isActivated || bar.isForced || bar.isLocked) return
        val now = bot.world.currentTick
        if (target !== opponent) {
            opponent = target
            readyAt = -1L
        }
        if (now < quietUntil) return
        if (readyAt < 0) {
            val dexterity = bot.personality.dexterity
            val forgets = 0.6 * (0.7 - dexterity).coerceAtLeast(0.0) * (1.0 - 0.5 * bot.personality.intelligence)
            // A bot that fetched a weapon for its special remembers why.
            if (!switched && random.nextDouble() < forgets) {
                quietUntil = now + random.nextInt(30, 61)
                return
            }
            val late = if (bot.personality.isDextrous) 0 else ((1.0 - dexterity) * 10).roundToInt()
            readyAt = now + random.nextInt(0, 3) + random.nextInt(0, late + 1)
        }
        if (now < readyAt) return
        val button = bot.combat.weapon.typeDef.special?.let { buttonIn(it.bar) } ?: return
        bot.log("Using the special attack of ${itemName(weapon)} on ${target.def().name} " +
                    "with ${bar.energy}% energy.")
        bot.output.clickButton(button)
        readyAt = -1L
        quietUntil = now + 2
    }

    /**
     * Whether the special of [weapon] would do something for the bot in [fight] right now.
     */
    fun wants(weapon: Int, fight: PvmFight): Boolean {
        val use = USES[SpecialAttackType.IDS[weapon] ?: return false] ?: return false
        if (bot.combat.specialBar.energy < SpecialAttackHandler.getDrain(weapon)) return false
        if (bot.healthPercent < BUSY_HEALTH_PERCENT) return false
        val magic = bot.combat.magic
        if (magic.isAutocasting) return false
        val target = fight.primary
        if (!target.isAlive || target.health < MINIMUM_HITPOINTS) return false
        if (!canFire(weapon)) return false
        return when (use) {
            Use.DAMAGE -> true
            Use.DRAIN -> (target.isBoss || target.totalHealth >= TOUGH_HITPOINTS) &&
                target.healthPercent >= 50 && target.defence.level * 5 > target.defence.staticLevel * 4
            Use.CROWD -> bot.inMultiArea() && fight.attackers.any { it !== target && it.isWithinDistance(bot, 1) }
            Use.DEFENCE -> target.isBoss && target.healthPercent >= 50 &&
                bot.defence.level <= bot.defence.staticLevel
            Use.STRENGTH -> target.isBoss && target.healthPercent >= 50 &&
                bot.strength.level <= bot.strength.staticLevel && bot.attack.level <= bot.attack.staticLevel
        }
    }

    /**
     * Whether the worn ammunition is enough for the special of [weapon], which is always true without a bow.
     */
    fun canFire(weapon: Int): Boolean = SpecialAttackType.IDS[weapon] !in BOWS || loaded(weapon)

    private fun loaded(bow: Int): Boolean {
        val ammo = bot.equipment[Equipment.AMMUNITION] ?: return false
        val arrows = if (SpecialAttackType.IDS[bow] in TWO_ARROWS) 2 else 1
        return ammo.amount >= arrows &&
            CombatLoadout.usableAmmo(bow).any { ammo.id in it.ammo }
    }

    /**
     * Wields the carried [weapon] for its special, remembering what to put back on.
     *
     * @return `true` if the bot now wields it.
     */
    suspend fun switchTo(weapon: Int): Boolean {
        val worn = bot.equipment.weapon?.id
        val shield = bot.equipment.shield?.id
        val twoHanded = equipDef(weapon).isTwoHanded
        // A two handed weapon sends the shield to the inventory, beside the weapon that takes the other one's slot.
        if (twoHanded && shield != null && bot.inventory.isFull) return false
        // Recorded before equipping, since pausing a script mid equip doesn't stop the swap.
        if (!switched && worn != null) bot.specialReturn = Return(worn, shield.takeIf { twoHanded }, weapon)
        return bot.actionHandler.equipment.equip(weapon)
    }

    /**
     * Puts the main weapon and shield back on after [switchTo], by clicking them in the inventory. It doesn't wait, so
     * a script that is being stopped can still call it. The switch counts as undone once both are worn, so a click
     * that did nothing is sent again by a later call. It is forgotten when the bot no longer carries what it owes, as
     * after a death, or when something else has wielded another weapon.
     */
    fun giveBack() {
        val owed = bot.specialReturn ?: return
        val worn = bot.equipment.weapon?.id
        if (worn != null && worn != owed.weapon && worn != owed.special) {
            bot.specialReturn = null
            return
        }
        var clicked = false
        if (worn != owed.weapon) clicked = wield(owed.weapon)
        val shield = owed.shield
        if (shield != null && bot.equipment.shield?.id != shield) clicked = wield(shield) || clicked
        if (!clicked) bot.specialReturn = null
    }

    private fun wield(id: Int): Boolean {
        val index = bot.inventory.computeIndexForId(id)
        return index >= 0 && bot.output.sendInventoryItemClick(2, index, id)
    }
}

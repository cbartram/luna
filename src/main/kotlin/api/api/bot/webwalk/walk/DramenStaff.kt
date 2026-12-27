package api.bot.webwalk.walk

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.BotActionHandler
import api.bot.bank.BankFetch
import game.content.fairyRings.FairyRings
import game.content.sailing.Entrana
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot

/**
 * The Dramen staff that every bot owns for the fairy rings. A bot keeps it in its bank until a trip needs it, wields it
 * only to travel, and takes up its old weapon again.
 *
 * The weapon is remembered in the save of the bot, so that a trip cut short by a death, a reflex or a logout is made
 * good when it stops, logs in or next walks.
 *
 * @author cbartram
 */
object DramenStaff {

    /**
     * The weapon that the bot put away for the staff, or `0` if it wielded none.
     */
    private var Bot.weaponBeforeStaff by Attr.int().persist("dramen_staff_weapon")

    /**
     * Gives [bot] a staff if it has none in its inventory, equipment or bank. It goes into the bank only, so a
     * bot with a full bank gets it at a later login.
     */
    fun give(bot: Bot) {
        val id = FairyRings.DRAMEN_STAFF
        if (bot.inventory.contains(id) || bot.equipment.contains(id) || bot.bank.contains(id)) return
        val staff = Item(id)
        if (bot.bank.hasSpaceFor(staff)) {
            bot.bank.add(staff)
        }
    }

    /**
     * Wields the carried staff.
     *
     * @return `true` if the bot wields it now.
     */
    suspend fun wield(bot: Bot, handler: BotActionHandler): Boolean {
        if (FairyRings.wieldsStaff(bot)) return true
        bot.weaponBeforeStaff = bot.equipment[Equipment.WEAPON]?.id ?: 0
        return handler.equipment.equip(FairyRings.DRAMEN_STAFF)
    }

    /**
     * Takes the staff out of the bot's hands, if it is there: back to the weapon that it wielded before, or to no weapon
     * if it had none or no longer carries it.
     *
     * @return `false` if the weapon is carried and could not be taken up.
     */
    suspend fun putAway(bot: Bot, handler: BotActionHandler): Boolean {
        if (!FairyRings.wieldsStaff(bot)) return true
        val weapon = bot.weaponBeforeStaff
        if (weapon != 0 && bot.inventory.contains(weapon)) return handler.equipment.equip(weapon)
        handler.equipment.unequip(Equipment.WEAPON)
        return true
    }

    /**
     * Clicks the old weapon back into the bot's hands without waiting, for a script that is being stopped and for a bot
     * that logs in with the staff wielded.
     */
    fun handBack(bot: Bot) {
        if (!FairyRings.wieldsStaff(bot)) return
        val weapon = bot.weaponBeforeStaff
        val index = if (weapon == 0) -1 else bot.inventory.computeIndexForId(weapon)
        if (index >= 0) bot.output.sendInventoryItemClick(2, index, weapon)
    }

    /**
     * Banks a staff that the bot carries, which the monks of Entrana take for a weapon.
     *
     * @return `true` if the bot carries none now.
     */
    suspend fun bank(bot: Bot, handler: BotActionHandler): Boolean {
        val id = FairyRings.DRAMEN_STAFF
        if (!bot.inventory.contains(id) && !bot.equipment.contains(id)) return true
        return BankFetch.store(bot, listOf(id)).fetched
    }

    /**
     * Whether the bot has something that the monks of Entrana turn away besides a staff, which [bank] puts away.
     */
    fun carriesOtherForbidden(bot: Bot): Boolean = (bot.inventory.asSequence() + bot.equipment.asSequence())
        .any { it != null && it.id != FairyRings.DRAMEN_STAFF && Entrana.isForbidden(it) }
}

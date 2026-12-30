package game.player.command

import api.combat.magic.CombatSpellHandler.resetAutocast
import engine.combat.status.StatusEffectType
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerRights
import io.luna.game.model.mob.Spellbook

/**
 * Rank rules, healing and spellbooks for the staff commands.
 *
 * @author cbartram
 */
object StaffTools {

    /**
     * Returns the rank named by [input], such as `mod` or `administrator`, or `null` when there is none.
     */
    fun rank(input: String): PlayerRights? = when (input.trim().lowercase()) {
        "player" -> PlayerRights.PLAYER
        "mod", "moderator" -> PlayerRights.MODERATOR
        "admin", "administrator" -> PlayerRights.ADMINISTRATOR
        "dev", "developer" -> PlayerRights.DEVELOPER
        else -> null
    }

    /**
     * Whether staff ranked [actor] may punish or change a player ranked [target]. Only lower ranks can be.
     */
    fun outranks(actor: PlayerRights, target: PlayerRights) = target < actor

    /**
     * Whether staff ranked [actor] may move another player from rank [current] to rank [wanted]. Developers may make
     * any change, so a promotion to developer can be undone. Everyone else may only change players below them, to a
     * rank below their own.
     */
    fun canChangeRank(actor: PlayerRights, current: PlayerRights, wanted: PlayerRights) =
        actor == PlayerRights.DEVELOPER || current < actor && wanted < actor

    /**
     * Restores every drained skill of [plr] (hitpoints and prayer included) to its static level, cures poison, and
     * fills run energy and special attack energy. Boosted skills keep their boost.
     */
    fun heal(plr: Player) {
        for (skill in plr.skills) {
            if (skill.level < skill.staticLevel) {
                skill.level = skill.staticLevel
            }
        }
        plr.status.remove(StatusEffectType.POISONED)
        plr.runEnergy = 100.0
        plr.combat.specialBar.energy = 100
        plr.combat.specialBar.update()
    }

    /**
     * Returns the spellbook named by [input], such as `ancients` or `standard`, or `null` when there is none.
     */
    fun spellbook(input: String): Spellbook? = when (input.trim().lowercase()) {
        "standard", "regular" -> Spellbook.REGULAR
        "ancient", "ancients" -> Spellbook.ANCIENT
        else -> null
    }

    /**
     * Switches [plr] to [spellbook] and clears the selected and autocast spells, which belong to the other book.
     */
    fun switchSpellbook(plr: Player, spellbook: Spellbook) {
        plr.spellbook = spellbook
        plr.combat.magic.selectedSpell = CombatSpellDefinition.NONE
        plr.combat.magic.resetAutocast()
    }
}

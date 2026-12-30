package game.item.consumable

import engine.controllers.Controllers.inWilderness
import engine.controllers.FeroxEnclave
import game.content.castleWars.CastleWarsGame
import game.skill.magic.RuneRequirement
import game.skill.magic.SpellRequirement
import io.luna.game.model.Position
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.CombatSpell

/**
 * The rules of the blighted supplies, which only work in and around the Wilderness and in Castle Wars.
 *
 * @author cbartram
 */
object BlightedItems {

    /**
     * The Blighted ancient ice sack, which stands in for all runes of one ice spell.
     */
    const val ICE_SACK = 8050

    /**
     * What a player reads who uses one of the supplies elsewhere.
     */
    const val ELSEWHERE = "You can only use blighted items in the Wilderness."

    private val ICE_SPELLS = setOf(CombatSpell.ICE_RUSH, CombatSpell.ICE_BURST, CombatSpell.ICE_BLITZ,
        CombatSpell.ICE_BARRAGE)

    /**
     * Whether the blighted supplies work where [plr] is.
     */
    fun worksFor(plr: Player): Boolean = plr.inWilderness() || worksAt(plr.position)

    /**
     * Whether [position] is one of the places outside the Wilderness where the blighted supplies work.
     */
    internal fun worksAt(position: Position): Boolean = FeroxEnclave.contains(position) || inMageArenaBank(position) ||
        CastleWarsGame.inArena(position) || CastleWarsGame.inWaitingRoom(position) ||
        CastleWarsGame.inSpawnRoom(position)

    /**
     * Whether a sack in the inventory of [plr] pays for a cast of [spell].
     */
    fun sackPaysFor(plr: Player, spell: CombatSpellDefinition): Boolean =
        spell.spell in ICE_SPELLS && plr.inventory.contains(ICE_SACK) && worksFor(plr)

    /**
     * What a cast needs besides the sack.
     */
    fun withoutRunes(required: List<SpellRequirement>): List<SpellRequirement> =
        required.filterNot { it is RuneRequirement }

    private fun inMageArenaBank(position: Position): Boolean =
        position.z == 0 && position.x in 2529..2546 && position.y in 4711..4723
}

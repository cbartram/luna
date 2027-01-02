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
import io.luna.game.model.mob.varp.Varp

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
     * The Blighted entangle sack, which stands in for all runes of Bind, Snare or Entangle.
     */
    const val ENTANGLE_SACK = 8198

    /**
     * The Blighted teleport spell sack, which stands in for all runes of Tele Block.
     */
    const val TELEPORT_SACK = 8199

    /**
     * The varp that is 1 while the blighted supplies work where the player is. The client lights the ice spells by it
     * for a player with a sack.
     */
    const val WORKS_HERE_VARP = 713

    /**
     * What a player reads who uses one of the supplies elsewhere.
     */
    const val ELSEWHERE = "You can only use blighted items in the Wilderness."

    private val SACKS = mapOf(
        CombatSpell.ICE_RUSH to ICE_SACK,
        CombatSpell.ICE_BURST to ICE_SACK,
        CombatSpell.ICE_BLITZ to ICE_SACK,
        CombatSpell.ICE_BARRAGE to ICE_SACK,
        CombatSpell.BIND to ENTANGLE_SACK,
        CombatSpell.SNARE to ENTANGLE_SACK,
        CombatSpell.ENTANGLE to ENTANGLE_SACK,
        CombatSpell.TELEBLOCK to TELEPORT_SACK
    )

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
     * Tells the client of [plr] whether the blighted supplies work here, when it does not know that yet.
     */
    fun showWhetherTheyWork(plr: Player) {
        val value = if (worksFor(plr)) 1 else 0
        if (plr.cachedVarps[WORKS_HERE_VARP] != value) {
            plr.sendVarp(Varp(WORKS_HERE_VARP, value))
        }
    }

    /**
     * The sack in the inventory of [plr] that pays for a cast of [spell], or `null` if none does.
     */
    fun sackFor(plr: Player, spell: CombatSpellDefinition): Int? =
        SACKS[spell.spell]?.takeIf { plr.inventory.contains(it) && worksFor(plr) }

    /**
     * What a cast needs besides the sack.
     */
    fun withoutRunes(required: List<SpellRequirement>): List<SpellRequirement> =
        required.filterNot { it is RuneRequirement }

    private fun inMageArenaBank(position: Position): Boolean =
        position.z == 0 && position.x in 2529..2546 && position.y in 4711..4723
}

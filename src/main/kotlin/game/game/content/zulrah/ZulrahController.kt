package game.content.zulrah

import game.combat.npcHooks.zulrah.Zulrah
import game.content.privateLair.LairController
import game.content.privateLair.LairCopy
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * Looks after a player on their copy of Zulrah's shrine. Nobody can attack her while she is under water.
 *
 * @author cbartram
 */
class ZulrahController(player: Player, copy: LairCopy) : LairController(player, copy) {

    override fun combat(victim: Mob): Boolean = victim !is Zulrah || !victim.fight.isSubmerged
}

package game.content.bryophyta

import api.drops.DropTable
import api.drops.DropTableItem
import api.drops.DropTableItemList
import engine.controllers.Controllers.inWilderness
import game.skill.slayer.Slayer
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.Entity
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * The roll for a mossy key that comes on top of the other drops of a moss giant or of Bryophyta. Moss giants in the
 * Wilderness give it more often, and so do all of them to somebody whose Slayer task they are.
 *
 * @param usual How often the monster gives it.
 * @param onTask How often it does to a player on a task, wherever it stands.
 * @param inWilderness How often it does in the Wilderness.
 * @author cbartram
 */
class MossyKeyDropTable(private val usual: Double, private val onTask: Double,
                        private val inWilderness: Double = usual) : DropTable() {

    override fun computeTable(mob: Mob?, source: Entity?): DropTableItemList = key(chance(mob, source))

    override fun computePossibleItems(): DropTableItemList = key(usual)

    private fun key(chance: Double) = listOf(DropTableItem(BryophytaLair.MOSSY_KEY, 1..1, chance))

    /**
     * Returns the chance that [mob] gives a key to [source].
     */
    fun chance(mob: Mob?, source: Entity?): Double = when {
        mob != null && source is Player && isTaskOf(source, mob) -> onTask
        mob != null && mob.inWilderness() -> inWilderness
        else -> usual
    }

    /**
     * Whether [player] hunts moss giants for a Slayer master. A task from Krystilia only counts in the Wilderness.
     */
    private fun isTaskOf(player: Player, mob: Mob): Boolean {
        val task = player.activeSlayerTask ?: return false
        return task.task == SlayerTaskType.MOSS_GIANT && Slayer.countsAt(task.assignee, mob.position)
    }
}

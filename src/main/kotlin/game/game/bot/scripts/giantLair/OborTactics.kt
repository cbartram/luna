package game.bot.scripts.giantLair

import api.bot.boss.BossTarget
import engine.bot.coordinator.CombatCoordinator
import engine.controllers.WildernessLocatableController
import game.bot.scripts.giantLair.GiantLairTactics.KeyCamp
import game.content.obor.OborLair
import game.obj.crossings.ImportedObjects

/**
 * How bots fight Obor. They climb down to him and then hold their ground: whoever he walks up to prays against his club,
 * and everybody else against his rocks.
 *
 * @author cbartram
 */
object OborTactics : GiantLairTactics {

    private val ROCKS = ImportedObjects.number(29491)

    override val target = BossTarget.OBOR
    override val lair = OborLair
    override val gates = setOf(ImportedObjects.number(29486), ImportedObjects.number(29487))
    override val exits = setOf(ImportedObjects.number(29488), ImportedObjects.number(29489))
    override val chests = setOf(ImportedObjects.number(56380))

    /**
     * All the places with hill giants, of which those in the Wilderness give the key twice as often.
     */
    override val camps = CombatCoordinator.hillGiantCamps.map { (zone, readiness) ->
        val rate = if (WildernessLocatableController.inside(zone.inside)) OborLair.WILDERNESS_KEY_RATE else OborLair.KEY_RATE
        KeyCamp(zone, CombatCoordinator.HILL_GIANT, readiness, rate)
    }

    /**
     * Climbs down the rocks to where he can be fought.
     */
    override suspend fun arrive(script: GiantLairBotScript): Boolean {
        script.click(1, setOf(ROCKS)) { isDown(script) }
        return isDown(script)
    }

    /**
     * Climbs up the rocks to the ledge with the gate.
     */
    override suspend fun depart(script: GiantLairBotScript): Boolean {
        script.click(1, setOf(ROCKS)) { !isDown(script) }
        return !isDown(script)
    }

    private fun isDown(script: GiantLairBotScript): Boolean =
        script.copy?.real(script.bot.position)?.let(OborLair::isSafe) == false
}

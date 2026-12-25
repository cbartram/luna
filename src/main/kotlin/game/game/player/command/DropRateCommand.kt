package game.player.command

import api.drops.DropMultipliers
import api.drops.DropTableHandler
import api.predef.*

/**
 * Shows and changes how often monsters drop what sets them apart, for `::droprate`. Changes last until the server stops.
 *
 * @author cbartram
 */
object DropRateCommand {

    /**
     * The most that the command multiplies by.
     */
    const val MAX_MULTIPLIER = 1_000

    private const val USAGE = "Usage: ::droprate [0-$MAX_MULTIPLIER|reset] [monster]"

    /**
     * How many monsters are on one line of the chatbox.
     */
    private const val MONSTERS_ON_LINE = 3

    /**
     * Does what the [words] after `::droprate` ask for.
     *
     * @return What to tell the player, line by line.
     */
    fun run(words: List<String>): List<String> {
        val first = words.firstOrNull() ?: return show()
        // Without a multiplier the configured one is used.
        val multiplier = if (first.equals("reset", ignoreCase = true)) null else multiplier(first) ?: return listOf(USAGE)
        val monster = words.drop(1).joinToString(" ")
        return if (monster.isEmpty()) changeAll(multiplier) else changeOne(monster, multiplier)
    }

    private fun show(): List<String> {
        val multipliers = DropTableHandler.multipliers
        return listOf("Unique drops are ${DropMultipliers.format(multipliers.everywhere)} as common as normal.") +
            multipliers.monsters.entries.chunked(MONSTERS_ON_LINE).map { line ->
                line.joinToString(", ") { (name, multiplier) -> "$name ${DropMultipliers.format(multiplier)}" }
            }
    }

    private fun changeAll(multiplier: Double?): List<String> {
        val changed = if (multiplier == null) DropMultipliers.configured() else
            DropTableHandler.multipliers.withEverywhere(multiplier)
        DropTableHandler.multipliers = changed
        return listOf("Unique drops are now ${DropMultipliers.format(changed.everywhere)} as common as normal.") +
            if (changed.monsters.isEmpty()) emptyList() else
                listOf("Monsters with a multiplier of their own: ${changed.monsters.size}. See ::droprate.")
    }

    private fun changeOne(monster: String, multiplier: Double?): List<String> {
        val npc = CommandInput.npcs(monster).firstOrNull() ?: return listOf("There is no NPC called '$monster'.")
        val name = npcDef(npc).name
        val uniques = DropTableHandler.getNpcDropTables().uniquesOf(name).size
        if (uniques == 0) {
            return listOf("$name has no unique drops.")
        }
        val changed = DropTableHandler.multipliers.with(name, multiplier ?: DropMultipliers.configured().ownOf(name))
        DropTableHandler.multipliers = changed
        return listOf("$name now drops its uniques ($uniques) ${DropMultipliers.format(changed.of(name))} as often as normal.")
    }

    /**
     * Reads a multiplier such as `5`, `5x` or `2.5`, or returns `null` if [text] is none that is allowed.
     */
    private fun multiplier(text: String): Double? =
        text.lowercase().removeSuffix("x").toDoubleOrNull()?.takeIf { it in 0.0..MAX_MULTIPLIER.toDouble() }
}

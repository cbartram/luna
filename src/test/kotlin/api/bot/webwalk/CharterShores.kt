package api.bot.webwalk

import com.google.gson.JsonParser
import game.content.charterShips.CharterPort
import game.content.charterShips.CharterShips
import game.obj.entrances.GwenithBoat
import io.luna.game.model.Position
import io.luna.game.model.`object`.GameObject
import io.luna.util.parser.impl.ImportedNpcs
import java.nio.file.Files
import java.nio.file.Path

/**
 * What [NewAreaRoutes] checks for the charter ships and the row boat of Gwenith.
 *
 * @author cbartram
 */
internal object CharterShores {

    /**
     * How many tiles must be in reach of a dock. The smallest place with one is an island of 521 tiles.
     */
    private const val SMALLEST_SHORE = 500

    /**
     * Puts the row boat in the water, as the server does when it starts.
     */
    fun placeBoat(): GameObject? {
        GwenithBoat.place()
        return GwenithBoat.find()
    }

    /**
     * Finds docks that lead nowhere and crews that passengers cannot walk to. A low wall is enough for that, and nothing
     * else shows it.
     *
     * @param reach Returns the tiles that can be walked to from a tile.
     */
    fun problems(reach: (Position) -> Set<Position>): List<String> {
        val crews = Files.newBufferedReader(Path.of("data", "game", "world", "npc_spawns.jsonc"))
            .use { JsonParser.parseReader(it) }.asJsonArray.map { it.asJsonObject }
            .filter { ImportedNpcs.idOf(it) in CharterShips.CREW }.map { it.getAsJsonObject("position") }
            .map { Position(it["x"].asInt, it["y"].asInt, it["z"].asInt) }
        return CharterPort.entries.flatMap { port ->
            val ashore = reach(port.dock)
            val nowhere = if (ashore.size < SMALLEST_SHORE) listOf("the dock of $port only leads to ${ashore.size} tiles")
                else emptyList()
            nowhere + crews.filter { CharterPort.near(it) == port && it !in ashore }
                .map { "the crew at $it is cut off from the dock of $port" }
        }
    }
}

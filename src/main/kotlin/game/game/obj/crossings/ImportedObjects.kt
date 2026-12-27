package game.obj.crossings

import com.google.gson.JsonParser
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.`object`.GameObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * The numbers that the objects of the imported areas have in the cache.
 *
 * The map importer gives them numbers after the last 377 one, which change whenever its list of areas does. It writes
 * them to a file by their Old School number, so scripts name objects by that.
 *
 * @author cbartram
 */
object ImportedObjects {

    /**
     * The first number after the objects of the 377 cache.
     */
    const val FIRST = 14_974

    private val FILE = Path.of("data", "game", "world", "imported_objects.json")

    /**
     * The numbers in the cache by Old School number.
     */
    val all: Map<Int, Int> by lazy {
        Files.newBufferedReader(FILE).use { reader ->
            JsonParser.parseReader(reader).asJsonObject.entrySet().associate { it.key.toInt() to it.value.asInt }
        }
    }

    /**
     * Returns the number in the cache of the Old School object [id].
     */
    fun number(id: Int): Int = requireNotNull(all[id]) {
        "Object $id is not in $FILE. Add it to SCRIPTED in the file of its area in data/tools/maps/areas and run the importer."
    }

    /**
     * Finds the imported objects that are called one of [names] and offer [action], such as trees and rocks. Their
     * numbers need no entry in the file. There are none in a cache without the imported areas.
     */
    fun named(names: Set<String>, action: String): List<GameObjectDefinition> =
        if (names.isEmpty()) emptyList()
        else GameObjectDefinition.ALL.filterNotNull().filter {
            it.id() >= FIRST && it.name in names && it.actions.contains(action)
        }

    /**
     * If [obj] is the 377 object [id], or an imported one with the same name and options. On the squares that the
     * importer replaced, such as those of Varrock, the ladders, stairs and sinks stand where the 377 ones did and have
     * other numbers.
     */
    fun standsFor(obj: GameObject, id: Int): Boolean {
        if (obj.id == id) return true
        if (obj.id < FIRST) return false
        val imported = obj.def() ?: return false
        return GameObjectDefinition.ALL.get(id).filter { it.name == imported.name && it.actions == imported.actions }.isPresent
    }
}

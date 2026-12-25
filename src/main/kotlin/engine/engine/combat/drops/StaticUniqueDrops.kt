package engine.combat.drops

import com.google.gson.annotations.SerializedName
import io.luna.util.GsonUtils
import io.luna.util.parser.impl.ImportedNpcs
import org.apache.logging.log4j.LogManager
import java.nio.file.Path

/**
 * The unique drops that somebody chose for some NPCs, for monsters where the rule of [api.drops.NpcDropTables] finds the
 * wrong ones.
 *
 * @property classicIds The numbers of the 377 NPCs that these drops belong to.
 * @property oldSchoolIds The Old School numbers of the imported NPCs that these drops belong to.
 * @property items The ids of the items, not those of their bank notes.
 * @author cbartram
 */
class StaticUniqueDrops(@SerializedName("ids") private val classicIds: List<Int>?,
                        @SerializedName("old_school_ids") private val oldSchoolIds: List<Int>?,
                        val items: List<Int>) {

    companion object {
        private val logger = LogManager.getLogger(StaticUniqueDrops::class.java)

        val PATH: Path = Path.of("data", "game", "def", "npcs", "uniques.jsonc")

        /**
         * Reads the chosen unique drops by the ids of their NPCs. A file with any mistake counts as empty, so that monsters
         * keep their drops.
         */
        fun read(path: Path = PATH): Map<Int, Set<Int>> = try {
            GsonUtils.readAsType(path, Array<StaticUniqueDrops>::class.java)
                .flatMap { entry -> entry.ids.map { it to entry.items.toSet() } }.toMap()
        } catch (e: Exception) {
            logger.error("The unique drops of monsters could not be read.", e)
            emptyMap()
        }
    }

    /**
     * The numbers in the cache of all NPCs that these drops belong to.
     */
    val ids: List<Int>
        get() = classicIds.orEmpty() + oldSchoolIds.orEmpty().map { ImportedNpcs.npc(it) }
}

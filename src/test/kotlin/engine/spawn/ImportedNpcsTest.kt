package engine.spawn

import api.bot.webwalk.TestCache
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import game.content.charterShips.CharterPort
import game.content.charterShips.CharterShips
import game.npc.spawn.ferries.Ferryman
import io.luna.game.model.Position
import io.luna.game.model.collision.CollisionFlag
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks the NPCs that the map importer added against the installed cache, and where they stand. A cache of another import
 * has other NPCs under their numbers, so a failure here can mean that the number files and the cache do not belong together.
 *
 * @author cbartram
 */
class ImportedNpcsTest {

    /**
     * A spawn of the data file in one of the squares that the importer added or replaced.
     */
    private data class Spawn(val id: Int, val x: Int, val y: Int, val z: Int, val still: Boolean, val flies: Boolean,
                             val onFurniture: Boolean)

    companion object {

        private const val SOLID = CollisionFlag.LOC or CollisionFlag.GROUND_DECOR or CollisionFlag.BLOCK_WALK

        /**
         * Those whose own place is part of a counter, a stage, a boat or a cell: bankers, orators, the auction and its
         * slaves, a few people who sit, lie or stand on something, and the Nightmare and her totems. They never leave it.
         */
        private val ON_FURNITURE = listOf(2038, 7960, 9718, 9719, 8323, 8324, 9746, 9725, 9726, 7994, 7985, 1616, 2035, 9202, 10583,
                                          1613, 1633, 1634, 3089, 2148, 2149, 2150, 2151, 9434, 9437, 9440, 9443, 9460, 6621)

        /**
         * The new squares where only NPCs of the 377 cache stand: the Feldip Hills, the Necropolis, two of the coast east of
         * Meiyerditch and the swamp north of Slepe.
         */
        private val CLASSIC_SQUARES = listOf(38 to 45, 51 to 42, 57 to 49, 58 to 50, 58 to 53)

        private fun read(path: String) = AreaFiles.read(Path.of(path)).map { it.asJsonObject }

        private fun spawn(it: JsonObject): Spawn {
            val at = it.getAsJsonObject("position")
            return Spawn(ImportedNpcs.idOf(it), at["x"].asInt, at["y"].asInt, at["z"].asInt, !it.has("wander"),
                         it.has("route_strategy") && it["route_strategy"].asString == "BLOCKED", it.has("on_furniture"))
        }

        /** The fishing spot of lava eels, which lies in lava. */
        private const val LAVA_EEL_SPOT = 800

        /**
         * The entries of the spawn files of the areas.
         */
        private val areaEntries: List<JsonObject> by lazy {
            AreaFiles.of(Path.of("data/game/world/npc_spawns.jsonc"))
                .flatMap { GsonUtils.readAsType(it, JsonArray::class.java) }.map { it.asJsonObject }
        }

        private val spawns: List<Spawn> by lazy {
            read("data/game/world/npc_spawns.jsonc").map(::spawn)
        }

        private val fights: List<JsonObject> by lazy {
            read("data/game/def/npcs/npc_combat.jsonc").filter { it.has("old_school_id") }
        }

        /**
         * The new squares: those with imported NPCs, those of the spawn files of the areas, those of the ferry landings and
         * [CLASSIC_SQUARES]. The crews of the
         * charter ships do not count, because they stand on the 377 map too.
         */
        private val newSquares: Set<Pair<Int, Int>> by lazy {
            val imported = ImportedNpcs.all().values.toSet() - CharterShips.CREW
            spawns.filter { it.id in imported }.map { it.x / 64 to it.y / 64 }.toSet() + CLASSIC_SQUARES +
                areaEntries.map(::spawn).map { it.x / 64 to it.y / 64 } +
                Ferryman.values().map { it.landing.x / 64 to it.landing.y / 64 } - PARTLY_NEW_SQUARES -
                AVAS_SQUARE - KRYSTILIAS_SQUARE
        }

        /**
         * The square of Draynor Manor, where only Ava is new. The undead trees around it stand on the trees of the 377 map.
         */
        private val AVAS_SQUARE = 48 to 52

        /**
         * The square of Edgeville, where only Krystilia is new. [api.bot.webwalk.areas.RevenantCavesRoutes] checks her tile.
         */
        private val KRYSTILIAS_SQUARE = 48 to 54

        /**
         * The square of the Rellekka docks, of which only the end of a pier is new. Its gulls sit on the 377 sea.
         */
        private val PARTLY_NEW_SQUARES = setOf(41 to 57)

        private val squares: Set<Pair<Int, Int>> by lazy {
            newSquares + AVAS_SQUARE + CharterPort.entries.map { it.dock.x / 64 to it.dock.y / 64 } +
                spawns.filter { it.id in CharterShips.CREW }.map { it.x / 64 to it.y / 64 }
        }

        private val map: NewerMap by lazy { NewerMap(squares) }
    }

    @Test
    fun numbersBelongToTheNpcsOfTheList() {
        TestCache.require377()
        val folder = Path.of("data/tools/maps/areas")
        val areaLists = Files.list(folder).use { files -> files.filter { it.toString().endsWith(".npcs.txt") }.sorted().toList() }
        val listed = (listOf(Path.of("data/tools/maps/npcs.txt")) + areaLists).flatMap { Files.readAllLines(it) }
            .filter { it.isNotBlank() && !it.startsWith("#") }.distinctBy { it.split(" ")[0] }
        assertEquals(listed.size, ImportedNpcs.all().size)
        for (line in listed) {
            val (words, name) = line.split("  # ")
            val definition = map.npcs[ImportedNpcs.npc(words.split(" ")[0].toInt())]
            assertEquals(name, definition.name, line)
            assertTrue("Enchant" !in definition.actions, line)
            // Only bankers collect from the Grand Exchange, and only in a cache that has its options. The priestess has what
            // players lost at Zulrah's shrine.
            assertTrue("Collect" !in definition.actions ||
                    name in setOf("Banker", "Yusuf", "Magnus Gram", "TzHaar-Ket-Yil", "Priestess Zul-Gwenwynig"), line)
        }
    }

    @Test
    fun everyoneWhoCanBeAttackedHasAFight() {
        TestCache.require377()
        val fighters = fights.map { ImportedNpcs.idOf(it) }
        assertEquals(fighters.size, fighters.toSet().size)
        // A whirlpool is disturbed to fight what hides under it.
        val whirlpool = ImportedNpcs.npc(493)
        val attackable = ImportedNpcs.all().values.filter { "Attack" in map.npcs[it].actions || it == whirlpool }
        assertEquals(attackable.toSet(), fighters.toSet())

        // Finding the number of an animation fails if it was not imported.
        for (fight in fights) {
            for (use in listOf("attack_animation", "defence_animation", "death_animation")) {
                assertTrue(ImportedNpcs.animation(fight[use].asInt) > 0, "$use of $fight")
            }
        }
    }

    @Test
    fun nobodyStandsInAWallOnWaterOrInSomebodyElse() {
        TestCache.require377()
        val furniture = ON_FURNITURE.map { ImportedNpcs.npc(it) }.toSet()
        val imported = ImportedNpcs.all().values.toSet()
        val problems = ArrayList<String>()
        val taken = HashMap<Triple<Int, Int, Int>, Spawn>()
        // Imported NPCs come last, so that they are the ones to blame for a tile that is taken.
        for (spawn in spawns.filter { it.x / 64 to it.y / 64 in squares }.sortedBy { it.id in imported }) {
            val definition = map.npcs[spawn.id]
            val name = "${definition.name} ${spawn.id} at ${spawn.x}, ${spawn.y}, ${spawn.z}"
            val judged = spawn.id in imported || spawn.x / 64 to spawn.y / 64 in newSquares
            if (definition.name == "Fishing spot") {
                if (judged && spawn.id != LAVA_EEL_SPOT && !map.isWater(spawn.x, spawn.y, spawn.z)) problems += "$name is not in the water"
                continue
            }
            // The whirlpools of the Kraken Cove turn in its pools, whose floor is not one of the map's water floors.
            if (spawn.id == ImportedNpcs.npc(493)) continue
            for (x in spawn.x until spawn.x + definition.size) {
                for (y in spawn.y until spawn.y + definition.size) {
                    val flags = map.flags(x, y, spawn.z)
                    val free = when {
                        // A spawn file of an area marks such a spawn with "on_furniture".
                        spawn.onFurniture || spawn.id in furniture -> spawn.still
                        spawn.flies -> flags and CollisionFlag.LOC == 0
                        else -> flags and SOLID == 0 && !map.isWater(x, y, spawn.z)
                    }
                    if (judged && !free) problems += "$name stands in something"
                    val other = taken.put(Triple(x, y, spawn.z), spawn)
                    if (other != null && spawn.id in imported) problems += "$name stands in ${map.npcs[other.id].name}"
                }
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun ferriesLandOnDryGround() {
        TestCache.require377()
        for (ferryman in Ferryman.values()) {
            val at = ferryman.landing
            assertEquals(0, map.flags(at.x, at.y, at.z) and SOLID, "$ferryman")
            assertTrue(!map.isWater(at.x, at.y, at.z), "$ferryman")
        }
    }

    @Test
    fun charterShipsLandOnDryGroundBesideTheirCrew() {
        TestCache.require377()
        val crews = spawns.filter { it.id in CharterShips.CREW }.groupBy { CharterPort.near(Position(it.x, it.y, it.z)) }
        assertEquals(CharterPort.entries.toSet(), crews.keys)
        for (port in CharterPort.entries) {
            val at = port.dock
            assertEquals(CharterShips.CREW, crews.getValue(port).map { it.id }.toSet(), "$port")
            assertEquals(0, map.flags(at.x, at.y, at.z) and SOLID, "$port")
            assertTrue(!map.isWater(at.x, at.y, at.z), "$port")
        }
    }
}

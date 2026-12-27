package engine.player

import api.bot.webwalk.TestCache
import com.google.gson.JsonParser
import io.luna.game.cache.Cache
import io.luna.game.cache.codec.MapDecoder
import io.luna.game.model.Position
import io.luna.game.model.def.MusicDefinition
import io.luna.game.model.def.MusicLibrary
import io.luna.util.parser.impl.MusicDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Keeps every map square that players can reach in the music catalog. A square with floor that has no track has to be
 * given one in data/game/def/music.jsonc, or be listed in [UNPLAYED] when nobody can get there.
 *
 * @author cbartram
 */
class MusicCoverageTest {

    companion object {

        /**
         * Map squares that have floor but that nobody walks on: filler and spare copies of the 377 map, and the
         * backdrops of cutscenes, during which the music from before goes on.
         */
        private val UNPLAYED: Set<Pair<Int, Int>> = setOf(
            28 to 70, 31 to 70, 32 to 49, 32 to 50, 32 to 70, 32 to 77, 36 to 72, 36 to 73, 36 to 74, 37 to 74,
            37 to 152, 38 to 73, 38 to 82, 38 to 149, 38 to 153, 38 to 155, 39 to 82, 40 to 72, 40 to 73,
            41 to 72, 41 to 74, 42 to 72, 42 to 73, 42 to 74, 42 to 150, 43 to 72, 43 to 74, 43 to 148,
            43 to 150, 43 to 154, 44 to 145, 52 to 154
        )

        private lateinit var library: MusicLibrary
        private lateinit var tracked: Set<Pair<Int, Int>>

        @JvmStatic
        @BeforeAll
        fun load() {
            val parser = MusicDefinitionFileParser()
            val tracks: List<MusicDefinition> = Files.newBufferedReader(parser.filePath).use { reader ->
                parser.newParser(reader).map { parser.convert(it.asJsonObject) }
            }
            library = MusicLibrary(tracks)
            tracked = tracks.flatMap { it.musicRegions }.map { (it.id() shr 8) to (it.id() and 255) }.toSet()
        }

        /**
         * The squares of the installed cache with at least one tile that has a floor and is not blocked.
         */
        private fun squaresWithFloor(): Set<Pair<Int, Int>> {
            val cache = Cache()
            cache.open()
            cache.runDecoders(null, MapDecoder())
            cache.waitForDecoders()
            cache.close()
            return cache.mapIndexTable.tileSet.filter { (_, grid) ->
                var floor = false
                grid.forEach { if (!it.isBlocked && (it.underlay != 0 || it.overlay != 0)) floor = true }
                floor
            }.map { (index, _) -> index.region.id shr 8 to (index.region.id and 255) }.toSet()
        }
    }

    @Test
    fun everyReachableSquareHasATrack() {
        TestCache.require377()
        val silent = (squaresWithFloor() - tracked - UNPLAYED).sortedWith(compareBy({ it.first }, { it.second }))
        assertTrue(silent.isEmpty()) {
            "Map squares without music, by x and y: " + silent.joinToString { "${it.first},${it.second}" }
        }
    }

    @Test
    fun unplayedSquaresHaveNoNpcsAndNoTrack() {
        val spawns = Files.newBufferedReader(Path.of("data/game/world/npc_spawns.jsonc")).use {
            JsonParser.parseReader(it)
        }.asJsonArray.map { it.asJsonObject.getAsJsonObject("position") }
            .map { it["x"].asInt / 64 to it["y"].asInt / 64 }.toSet()
        assertEquals(emptySet<Pair<Int, Int>>(), UNPLAYED intersect spawns)
        assertEquals(emptySet<Pair<Int, Int>>(), UNPLAYED intersect tracked)
    }

    @Test
    fun newerAreasAndFloorsPlayTheirTracks() {
        assertPlays("Crystal Cave", Position(33 * 64, 150 * 64))
        assertPlays("City of the Dead", Position(49 * 64, 41 * 64))
        assertPlays("Sea Shanty 2", Position(40 * 64, 44 * 64))
        assertPlays("Dance of the Undead", Position(56 * 64, 50 * 64))
        assertPlays("Dead Quiet", Position(59 * 64, 152 * 64))
        assertPlays("Beyond", Position(45 * 64, 155 * 64))
        assertPlays("Pharaoh's Tomb", Position(3040, 4696, 2))
        assertPlays("The Enchanter", Position(52 * 64, 150 * 64, 0))
        assertPlays("Roll the Bones", Position(52 * 64, 150 * 64, 1))
        assertPlays("Golden Touch", Position(52 * 64, 150 * 64, 2))
    }

    private fun assertPlays(name: String, position: Position) {
        assertEquals(name, library.getMusic(position).orElseThrow().name, position.toString())
    }
}

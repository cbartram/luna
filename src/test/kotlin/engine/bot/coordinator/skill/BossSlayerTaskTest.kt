package engine.bot.coordinator.skill

import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.ImmutableList
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Tests which bosses of the Wilderness lairs count for a Slayer task, and to which of them a task leads bots.
 *
 * @author cbartram
 */
class BossSlayerTaskTest {

    private companion object {

        @JvmStatic
        @BeforeAll
        fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            // A task finds its places by the names of its monsters, which only the cache has.
            for ((id, name) in mapOf(105 to "Bear", ImportedNpcs.npc(11992) to "Artio", ImportedNpcs.npc(6609) to "Callisto",
                                     ImportedNpcs.npc(6610) to "Venenatis")) {
                if (NpcDefinition.ALL.get(id).isEmpty) {
                    NpcDefinition.ALL.storeDefinition(NpcDefinition(id, name, "", 1, -1, -1, -1, -1, -1, 32,
                                                                    ImmutableList.of(), false, 1, null))
                }
                assertEquals(name, NpcDefinition.ALL.retrieve(id).name)
            }
        }

        val MINE = SubZone.LEGENDS_GUILD_MINE to setOf("Bear")
        val ARTIO = SubZone.ARTIO_LAIR to setOf("Artio")
    }

    private fun bot(level: Int): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.combatLevel).thenReturn(level)
        `when`(it.slayer.staticLevel).thenReturn(50)
    }

    @Test
    fun `Artio and Callisto count as bears`() {
        assertTrue(SlayerTaskType.BEAR.npcs.containsAll(listOf(11992, 6609).map { ImportedNpcs.npc(it) }))
    }

    @Test
    fun `a task leads bots to Artio, unless it is one of the Wilderness, and never to Callisto`() {
        fun zones(wilderness: Boolean) =
            SlayerScriptFactory.ordinaryCamps(SlayerTaskType.BEAR, wilderness).map { it.first.zone }.toSet()
        assertEquals(emptySet<SubZone>(), zones(wilderness = true), "one bot fits in the den of Artio, so it is no place for Krystilia")
        assertEquals(setOf(SubZone.ARTIO_LAIR, SubZone.LEGENDS_GUILD_MINE), zones(wilderness = false))
    }

    @Test
    fun `Venenatis counts as a spider, but no task leads a bot to her`() {
        assertTrue(ImportedNpcs.npc(6610) in SlayerTaskType.SPIDER.npcs)
        for (wilderness in listOf(true, false)) {
            val zones = SlayerScriptFactory.ordinaryCamps(SlayerTaskType.SPIDER, wilderness).map { it.first.zone }.toSet()
            assertFalse(SubZone.VENENATIS_LAIR in zones)
        }
    }

    @Test
    fun `bots take bear tasks, but not those of the Wilderness`() {
        for (level in listOf(40, 100)) {
            val bot = bot(level)
            assertFalse(SlayerScriptFactory.assignmentBlocked(bot, SlayerTaskType.BEAR))
            assertTrue(SlayerScriptFactory.assignmentBlocked(bot, SlayerTaskType.BEAR, wilderness = true))
        }
    }

    @Test
    fun `a bot goes to Artio alone or to the other bears, never to both`() {
        val camps = mapOf(MINE, ARTIO)
        assertEquals(mapOf(ARTIO), SlayerScriptFactory.placesOf(camps) { true })
        assertEquals(mapOf(MINE), SlayerScriptFactory.placesOf(camps) { false })
        assertEquals(mapOf(ARTIO), SlayerScriptFactory.placesOf(mapOf(ARTIO)) { false })
    }
}

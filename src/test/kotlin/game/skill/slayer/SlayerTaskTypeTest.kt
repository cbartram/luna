package game.skill.slayer

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import com.google.gson.JsonParser
import game.content.templeTrekking.Juvinates
import game.skill.slayer.Slayer.activeSlayerTask
import io.luna.Luna
import io.luna.game.model.Position
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.util.parser.impl.NpcCombatDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks which monsters count for the vampyre, crab and elf tasks, who assigns them and who can get them.
 *
 * @author cbartram
 */
class SlayerTaskTypeTest {

    companion object {
        private const val VAMPIRE = 1223
        private const val ROCK_CRAB = 1265
        private const val ELF_WARRIOR = 1183

        /** One monster of each task, with its hitpoints from the data of the server. */
        private val KILLED = mapOf(SlayerTaskType.VAMPYRE to VAMPIRE, SlayerTaskType.ROCK_CRAB to ImportedNpcs.npc(8297),
            SlayerTaskType.ELF to ImportedNpcs.npc(9184))

        @JvmStatic
        @BeforeAll
        fun load() {
            InventoryProductionFixtures.initializeCombat()
            val parser = NpcCombatDefinitionFileParser()
            Files.newBufferedReader(Path.of("data/game/def/npcs/npc_combat.jsonc")).use { reader ->
                JsonParser.parseReader(reader).asJsonArray.map { parser.convert(it.asJsonObject) }
                    .filter { it.id() in KILLED.values && NpcCombatDefinition.ALL.get(it.id()).isEmpty }
                    .forEach { NpcCombatDefinition.ALL.storeDefinition(it) }
            }
        }

        private fun osrs(vararg ids: Int) = ids.map { ImportedNpcs.npc(it) }
    }

    @Test
    fun theNewMonstersCount() {
        val expected = mapOf(
            // A feral vampire, juveniles, juvinates, Vyrewatch and sentinels.
            SlayerTaskType.VAMPYRE to listOf(VAMPIRE, 3532, 3525, 3576) +
                osrs(3692, 9731, 3694, 9727, 3717, 8300, 9735, 9756),
            SlayerTaskType.ROCK_CRAB to listOf(ROCK_CRAB, 1267, 2452, 3421) + osrs(8297),
            SlayerTaskType.ELF to listOf(ELF_WARRIOR) + osrs(9182, 9189, 9502))
        for ((task, npcs) in expected) {
            assertEquals(emptyList<Int>(), npcs - task.npcs, "$task")
        }
    }

    @Test
    fun noMonsterOfTheThreeCountsForAnotherTask() {
        val three = setOf(SlayerTaskType.VAMPYRE, SlayerTaskType.ROCK_CRAB, SlayerTaskType.ELF)
        for (task in three) {
            for (other in SlayerTaskType.entries - task) {
                assertEquals(emptySet<Int>(), task.npcs intersect other.npcs, "$task and $other")
            }
        }
    }

    @Test
    fun mastersAssignThemAsInOldSchool() {
        fun masters(type: SlayerTaskType) = SlayerMaster.entries
            .mapNotNull { master -> master.tasks.singleOrNull { it.type == type }?.let { master to (it.amount to it.weight) } }.toMap()
        assertEquals(mapOf(SlayerMaster.MAZCHNA to (10..20 to 6), SlayerMaster.VANNAKA to (10..20 to 7),
            SlayerMaster.CHAELDAR to (80..100 to 6), SlayerMaster.DURADEL to (100..210 to 8)), masters(SlayerTaskType.VAMPYRE))
        assertEquals(mapOf(SlayerMaster.MAZCHNA to (30..50 to 8), SlayerMaster.VANNAKA to (40..90 to 8),
            SlayerMaster.CHAELDAR to (70..130 to 8)), masters(SlayerTaskType.ROCK_CRAB))
        assertEquals(mapOf(SlayerMaster.VANNAKA to (30..70 to 7), SlayerMaster.CHAELDAR to (70..130 to 8),
            SlayerMaster.DURADEL to (110..170 to 4)), masters(SlayerTaskType.ELF))
    }

    @Test
    fun aKillLowersTheCountAndGivesExperience() {
        for ((type, npc) in KILLED) {
            val player = InventoryProductionFixtures.bot()
            player.activeSlayerTask = ActiveSlayerTask(type, SlayerMaster.VANNAKA, 10)
            Slayer.record(player, npc, Position(3200, 3280))
            assertEquals(9, player.activeSlayerTask?.remaining, "$type")
            val hitpoints = NpcCombatDefinition.ALL.retrieve(npc).hitpoints.toDouble()
            assertTrue(hitpoints > 0, "$type")
            verify(player.slayer).addExperience(hitpoints)
        }
    }

    @Test
    fun onlyAnyWeaponVampyresAreInTheListForIt() {
        assertEquals(emptySet<Int>(), Vampyres.ANY_WEAPON intersect Juvinates.SILVER_ONLY)
        assertTrue(Vampyres.ANY_WEAPON.containsAll(Vampyres.FERAL))
        assertTrue(SlayerTaskType.VAMPYRE.tip.contains("silver"))
    }

    @Test
    fun mastersSendPlayersToTheElvesByShip() {
        val player = InventoryProductionFixtures.bot()
        `when`(player.agility.staticLevel).thenReturn(1)
        assertFalse(Luna.settings().quests().gated())
        assertTrue(SlayerTaskType.ELF.hasAccess(player))
        assertTrue(SlayerTaskType.ELF.tipFor(player).any { "charter ship" in it })
        assertTrue(SlayerTaskType.VAMPYRE.hasAccess(player))
    }

    @Test
    fun everyTipFitsIntoADialogue() {
        val player = InventoryProductionFixtures.bot()
        for (task in listOf(SlayerTaskType.VAMPYRE, SlayerTaskType.ROCK_CRAB, SlayerTaskType.ELF)) {
            assertTrue(task.tipFor(player).size in 1..4, "$task")
            assertTrue(task.tipFor(player).all { it.length <= 55 }, "$task")
        }
    }

    @Test
    fun moreAtStakeMakesVampyreTasksLonger() {
        assertEquals(200..250, SlayerUnlock.MORE_AT_STAKE.amount)
        assertEquals(100, SlayerUnlock.MORE_AT_STAKE.cost)
        assertEquals(setOf(SlayerTaskType.VAMPYRE), SlayerUnlock.MORE_AT_STAKE.tasks)
    }

    @Test
    fun theMonstersOfTheGodWarsCountForTheirTasks() {
        mapOf(2233 to SlayerTaskType.OGRE, 2235 to SlayerTaskType.HILL_GIANT, 2241 to SlayerTaskType.HOBGOBLIN,
              2245 to SlayerTaskType.GOBLIN, 3133 to SlayerTaskType.HELLHOUND, 3135 to SlayerTaskType.WEREWOLF,
              3137 to SlayerTaskType.VAMPYRE, 3138 to SlayerTaskType.BLOODVELD, 3139 to SlayerTaskType.PYREFIEND,
              3140 to SlayerTaskType.ICEFIEND, 3169 to SlayerTaskType.AVIANSIE,
              3183 to SlayerTaskType.AVIANSIE, 2210 to SlayerTaskType.SPIRITUAL_CREATURE,
              3168 to SlayerTaskType.SPIRITUAL_CREATURE).forEach { (id, task) ->
            assertTrue(ImportedNpcs.npc(id) in task.npcs, "$id")
        }
    }

    @Test
    fun theGodWarsTasksNeedAWayIntoTheDungeons() {
        val player = InventoryProductionFixtures.bot()
        for (task in listOf(SlayerTaskType.AVIANSIE, SlayerTaskType.SPIRITUAL_CREATURE)) {
            `when`(player.agility.staticLevel).thenReturn(59)
            `when`(player.strength.staticLevel).thenReturn(59)
            assertFalse(task.hasAccess(player), "$task")
            `when`(player.strength.staticLevel).thenReturn(60)
            assertTrue(task.hasAccess(player), "$task")
            assertTrue(task.tipFor(player).size in 1..4, "$task")
            assertTrue(task.tipFor(player).all { it.length <= 55 }, "$task")
        }
    }

    @Test
    fun theMonstersOfTheAncientCavernCountForTheirTasks() {
        for (id in 1537..1541) assertTrue(ImportedNpcs.npc(id) in SlayerTaskType.SKELETON.npcs, "$id")
        val mithril = ImportedNpcs.npc(2919)
        assertTrue(mithril in SlayerTaskType.IRON_DRAGON.npcs && mithril in SlayerTaskType.STEEL_DRAGON.npcs)
        assertTrue(ImportedNpcs.npc(2918) in SlayerTaskType.GREEN_DRAGON.npcs)
    }
}

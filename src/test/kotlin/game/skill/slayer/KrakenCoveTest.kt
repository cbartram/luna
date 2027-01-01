package game.skill.slayer

import api.bot.action.CombatLoadout
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.coordinator.skill.SlayerScriptFactory
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.combat.npc.CampRules
import game.bot.scripts.combat.npc.SlayerKit
import game.bot.scripts.combat.npc.SlayerTargetCamp
import game.combat.npcHooks.CaveKrakens
import io.luna.game.model.Position
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Spellbook
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path
import java.util.EnumSet

/**
 * Checks the assignments of the Kraken Cove and that only they open its monsters to attacks.
 *
 * @author cbartram
 */
class KrakenCoveTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    @Test
    fun mastersAssignTheMonstersOfTheCove() {
        assertEquals(listOf(SlayerMaster.CHAELDAR, SlayerMaster.DURADEL),
                     SlayerMaster.entries.filter { SlayerTaskType.CAVE_KRAKEN in it.types })
        assertEquals(listOf(SlayerMaster.DURADEL),
                     SlayerMaster.entries.filter { SlayerTaskType.WATERFIEND in it.types })
        assertEquals(87, SlayerTaskType.CAVE_KRAKEN.level)
    }

    @Test
    fun onlyTheTaskOpensTheCove() {
        for ((type, id) in listOf(SlayerTaskType.CAVE_KRAKEN to ImportedNpcs.npc(492),
                                  SlayerTaskType.CAVE_KRAKEN to ImportedNpcs.npc(493),
                                  SlayerTaskType.WATERFIEND to ImportedNpcs.npc(2916))) {
            val place = TaskOnlyAreas.PLACES.first { it.holds(id, Position(2270, 9990)) }
            assertTrue(place.opens(id, type.npcs))
            assertFalse(place.opens(id, SlayerTaskType.ABYSSAL_DEMON.npcs))
        }
    }

    @Test
    fun krakensAreHuntedWithMagicOnly() {
        val bot = InventoryProductionFixtures.bot()
        val loadout = CombatLoadout(arrayOfNulls(14))
        for (purpose in listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED)) {
            assertFalse(SlayerKit.accepts(bot, purpose, SlayerTaskType.CAVE_KRAKEN, loadout), "$purpose")
        }
        assertTrue(SlayerKit.accepts(bot, BotGearPurpose.MAGIC, SlayerTaskType.CAVE_KRAKEN, loadout))
    }

    @Test
    fun waterfiendsAreHuntedInMeleeOnly() {
        val bot = InventoryProductionFixtures.bot()
        val loadout = CombatLoadout(arrayOfNulls(14))
        for (purpose in listOf(BotGearPurpose.MAGIC, BotGearPurpose.RANGED)) {
            assertFalse(SlayerKit.accepts(bot, purpose, SlayerTaskType.WATERFIEND, loadout), "$purpose")
        }
        assertTrue(SlayerKit.accepts(bot, BotGearPurpose.MELEE, SlayerTaskType.WATERFIEND, loadout))
    }

    @Test
    fun theCampsHoldTheirMonsters() {
        val spawns = AreaFiles.read(Path.of("data/game/world/npc_spawns/d4_160_kraken_cove.jsonc")).map { it.asJsonObject }
            .map { it["old_school_id"].asInt to it.getAsJsonObject("position") }
            .map { (id, at) -> id to Position(at["x"].asInt, at["y"].asInt, at["z"].asInt) }
        fun inside(zone: SubZone, id: Int) = spawns.count { (npc, at) -> npc == id && at in zone.area }
        assertEquals(25, inside(SubZone.KRAKEN_COVE, 493))
        assertEquals(10, inside(SubZone.KRAKEN_COVE_WATERFIENDS_WEST, 2916))
        assertEquals(5, inside(SubZone.KRAKEN_COVE_WATERFIENDS_EAST, 2916))

        val camp = SlayerTargetCamp.find(SlayerTaskType.CAVE_KRAKEN, SubZone.KRAKEN_COVE)!!
        assertEquals(setOf(CaveKrakens.KRAKEN, CaveKrakens.WHIRLPOOL), camp.ids)
        assertTrue(camp.projectileOnly)
    }

    @Test
    fun aBotWithoutGearIsNotReadyForTheCove() {
        for (type in listOf(SlayerTaskType.CAVE_KRAKEN, SlayerTaskType.WATERFIEND)) {
            val bot = InventoryProductionFixtures.bot()
            `when`(bot.combatLevel).thenReturn(126)
            assertFalse(SlayerScriptFactory.hasReadyCamp(bot, type), "$type")
        }
    }

    @Test
    fun aMageWithRunesAndFoodIsReadyForKrakens() {
        val bot = InventoryProductionFixtures.bot()
        InventoryProductionFixtures.bank(bot, Item(772), Item(1387), Item(556, 5_000), Item(554, 5_000), Item(560, 5_000), Item(562, 5_000),
                                         Item(565, 5_000), Item(4091), Item(4093), Item(385, 500))
        `when`(bot.combatLevel).thenReturn(126)
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        `when`(bot.preferences.isSkiller).thenReturn(false)
        doReturn(EnumSet.noneOf(SubZone::class.java)).`when`(bot).subZones
        for (skill in listOf(bot.magic, bot.slayer, bot.defence, bot.attack, bot.strength, bot.ranged)) {
            `when`(skill.level).thenReturn(99)
            `when`(skill.staticLevel).thenReturn(99)
        }
        val loadout = SlayerKit.ownedLoadout(bot, BotGearPurpose.MAGIC, SlayerTaskType.CAVE_KRAKEN)
        assertEquals(1387, loadout?.gear?.get(Equipment.WEAPON), "staff")
        assertNull(SubZone.KRAKEN_COVE.entryBlocker(bot), "way in")
        assertTrue(CampRules.suppliesOwned(bot, SubZone.KRAKEN_COVE), "supplies")
        assertTrue(SlayerScriptFactory.hasReadyCamp(bot, SlayerTaskType.CAVE_KRAKEN), "camp")
    }

    @Test
    fun theLootOfAKrakenLandsAtTheFeetOfTheKiller() {
        val water = Position(2270, 9989)
        val shore = Position(2274, 9990)
        val killer = InventoryProductionFixtures.bot()
        `when`(killer.position).thenReturn(shore)
        fun victim(id: Int) = mock(Npc::class.java).also {
            `when`(it.id).thenReturn(id)
            `when`(it.position).thenReturn(water)
        }
        assertEquals(shore, CaveKrakens.lootPosition(victim(CaveKrakens.KRAKEN), killer))
        assertEquals(water, CaveKrakens.lootPosition(victim(ImportedNpcs.npc(2916)), killer))
        assertEquals(water, CaveKrakens.lootPosition(victim(CaveKrakens.KRAKEN), null))
    }

    @Test
    fun theUnlockMakesKrakenTasksLonger() {
        assertEquals(setOf(SlayerTaskType.CAVE_KRAKEN), SlayerUnlock.KRACK_ON.tasks)
        assertEquals(150..200, SlayerUnlock.KRACK_ON.amount)
    }

    @Test
    fun theGuardiansRefuseInTheirOwnWords() {
        val player = InventoryProductionFixtures.bot()
        fun words(npc: Int, at: Position) = GuardianWords.refusal(TaskOnlyAreas.PLACES.first { it.holds(npc, at) }, player, npc)
        val cove = Position(2270, 9990)
        assertEquals("Oi, I'm Lieve McCracken and I say leave m' Kraken alone!", words(CaveKrakens.WHIRLPOOL, cove)!!.lines.joinToString(" "))
        assertEquals("Oi, I'm Lieve, and I say leave it!", words(ImportedNpcs.npc(2916), cove)!!.lines.single())
        assertEquals(GuardianWords.RAULYN, words(1615, Position(3427, 9950, 3))!!.speaker)
        assertNull(words(110, Position(2400, 9780)), "Nieve has no words of her own")
    }
}

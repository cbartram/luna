package engine.combat.drops

import api.bot.script.InventoryProductionFixtures
import api.killcount.CountedBoss
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ImportedNpcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Checks the shipped NPC drop tables.
 *
 * @author cbartram
 */
class NpcDropDataTest {

    companion object {

        private val all: Array<StaticNpcDropTable> by lazy {
            GsonUtils.GSON.fromJson(AreaFiles.read(Path.of("data/game/def/npcs/drops.jsonc")),
                                    Array<StaticNpcDropTable>::class.java)
        }

        private fun table(npc: Int): StaticNpcDropTable = all.single { npc in it.ids }

        /** The items an NPC drops per kill on average, without the shared gem and rare tables. */
        private fun StaticNpcDropTable.perKill(item: Int): Double = drops.filter { it.id == item }.sumOf { it.rarity }
    }

    /**
     * Some tables name -1 for the chance that nothing drops, which has to stay in them.
     */
    @Test
    fun everyDropIsKept() {
        InventoryProductionFixtures.initialize()
        val drops = all.flatMap { it.drops }
        assertTrue(drops.any { it.id == -1 })
        // The definitions of tests come without notes.
        val notes = setOf(360, 454, 1778)
        assertEquals(notes, drops.filterNot { it.isInCache() }.map { it.id }.toSet())
    }

    /**
     * Nobody shares the kill of any other monster, so a table for its fighters would never be rolled.
     */
    @Test
    fun onlyBossesThatShareTheirKillHaveATableForFighters() {
        val shared = CountedBoss.entries.filter { it.sharedByFighters }.flatMap { it.npcs }.toSet()
        assertEquals(shared, all.filter { it.fighterDrops != null }.flatMap { it.ids }.toSet())
    }

    @Test
    fun fightersOfScurriusRollOnceOnASmallerTable() {
        val drops = table(ImportedNpcs.npc(7221)).fighterDrops!!
        InventoryProductionFixtures.initialize()
        assertTrue(drops.all { it.isInCache() })
        assertEquals(listOf(532), drops.filter { it.rarity == 1.0 }.map { it.id })
        assertEquals(32.0 / 33, drops.filter { it.table == 2 }.sumOf { it.rarity }, 1e-6)
        val spine = drops.single { it.id == 7959 }
        assertEquals(1.0 / 33, spine.rarity, 1e-4)
        assertEquals(listOf(spine), drops.filter { it.table == spine.table })
    }

    @Test
    fun everyNpcHasOneTable() {
        val ids = all.flatMap { it.ids }
        assertEquals(ids.size, ids.toSet().size)
    }

    /**
     * Luna gives ordinary monsters the rare drop table on purpose, which OSRS does not, so that rune items and crystal key
     * halves keep reaching the economy.
     */
    @Test
    fun ordinaryMonstersRollTheGemAndTheRareTable() {
        for (npc in listOf(122, 75, 92, 19, 117)) {
            val table = table(npc)
            assertEquals(5.0 / 128, table.rareChance, "$npc")
            assertTrue(table.gemChance!! in 1.0 / 128..3.0 / 128, "$npc: ${table.gemChance}")
        }
        assertEquals(8.0 / 128, table(50).rareChance, "the King Black Dragon")
        assertEquals(11.0 / 128, table(110).gemChance, "fire giants")
    }

    @Test
    fun everyWhiteKnightAndTrollGeneralHasLoot() {
        for (npc in listOf(19, 1092, 3348, 3349, 3350)) assertTrue(table(npc).drops.size > 30, "$npc")
        assertTrue(table(1096).drops.size > 25, "Stick")
    }

    @Test
    fun skeletonsDropWhatTheyWear() {
        val ironMedHelm = 1137
        val guam = 199
        for (armed in listOf(92, 93)) assertEquals(6.0 / 128, table(armed).perKill(ironMedHelm), 1e-6)
        for (unarmed in listOf(90, 91)) {
            assertEquals(0.0, table(unarmed).perKill(ironMedHelm))
            assertTrue(table(unarmed).perKill(guam) > 0)
        }
    }

    @Test
    fun noMonsterPaysInCoinsAndTradingSticks() {
        for (table in all) assertTrue(table.perKill(995) == 0.0 || table.perKill(6306) == 0.0, table.ids.toString())
    }

    /**
     * Item 617 is a single coin that does not stack, so an amount of it lands on the ground as separate piles.
     */
    @Test
    fun coinsAreDroppedAsOneStack() {
        for (table in all) assertTrue(table.drops.none { it.id == 617 }, table.ids.toString())
        for (npc in listOf(9182, 3717, 9756, 8297)) {
            assertTrue(table(ImportedNpcs.npc(npc)).perKill(995) > 0, "Old School NPC $npc")
        }
    }

    @Test
    fun chancesAreValid() {
        for (table in all) {
            assertTrue(table.drops.all { it.rarity in 0.0..1.0 }, table.ids.toString())
            assertTrue(listOfNotNull(table.gemChance, table.rareChance).all { it > 0.0 && it < 0.2 }, table.ids.toString())
        }
    }

    /**
     * The middle level monsters drop rune and adamant pieces from a table of their own, so no other drop gets rarer.
     */
    @Test
    fun middleLevelMonstersHaveATableOfRuneAndAdamantPieces() {
        val addyPlatebody = 1123
        val addyPlatelegs = 1073
        val addyFullHelm = 1161
        val addyKiteshield = 1199
        val runeMedHelm = 1147
        val runeChainbody = 1113
        val runePlatelegs = 1079
        val runePlatebody = 1127
        val runeKiteshield = 1201
        val runeScimitar = 1333
        val runeLongsword = 1303
        val expected = mapOf(
            listOf(111, 3072) to mapOf(addyPlatelegs to 96, addyPlatebody to 128),
            listOf(941) to mapOf(addyKiteshield to 96, runeMedHelm to 192),
            listOf(82, 752) to mapOf(addyPlatebody to 64, runeScimitar to 256),
            listOf(110, 1582, 1583, 1584, 1585, 1586) to
                    mapOf(addyKiteshield to 64, runeLongsword to 256, runeChainbody to 512),
            listOf(83) to mapOf(addyPlatebody to 64, runeChainbody to 256, addyKiteshield to 96),
            listOf(55) to mapOf(addyPlatebody to 96, runeScimitar to 192),
            listOf(4433, 4434, 4435) to mapOf(addyFullHelm to 64, addyPlatelegs to 96, runeMedHelm to 256),
            listOf(4471, 4472, 4473) to mapOf(addyFullHelm to 64, addyPlatelegs to 96, runeMedHelm to 256),
            listOf(49, 3586) to mapOf(addyPlatebody to 48, runeChainbody to 192, runeScimitar to 192),
            listOf(53) to mapOf(runeChainbody to 256, runeKiteshield to 256),
            listOf(84, 677) to mapOf(addyPlatebody to 64, runeChainbody to 128, runePlatelegs to 256),
            listOf(54) to mapOf(runeKiteshield to 192, runePlatelegs to 192, runePlatebody to 384),
        )
        for ((npcs, pieces) in expected) {
            for (npc in npcs) {
                val drops = table(npc).drops
                val own = drops.filter { it.table == drops.maxOf { drop -> drop.table } }
                assertEquals(pieces.mapValues { 1.0 / it.value }, own.associate { it.id to it.rarity }, "NPC $npc")
                assertEquals(pieces.size, own.size, "NPC $npc")
                assertTrue(own.all { it.quantity == "1" && !it.noted }, "NPC $npc")
            }
        }
    }

    @Test
    fun hillAndMossGiantsDropNoRuneOrAdamantArmour() {
        val armour = setOf(1073, 1079, 1113, 1123, 1127, 1147, 1161, 1199, 1201)
        for (npc in listOf(117, 112, 1587, 1588)) {
            val drops = table(npc).drops
            assertTrue(drops.all { it.table == 1 && it.id !in armour }, "NPC $npc")
        }
    }
}

package engine.bot.dashboard

import api.drops.DropMultipliers
import api.drops.DropTable
import api.drops.DropTableItem
import api.drops.GenericDropTables
import api.drops.MergedDropTable
import api.drops.NpcDropTables
import api.drops.SimpleDropTable
import engine.combat.drops.StaticNpcDrop
import engine.combat.drops.StaticNpcDropRoll
import engine.combat.drops.StaticNpcDropTable
import engine.combat.drops.StaticUniqueDrops
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import game.content.randomEvents.ZombieDropTable
import game.content.treasureTrails.TreasureTrails
import io.luna.game.model.def.NpcDefinition
import io.luna.util.GsonUtils
import io.luna.util.parser.AreaFiles
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/**
 * Checks what the dashboard says about the drops of monsters.
 *
 * @author cbartram
 */
class MonsterDropsTest {

    companion object {
        private const val BONES = 526
        private const val BIG_BONES = 532
        private const val FISHING_BAIT = 313
        private const val SAPPHIRE = 1623
        private const val DELTA = 1e-9

        private const val DEMON = 7001
        private const val GOBLIN = 7002
        private const val STRONG_GOBLIN = 7003
        private const val OTHER_GOBLIN = 7004

        /** A black dragon, which drops the scrolls of a hard trail in its own way. */
        private const val DRAGON = 54

        private val NOW = Instant.ofEpochMilli(5)

        @JvmStatic
        @BeforeAll
        fun items() = Items.initialize()

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private val npcs = mapOf(DEMON to npc("Abyssal demon", 124), GOBLIN to npc("Goblin", 5),
        STRONG_GOBLIN to npc("goblin", 13), OTHER_GOBLIN to npc("Goblin", 2), DRAGON to npc("Black dragon", 227))

    private fun npc(name: String, level: Int): NpcDefinition {
        val definition = mock(NpcDefinition::class.java)
        `when`(definition.name).thenReturn(name)
        `when`(definition.combatLevel).thenReturn(level)
        return definition
    }

    private fun item(id: Int, chance: Double, amount: IntRange = 1..1) = DropTableItem(id, amount, chance)

    private fun table(vararg items: DropTableItem) = SimpleDropTable(items.toList())

    private fun merged(vararg tables: DropTable) = MergedDropTable(tables.toList())

    private fun drops() = MonsterDrops(npcs::get) { it == DEMON }

    private fun tables(vararg tables: Pair<Int, MergedDropTable>, uniques: String = "[]",
                       multipliers: DropMultipliers = DropMultipliers()): NpcDropTables {
        val file = Files.writeString(folder.resolve("uniques.jsonc"), uniques)
        return NpcDropTables(mapOf(*tables), multipliers, StaticUniqueDrops.read(file)) { npcs[it]?.name }
    }

    private fun snapshot(vararg tables: Pair<Int, MergedDropTable>, uniques: String = "[]",
                         multipliers: DropMultipliers = DropMultipliers()) =
        drops().snapshot(tables(*tables, uniques = uniques, multipliers = multipliers), NOW)

    private fun DropsSnapshot.monster(name: String) = monsters.single { it.name == name }

    @Test
    fun eachRollKeepsItsItemsAmountsAndChances() {
        val snapshot = snapshot(DEMON to merged(table(item(BONES, 1.0)), table(item(-1, 0.5), item(COINS, 0.25, 5..9), item(WHIP, 0.25))))
        val demon = snapshot.monster("Abyssal demon")
        assertEquals(NOW, snapshot.time)
        assertTrue(demon.boss)
        assertEquals(listOf(DropSnapshot(BONES, 1, 1, 1.0, 0), DropSnapshot(COINS, 5, 9, 0.25, 1), DropSnapshot(WHIP, 1, 1, 0.25, 1)),
            demon.forms.single().drops)
        assertEquals(setOf(BONES, COINS, WHIP), snapshot.items.keys)
        assertEquals("Abyssal whip", snapshot.items.getValue(WHIP).name)
    }

    @Test
    fun whatTheChestGivesIsListedApart() {
        val normal = mapOf(DEMON to merged(table(item(BONES, 1.0))), GOBLIN to merged(table(item(BONES, 1.0))))
        val chests = mapOf(DEMON to merged(table(item(FEATHER, 0.5), item(WHIP, 0.01))))
        val snapshot = drops().snapshot(NpcDropTables(normal, DropMultipliers(everywhere = 2.0), mapOf(DEMON to setOf(WHIP)),
                                                      chests = chests) { npcs[it]?.name }, NOW)
        val demon = snapshot.monster("Abyssal demon").forms.single()
        assertEquals(listOf(BONES), demon.drops.map { it.item })
        assertEquals(listOf(DropSnapshot(FEATHER, 1, 1, 0.5, 0), DropSnapshot(WHIP, 1, 1, 0.02, 0, 0.01)), demon.chest)
        assertEquals(listOf(WHIP), demon.uniques)
        assertTrue(WHIP in snapshot.items)
        assertTrue(snapshot.monster("Goblin").forms.single().chest.isEmpty())
    }

    @Test
    fun whatTheOtherFightersGetIsListedApart() {
        val normal = mapOf(DEMON to merged(table(item(BONES, 1.0)), table(item(WHIP, 0.1))), GOBLIN to merged(table(item(BONES, 1.0))))
        val fighters = mapOf(DEMON to merged(table(item(FEATHER, 1.0)), table(item(WHIP, 0.01))))
        val snapshot = drops().snapshot(NpcDropTables(normal, DropMultipliers(everywhere = 2.0), fighters = fighters) { npcs[it]?.name }, NOW)
        val demon = snapshot.monster("Abyssal demon").forms.single()
        assertEquals(listOf(BONES, WHIP), demon.drops.map { it.item })
        assertEquals(listOf(DropSnapshot(FEATHER, 1, 1, 1.0, 0), DropSnapshot(WHIP, 1, 1, 0.02, 1, 0.01)), demon.fighters)
        assertTrue(FEATHER in snapshot.items)
        assertTrue(snapshot.monster("Goblin").forms.single().fighters.isEmpty())
    }

    @Test
    fun npcsOfOneNameAreTogetherAndSplitByWhatTheyDrop() {
        val snapshot = snapshot(GOBLIN to merged(table(item(BONES, 1.0))), STRONG_GOBLIN to merged(table(item(BONES, 1.0))),
            OTHER_GOBLIN to merged(table(item(COINS, 1.0))))
        val goblin = snapshot.monsters.single()
        assertFalse(goblin.boss)
        assertEquals(listOf(listOf(OTHER_GOBLIN) to listOf(2), listOf(GOBLIN, STRONG_GOBLIN) to listOf(5, 13)),
            goblin.forms.map { it.npcs to it.levels })
    }

    @Test
    fun whatNoOtherMonsterDropsIsUnique() {
        val snapshot = snapshot(
            DEMON to merged(table(item(BONES, 1.0), item(WHIP, 0.01), item(LOGS_NOTE, 0.1), item(FEATHER, 0.0))),
            GOBLIN to merged(table(item(BONES, 1.0), item(SAPPHIRE, 0.1)), GenericDropTables.gemDropTable(0.5)),
            STRONG_GOBLIN to merged(table(item(COINS, 0.1))),
            OTHER_GOBLIN to merged(table(item(COINS, 0.2))))
        val demon = snapshot.monster("Abyssal demon").forms.single()
        // Notes are supplies, and the feathers are turned off.
        assertEquals(listOf(WHIP), demon.uniques)
        assertFalse(demon.listed)
        // The same item of two goblins is still only from goblins, and whoever rolls on the gem table can get a sapphire.
        assertEquals(listOf(listOf(COINS), emptyList(), listOf(COINS)), snapshot.monster("Goblin").forms.map { it.uniques })
    }

    @Test
    fun aChosenListReplacesTheUniqueDropsThatWereFound() {
        val tables = arrayOf(DEMON to merged(table(item(BONES, 1.0), item(WHIP, 0.01), item(LOGS_NOTE, 0.1))),
            GOBLIN to merged(table(item(BONES, 1.0), item(FEATHER, 0.5))))
        val snapshot = snapshot(*tables, uniques = """[
            {"ids": [$DEMON], "items": [$BONES, $LOGS]}, // What it is known for
            {"ids": [$GOBLIN], "items": []}]""")
        val demon = snapshot.monster("Abyssal demon").forms.single()
        assertEquals(listOf(BONES, LOGS_NOTE), demon.uniques)
        assertTrue(demon.listed)
        assertEquals(emptyList<Int>(), snapshot.monster("Goblin").forms.single().uniques)
    }

    @Test
    fun monstersPointToTheSharedTableTheyRollOn() {
        val snapshot = snapshot(DEMON to merged(GenericDropTables.gemDropTable(0.25)),
            GOBLIN to merged(table(item(BONES, 1.0)), GenericDropTables.gemDropTable(0.5)))
        val gems = snapshot.shared.single()
        assertEquals("Gem drop table", gems.name)
        // The chances of the list add up to 130 of 128, so a roll takes them as weights.
        assertEquals(127.0 / 128 * 32 / 130, gems.drops.single { it.item == SAPPHIRE }.chance, DELTA)
        assertEquals(listOf(SharedRollSnapshot(0, 0.25)), snapshot.monster("Abyssal demon").forms.single().shared)
        assertEquals(listOf(SharedRollSnapshot(0, 0.5)), snapshot.monster("Goblin").forms.single().shared)
        assertTrue(SAPPHIRE in snapshot.items)
    }

    @Test
    fun jewelsOfAMonstersOwnTableShareItsRoll() {
        val jewels = StaticNpcDropRoll(listOf(StaticNpcDrop(BONES, "Bones", "1", false, 1.0, 1),
            StaticNpcDrop(COINS, "Coins", "5-9", false, 0.25, 1), StaticNpcDrop(-1, "Jewel", "1", false, 0.5, 1, "JEWEL")))
        val drops = snapshot(DEMON to merged(jewels)).monster("Abyssal demon").forms.single().drops
        assertEquals(DropSnapshot(BONES, 1, 1, 1.0, 0), drops.single { it.item == BONES })
        assertEquals(DropSnapshot(COINS, 5, 9, 0.25, 0), drops.single { it.item == COINS })
        assertEquals(0.5 * 32 / 128, drops.single { it.item == SAPPHIRE }.chance, DELTA)
    }

    @Test
    fun monstersThatRollInTheirOwnWayListEachChanceAsItIs() {
        val drops = snapshot(GOBLIN to merged(ZombieDropTable)).monster("Goblin").forms.single().drops
        assertEquals(36.0 / 256, drops.single { it.item == FISHING_BAIT && it.min == 50 }.chance, DELTA)
        assertEquals(1.0, drops.first { it.item == BIG_BONES }.chance, DELTA)
        assertEquals(40.0 / 256, drops.filter { it.item == BIG_BONES && it.max == 1 && it.chance < 1 }.maxOf { it.chance }, DELTA)
    }

    @Test
    fun notesNameTheItemThatTheyStandFor() {
        val items = snapshot(DEMON to merged(table(item(LOGS_NOTE, 0.5), item(LOGS, 0.5)))).items
        assertEquals(DropItemSnapshot("Logs", LOGS), items[LOGS_NOTE])
        assertEquals(DropItemSnapshot("Logs", null), items[LOGS])
    }

    @Test
    fun scrollsOfATrailComeAsOftenAsAKillGivesThem() {
        val scroll = 2722
        val snapshot = snapshot(DEMON to merged(table(item(scroll, 0.5))), DRAGON to merged(table(item(BONES, 1.0), item(scroll, 0.5))))
        val demon = snapshot.monster("Abyssal demon").forms.single()
        assertEquals(0.5, demon.drops.single().chance, DELTA)
        assertEquals(emptyList<Int>(), demon.uniques)
        val dragon = snapshot.monster("Black dragon").forms.single().drops
        assertEquals(1.0 / TreasureTrails.SCROLL_ODDS, dragon.single { it.item != BONES }.chance, DELTA)
        assertTrue(snapshot.items.getValue(demon.drops.single().item).name.endsWith("(hard)"))
    }

    @Test
    fun tablesAreOnlyDescribedAgainAfterAChange() {
        val drops = drops()
        val tables = tables(DEMON to merged(table(item(BONES, 1.0))))
        val first = drops.snapshot(tables, NOW)
        val second = drops.snapshot(tables, NOW.plusSeconds(1))
        assertSame(first.monsters, second.monsters)
        assertEquals(NOW.plusSeconds(1), second.time)
        val third = drops.snapshot(tables(DEMON to merged(table(item(COINS, 1.0)))), NOW)
        assertEquals(COINS, third.monster("Abyssal demon").forms.single().drops.single().item)
    }

    @Test
    fun aMultipliedDropHasItsNormalChanceBesideTheOneOfNow() {
        val snapshot = snapshot(DEMON to merged(table(item(BONES, 1.0)), table(item(WHIP, 0.1), item(COINS, 0.6), item(-1, 0.3))),
            GOBLIN to merged(table(item(BONES, 1.0), item(FEATHER, 0.01), item(COINS, 0.1))),
            multipliers = DropMultipliers(2.0, mapOf("abyssal demon" to 5.0)))
        assertEquals(2.0, snapshot.multiplier)
        val demon = snapshot.monster("Abyssal demon").forms.single()
        assertEquals(5.0, demon.multiplier)
        assertEquals(listOf(WHIP), demon.uniques)
        assertEquals(DropSnapshot(BONES, 1, 1, 1.0, 0), demon.drops.single { it.item == BONES })
        // The coins make room for the whip.
        for ((item, chance, normal) in listOf(Triple(WHIP, 0.5, 0.1), Triple(COINS, 0.5, 0.6))) {
            val drop = demon.drops.single { it.item == item }
            assertEquals(chance, drop.chance, DELTA)
            assertEquals(normal, drop.normal!!, DELTA)
        }
        val goblin = snapshot.monster("Goblin").forms.single()
        assertEquals(2.0, goblin.multiplier)
        assertEquals(0.02, goblin.drops.single { it.item == FEATHER }.chance, DELTA)
        assertEquals(null, goblin.drops.single { it.item == BONES }.normal)
    }

    @Test
    fun uniqueDropsThatAreTurnedOffAreStillNamed() {
        val demon = snapshot(DEMON to merged(table(item(WHIP, 0.1), item(COINS, 0.6))), GOBLIN to merged(table(item(COINS, 0.1))),
            multipliers = DropMultipliers(0.0)).monster("Abyssal demon").forms.single()
        assertEquals(listOf(WHIP), demon.uniques)
        assertEquals(DropSnapshot(WHIP, 1, 1, 0.0, 0, 0.1), demon.drops.single { it.item == WHIP })
    }

    @Test
    fun withoutAReadableFileNothingIsChosen() {
        assertEquals(emptyMap<Int, Set<Int>>(), StaticUniqueDrops.read(folder.resolve("missing.jsonc")))
        for (text in listOf("", "[{", "{}", """[{"ids": [50]}]""", """[{"old_school_ids": [-5], "items": [$WHIP]}]""")) {
            val broken = Files.writeString(folder.resolve("broken.jsonc"), text)
            assertEquals(emptyMap<Int, Set<Int>>(), StaticUniqueDrops.read(broken), text)
        }
    }

    @Test
    fun everyChosenItemIsInTheTableOfItsMonster() {
        val tables = GsonUtils.GSON.fromJson(AreaFiles.read(Path.of("data/game/def/npcs/drops.jsonc")),
                                    Array<StaticNpcDropTable>::class.java)
            .flatMap { table -> table.ids.map { it to table.drops + table.chestDrops.orEmpty() } }.toMap()
        val chosen = GsonUtils.readAsType(StaticUniqueDrops.PATH, Array<StaticUniqueDrops>::class.java)
        assertEquals(chosen.flatMap { it.ids }.size, chosen.flatMap { it.ids }.toSet().size)
        for (entry in chosen) {
            for (npc in entry.ids) {
                val dropped = tables.getValue(npc).filter { it.rarity > 0 }.map { it.id }
                assertEquals(emptyList<Int>(), entry.items - dropped.toSet(), "NPC $npc")
            }
        }
    }
}

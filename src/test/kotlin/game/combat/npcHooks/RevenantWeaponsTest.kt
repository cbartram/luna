package game.combat.npcHooks

import api.bot.script.InventoryProductionFixtures
import api.item.charge.ChargedWeapons
import api.predef.*
import com.google.gson.JsonObject
import game.combat.npcHooks.revenants.EthereumBracelet
import game.combat.npcHooks.revenants.RevenantWeapons
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.util.parser.AreaFiles
import io.luna.util.parser.impl.ChargedWeaponDefinitionFileParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path

/**
 * Checks the ether, the bonus and the drops of the Wilderness weapons.
 *
 * @author cbartram
 */
class RevenantWeaponsTest {

    companion object {

        private const val ETHER = RevenantWeapons.ETHER

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initializeCombat()
            ChargedWeaponDefinitionFileParser().run()
        }
    }

    private fun List<Item>?.counts(): Map<Int, Int>? = this?.associate { it.id to it.amount }

    private fun drops(oldSchoolId: Int): List<JsonObject> =
        AreaFiles.read(Path.of("data/game/def/npcs/drops/d3_155_revenant_caves.jsonc")).map { it.asJsonObject }
            .first { table -> table.getAsJsonArray("old_school_ids").any { it.asInt == oldSchoolId } }
            .getAsJsonArray("drops").map { it.asJsonObject }

    @Test
    fun aThousandEtherActivatesAWeaponWithoutCountingAsCharges() {
        for (empty in RevenantWeapons.UNCHARGED) {
            assertEquals(0, ChargedWeapons.load(Item(empty), ETHER, 999).loaded)

            val active = ChargedWeapons.load(Item(empty), ETHER, 1_000).weapon
            assertTrue(active.id in RevenantWeapons.CHARGED)
            assertEquals(0, ChargedWeapons.chargesLeft(active))

            val charged = ChargedWeapons.load(active, ETHER, 500).weapon
            assertEquals(500, ChargedWeapons.chargesLeft(charged))
            assertEquals(mapOf(ETHER to 1_500), ChargedWeapons.unload(charged).items.counts())
            assertEquals(16_000, ChargedWeapons.chargesLeft(ChargedWeapons.load(Item(empty), ETHER, 99_999).weapon))
        }
    }

    @Test
    fun attacksUseTheChargesAndLeaveTheActivation() {
        val plr = InventoryProductionFixtures.bot()
        val weapon = ChargedWeapons.load(Item(RevenantWeapons.UNCHARGED.first()), ETHER, 1_002).weapon
        `when`(plr.equipment[3]).thenReturn(weapon)
        assertEquals(mapOf(ETHER to 1), ChargedWeapons.use(plr).counts())
        assertEquals(mapOf(ETHER to 1), ChargedWeapons.use(plr).counts())
        assertEquals(null, ChargedWeapons.use(plr))
        assertEquals(mapOf(ETHER to 1_000), ChargedWeapons.contents(weapon).counts())
    }

    @Test
    fun aWeaponWithoutChargesSaysWhatItNeeds() {
        val plr = InventoryProductionFixtures.bot()
        `when`(plr.combat.magic.isCasting).thenReturn(false)
        val empty = Item(RevenantWeapons.UNCHARGED.first())
        val active = ChargedWeapons.load(empty, ETHER, 1_000).weapon
        val charged = ChargedWeapons.load(active, ETHER, 1).weapon
        fun wield(weapon: Item) = `when`(plr.equipment.weapon).thenReturn(weapon)

        wield(empty)
        assertTrue(RevenantWeapons.isPowerless(plr))
        assertTrue("activate" in RevenantWeapons.powerlessMessage(plr))
        wield(active)
        assertTrue(RevenantWeapons.isPowerless(plr))
        assertTrue("out of charges" in RevenantWeapons.powerlessMessage(plr))
        wield(charged)
        assertFalse(RevenantWeapons.isPowerless(plr))
        assertTrue(RevenantWeapons.isPowered(plr))
    }

    @Test
    fun onlyMonstersInTheWildernessSufferTheBonus() {
        fun npc(at: Position) = mock(Npc::class.java).also { `when`(it.position).thenReturn(at) }
        assertTrue(RevenantWeapons.hasBonus(npc(Position(3216, 10128))))
        assertTrue(RevenantWeapons.hasBonus(npc(Position(3141, 3690))))
        assertFalse(RevenantWeapons.hasBonus(npc(Position(3210, 3424))))
        assertFalse(RevenantWeapons.hasBonus(InventoryProductionFixtures.bot().also {
            `when`(it.position).thenReturn(Position(3141, 3690))
        }))
    }

    @Test
    fun theSceptreHitsAsHighAsInOldSchool() {
        assertEquals(listOf(12, 13, 25), listOf(60, 63, 99).map(RevenantWeapons::sceptreMaxHit))
    }

    @Test
    fun everyRevenantDropsEtherAndEachWeapon() {
        for (id in listOf(7881) + (7931..7940)) {
            val drops = drops(id)
            assertEquals(1.0, drops.single { it["id"].asInt == ETHER }["rarity"].asDouble, "$id")
            for (weapon in RevenantWeapons.UNCHARGED) assertEquals(1, drops.count { it["id"].asInt == weapon }, "$id")
        }
        // One in 512 from the imp of level 7, and 3 less for each level above it, which makes 128 for the dragon of 135.
        val levels = mapOf(7881 to 7, 7931 to 15, 7932 to 52, 7933 to 60, 7934 to 82, 7935 to 90, 7936 to 98, 7937 to 105,
                           7938 to 120, 7939 to 126, 7940 to 135)
        for ((npc, level) in levels) for (item in RevenantWeapons.UNCHARGED) {
            val rate = drops(npc).single { it["id"].asInt == item }["rarity"].asDouble
            assertEquals(1.0 / (512 - 3 * (level - 7)), rate, 0.000001, "$item of $npc")
        }
    }

    @Test
    fun theBraceletIsAsCommonAsInOldSchool() {
        val kills = mapOf(7881 to 201.67, 7931 to 115.19, 7932 to 27.27, 7933 to 24.1, 7934 to 14.13, 7935 to 12.78,
                          7936 to 11.67, 7937 to 9.68, 7938 to 8.25, 7939 to 7.1, 7940 to 6.63)
        for ((npc, count) in kills) {
            val rate = drops(npc).single { it["id"].asInt == EthereumBracelet.UNCHARGED }["rarity"].asDouble
            assertEquals(1 / count, rate, 0.000001, "$npc")
        }
    }
}

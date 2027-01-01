package game.bot.scripts.combat.npc

import api.bot.boss.KalphiteQueenTrip
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotCombatGearScore
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotGearUnlocks
import game.content.warriorsGuild.Defender
import game.content.warriorsGuild.Defender.BRONZE
import game.content.warriorsGuild.Defender.DRAGON
import game.content.warriorsGuild.Defender.IRON
import game.content.warriorsGuild.Defender.RUNE
import game.content.warriorsGuild.Defender.STEEL
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import kotlin.time.Duration.Companion.minutes

/**
 * Checks which defender a bot goes for, and who stays away from the cyclopes.
 *
 * @author cbartram
 */
class DefenderTripsTest {

    companion object {

        private const val RUNE_KITESHIELD = 1201

        @JvmStatic
        @BeforeAll
        fun setUp() = InventoryProductionFixtures.initializeCombat()
    }

    private fun bot(level: Int = 70, defence: Int = level): Bot = InventoryProductionFixtures.bot().also {
        for (id in listOf(Skill.ATTACK, Skill.STRENGTH)) {
            `when`(it.skill(id).staticLevel).thenReturn(level)
        }
        `when`(it.skill(Skill.DEFENCE).staticLevel).thenReturn(defence)
    }

    @Test
    fun theNextDefenderFollowsTheBestOneOwned() {
        val bot = bot()
        assertEquals(BRONZE, DefenderTrips.wanted(bot))
        assertNull(DefenderTrips.unshown(bot))

        // In the bank it still has to be shown, but the bot needs no second one.
        InventoryProductionFixtures.bank(bot, Item(BRONZE.id))
        assertEquals(BRONZE, DefenderTrips.unshown(bot))
        assertEquals(IRON, DefenderTrips.wanted(bot))

        Defender.show(bot, BRONZE)
        assertNull(DefenderTrips.unshown(bot))
        assertEquals(IRON, DefenderTrips.wanted(bot))
    }

    @Test
    fun theHuntIsOverWithTheDragonDefender() {
        val bot = bot()
        Defender.show(bot, RUNE)
        assertEquals(DRAGON, DefenderTrips.wanted(bot))
        InventoryProductionFixtures.bank(bot, Item(DRAGON.id))
        assertNull(DefenderTrips.wanted(bot))
        assertNull(DefenderTrips.candidate(bot, 60.minutes))
    }

    @Test
    fun aBotHuntsNothingItCanNotWear() {
        val pure = bot(defence = 1)
        Defender.show(pure, BRONZE)
        assertEquals(IRON, DefenderTrips.wanted(pure))
        Defender.show(pure, IRON)
        assertNull(DefenderTrips.wanted(pure))

        val withoutSixty = bot(defence = 59)
        Defender.show(withoutSixty, RUNE)
        assertNull(DefenderTrips.wanted(withoutSixty))
    }

    @Test
    fun onlyTheDefenderThatIsNextIsPickedUp() {
        val bot = bot()
        Defender.show(bot, IRON)
        assertTrue(DefenderTrips.wantsDrop(bot, STEEL.id))
        assertFalse(DefenderTrips.wantsDrop(bot, IRON.id))
        assertFalse(DefenderTrips.wantsDrop(bot, DRAGON.id))
        assertFalse(DefenderTrips.wantsDrop(bot, RUNE_KITESHIELD))
    }

    @Test
    fun theGuildKeepsWeakBotsOut() {
        val weak = bot(64)
        for (zone in DefenderTrips.ZONES) assertNotNull(zone.entryBlocker(weak), zone.name)
        val strong = bot(65)
        for (zone in DefenderTrips.ZONES) assertNull(zone.entryBlocker(strong), zone.name)
        assertNull(DefenderTrips.candidate(weak, 60.minutes))
    }

    @Test
    fun eachRoomHasItsZoneWithoutItsDoor() {
        for (camp in DefenderTrips.Camp.entries) {
            assertEquals(camp, DefenderTrips.campOf(camp.zone))
            assertTrue(camp.zone.inside in camp.zone.area, camp.name)
            assertFalse(camp.door in camp.zone.area, camp.name)
        }
        assertNull(DefenderTrips.campOf(SubZone.WARRIORS_GUILD))
    }

    @Test
    fun aBotWearsARuneDefenderInPlaceOfARuneKiteshield() {
        fun score(id: Int) = BotCombatGearScore.armour(EquipmentDefinition.ALL.get(id).orElseThrow(), BotGearPurpose.MELEE)
        assertTrue(score(RUNE.id) > score(RUNE_KITESHIELD))
        assertEquals(Defender.entries.map { it.id }, Defender.entries.map { it.id }.sortedBy(::score))
    }

    @Test
    fun noBotShopsForADefender() {
        val bot = bot()
        val shields = listOf(RUNE_KITESHIELD, RUNE.id)
        assertEquals(setOf(RUNE_KITESHIELD), BotGearUnlocks.bestUpgrades(bot, shields))
        // With the better defender at hand, the kiteshield is no upgrade for melee.
        InventoryProductionFixtures.bank(bot, Item(RUNE.id))
        assertFalse(RUNE.id in BotGearUnlocks.bestUpgrades(bot, shields))
    }

    @Test
    fun aDefenderDoesNotKeepABotFromTheKalphiteQueen() {
        fun outfit(shield: Int?) = arrayOfNulls<Int>(14).also {
            it[Equipment.WEAPON] = 4151 // Abyssal whip
            it[Equipment.HEAD] = 1163 // Rune full helm
            it[Equipment.CHEST] = 1127 // Rune platebody
            it[Equipment.LEGS] = 1079 // Rune platelegs
            it[Equipment.SHIELD] = shield
        }
        assertTrue(KalphiteQueenTrip.gearReady(outfit(RUNE_KITESHIELD)))
        assertTrue(KalphiteQueenTrip.gearReady(outfit(RUNE.id)))
        assertTrue(KalphiteQueenTrip.gearReady(outfit(DRAGON.id)))
        assertFalse(KalphiteQueenTrip.gearReady(outfit(null)))
    }
}

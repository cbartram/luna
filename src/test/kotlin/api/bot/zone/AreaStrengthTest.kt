package api.bot.zone

import api.bot.script.InventoryProductionFixtures
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.util.EnumSet

/**
 * Checks that weak bots keep away from the imported areas, and that nobody is held up in them.
 *
 * @author cbartram
 */
class AreaStrengthTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initialize() = InventoryProductionFixtures.initialize()

        private val LUMBRIDGE = Position(3222, 3218)
    }

    private fun bot(level: Int, position: Position = LUMBRIDGE): Bot = InventoryProductionFixtures.bot().also {
        doReturn(EnumSet.noneOf(SubZone::class.java)).`when`(it).subZones
        `when`(it.position).thenReturn(position)
        `when`(it.combatLevel).thenReturn(level)
    }

    @Test
    fun onlyStrongBotsSetOffForTheNewAreas() {
        for ((zone, level) in mapOf(SubZone.PRIFDDINAS_YEWS to 60, SubZone.PRIFDDINAS_FARM to 60, SubZone.GWENITH_MAPLES to 60,
                                    SubZone.GWENITH_GOLD_ROCKS to 90, SubZone.UNKAH_MINE to 50, SubZone.NECROPOLIS_TEAKS to 50,
                                    SubZone.MYTHS_GUILD_RANGE to 50, SubZone.PORT_PHASMATYS_YEWS to 45,
                                    SubZone.SLEPE_ROAD_YEWS to 60, SubZone.DARKMEYER_STREETS to 80,
                                    SubZone.SLEPE_TOWN to 100)) {
            assertNotNull(zone.entryBlocker(bot(level - 1)), "$zone")
            assertNull(zone.entryBlocker(bot(level)), "$zone")
        }
    }

    @Test
    fun aBotInTheAreaMayStayThere() {
        assertNull(AreaStrength.blocker(bot(3, SubZone.PRIFDDINAS_CENTRE.inside), SubZone.PRIFDDINAS_YEWS.inside))
    }

    @Test
    fun placesOfThe377MapStayOpenToEverybody() {
        for (zone in listOf(SubZone.HOME, SubZone.AGILITY_PYRAMID, SubZone.ELID_CROCODILES_WEST_BANK, SubZone.DESERT_QUARRY,
                            SubZone.PORT_PHASMATYS_HOLLOW_TREES, SubZone.PISCATORIS_FISHING_COLONY_MAIN,
                            SubZone.IORWERTH_CAMP, SubZone.GNOME_STRONGHOLD_BANK_YEWS)) {
            assertNull(AreaStrength.blocker(bot(3), zone.inside), "$zone")
        }
    }
}

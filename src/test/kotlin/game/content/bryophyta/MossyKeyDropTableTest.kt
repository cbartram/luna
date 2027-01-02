package game.content.bryophyta

import api.bot.script.InventoryProductionFixtures
import game.skill.slayer.ActiveSlayerTask
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Tests how often moss giants give a mossy key.
 *
 * @author cbartram
 */
class MossyKeyDropTableTest {

    private companion object {
        val SEWERS = Position(3160, 9905)
        val WILDERNESS = Position(3140, 3818)

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private val table = MossyKeyDropTable(usual = 1.0 / 150, onTask = 1.0 / 75, inWilderness = 1.0 / 100)
    private lateinit var player: Player

    @BeforeEach
    fun setUp() {
        player = InventoryProductionFixtures.bot()
    }

    private fun giant(position: Position): Npc = mock(Npc::class.java).also { `when`(it.position).thenReturn(position) }

    private fun chance(position: Position) = table.chance(giant(position), player)

    private fun assign(type: SlayerTaskType, master: SlayerMaster) {
        player.activeSlayerTask = ActiveSlayerTask(type, master, 40)
    }

    @Test
    fun `giants in the Wilderness give the key more often`() {
        assertEquals(1.0 / 150, chance(SEWERS))
        assertEquals(1.0 / 100, chance(WILDERNESS))
    }

    @Test
    fun `a Slayer task doubles the chance everywhere`() {
        assign(SlayerTaskType.MOSS_GIANT, SlayerMaster.VANNAKA)
        assertEquals(1.0 / 75, chance(SEWERS))
        assertEquals(1.0 / 75, chance(WILDERNESS))
    }

    @Test
    fun `a task from Krystilia only helps in the Wilderness`() {
        assign(SlayerTaskType.MOSS_GIANT, SlayerMaster.KRYSTILIA)
        assertEquals(1.0 / 150, chance(SEWERS))
        assertEquals(1.0 / 75, chance(WILDERNESS))
    }

    @Test
    fun `another task does not help`() {
        assign(SlayerTaskType.COW, SlayerMaster.TURAEL)
        assertEquals(1.0 / 150, chance(SEWERS))
    }
}

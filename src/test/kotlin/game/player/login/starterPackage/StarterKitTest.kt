package game.player.login.starterPackage

import api.bot.script.InventoryProductionFixtures
import game.player.login.firstLogin
import game.player.login.firstLoginHelpDue
import io.luna.game.model.EntityState
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.block.PlayerAppearance.DesignPlayerInterface
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails

/**
 * Tests what an account receives on its first login. The fixture player is a `Bot` object; it counts as a person, as a
 * developer does, until it is marked as a bot.
 *
 * @author cbartram
 */
class StarterKitTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun setup() {
            InventoryProductionFixtures.initialize()
            // The character screen.
            if (WidgetDefinition.ALL.get(3559).isEmpty) {
                val definition = mock(WidgetDefinition::class.java)
                `when`(definition.id()).thenReturn(3559)
                WidgetDefinition.ALL.storeDefinition(definition)
            }
        }
    }

    private fun held(items: Iterable<Item?>) = items.filterNotNull().map { it.id to it.amount }

    /**
     * The messages that [player] was sent.
     */
    private fun messages(player: Bot): List<String> = mockingDetails(player).invocations
        .filter { it.method.name == "sendMessage" }
        .map { it.arguments[0].toString() }

    /**
     * The last task that was scheduled in the world of [player].
     */
    private fun scheduled(player: Bot): Task = mockingDetails(player.world).invocations
        .filter { it.method.name == "schedule" }
        .map { it.arguments[0] as Task }
        .last()

    private fun run(task: Task) {
        Task::class.java.getDeclaredMethod("runTask").apply { isAccessible = true }.invoke(task)
    }

    @Test
    fun `a new person gets the starter kit and coins in the bank`() {
        val player = InventoryProductionFixtures.bot()

        StarterKit.firstLogin(player)

        assertEquals(listOf(1351 to 1, 1265 to 1, 590 to 1, 303 to 1, 315 to 1, 1205 to 1, 1277 to 1, 1171 to 1,
                            841 to 1, 882 to 25, 556 to 25, 558 to 15, 555 to 6, 557 to 4, 559 to 2, 1925 to 1,
                            1931 to 1, 2309 to 1, 772 to 1),
                     held(player.inventory))
        assertEquals(listOf(995 to 25), held(player.bank))
        assertFalse(player.firstLogin)
        assertTrue(player.firstLoginHelpDue)
    }

    @Test
    fun `a new bot keeps its own kit and gets no help`() {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.isBot).thenReturn(true)

        StarterKit.firstLogin(bot)

        assertEquals(StarterKit.botItems().map { it.id to it.amount }, held(bot.inventory))
        assertEquals(emptyList<Pair<Int, Int>>(), held(bot.bank))
        assertFalse(bot.firstLogin)
        assertFalse(bot.firstLoginHelpDue)
    }

    @Test
    fun `the help waits for the character screen to close`() {
        val player = InventoryProductionFixtures.bot()
        `when`(player.overlays.has(DesignPlayerInterface::class.java)).thenReturn(true)
        StarterKit.firstLogin(player)
        val task = scheduled(player)

        run(task)
        assertEquals(emptyList<String>(), messages(player))

        `when`(player.overlays.has(DesignPlayerInterface::class.java)).thenReturn(false)
        run(task)
        assertEquals(StarterKit.HELP, messages(player))
        assertFalse(player.firstLoginHelpDue)
    }

    @Test
    fun `a player who leaves on the character screen is still due the help`() {
        val player = InventoryProductionFixtures.bot()
        `when`(player.overlays.has(DesignPlayerInterface::class.java)).thenReturn(true)
        StarterKit.firstLogin(player)
        `when`(player.state).thenReturn(EntityState.INACTIVE)

        run(scheduled(player))

        assertEquals(emptyList<String>(), messages(player))
        assertTrue(player.firstLoginHelpDue)
    }
}

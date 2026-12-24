package api.widget

import io.luna.game.event.impl.ButtonClickEvent
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.def.WidgetDefinition.WidgetType
import io.luna.game.model.mob.Player
import io.luna.net.client.ClientInterfaceState
import io.luna.net.client.ClientPacketValidator
import io.luna.net.codec.ByteMessage
import io.luna.net.msg.GameMessageWriter
import io.luna.net.msg.out.CloseWindowsMessageWriter
import io.luna.net.msg.out.InterfaceMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import io.netty.buffer.Unpooled
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks what [ProgressBar] and [OptionButton] send, and which clicks the server takes afterwards.
 *
 * @author cbartram
 */
class SharedExchangePartsTest {

    companion object {

        private const val ROOT = 15_400
        private val BUTTONS = listOf(15_401, 15_402, 15_403)
        private val LAYERS = listOf(15_411, 15_412, 15_413)

        @BeforeAll
        @JvmStatic
        fun definitions() {
            store(ROOT, WidgetType.CONTAINER, 0, LAYERS.toTypedArray())
            for (index in BUTTONS.indices) {
                store(LAYERS[index], WidgetType.CONTAINER, 0, arrayOf(BUTTONS[index]))
                store(BUTTONS[index], WidgetType.TEXT, 1, emptyArray())
            }
        }

        private fun store(id: Int, type: WidgetType, action: Int, children: Array<Int>) {
            WidgetDefinition.ALL.storeDefinition(
                WidgetDefinition(id, -1, type, emptyArray(), children, false, emptyArray(), "", "", -1, -1, action, 0))
        }
    }

    private val state = ClientInterfaceState()
    private val sent = mutableListOf<GameMessageWriter>()
    private val player: Player = mock(Player::class.java)

    init {
        doAnswer { call ->
            val message = call.getArgument<GameMessageWriter>(0)
            sent += message
            message.recordInterfaceState(player, state)
        }.`when`(player).queue(any(GameMessageWriter::class.java))
    }

    private fun takes(button: Int) =
        ClientPacketValidator.allows(player, ButtonClickEvent(player, button), state)

    /**
     * The offset of every widget that was moved since the last call, read from the packets.
     */
    private fun moves(): Map<Int, Int> {
        val moves = sent.associate { message ->
            val packet: ByteMessage = message.write(player, Unpooled.buffer())
            assertEquals(166, packet.opcode)
            val buffer = packet.buffer
            assertEquals(6, buffer.readableBytes())
            assertEquals(0, buffer.readShortLE().toInt())
            val x = buffer.readShortLE().toInt()
            buffer.readUnsignedShort() to x
        }
        sent.clear()
        return moves
    }

    private val bar = ProgressBar(mapOf(BarColour.ORANGE to 1, BarColour.GREEN to 2, BarColour.RED to 3))

    @Test
    fun aBarMovesTheBoxOfItsColourAndPutsTheOthersBack() {
        bar.show(player, BarColour.GREEN, 40)
        assertEquals(mapOf(1 to 0, 2 to 42, 3 to 0), moves())

        bar.show(player, BarColour.RED, 100)
        assertEquals(mapOf(1 to 0, 2 to 0, 3 to ProgressBar.WIDTH), moves())

        bar.show(player, BarColour.ORANGE, 0)
        assertEquals(mapOf(1 to 0, 2 to 0, 3 to 0), moves())
    }

    @Test
    fun aBarShowsAnyProgressAndNeverMoreThanItsWidth() {
        bar.show(player, BarColour.ORANGE, 1, Int.MAX_VALUE.toLong())
        assertEquals(1, moves()[1])

        bar.show(player, BarColour.ORANGE, Int.MAX_VALUE - 1L, Int.MAX_VALUE.toLong())
        assertEquals(ProgressBar.WIDTH - 1, moves()[1])

        bar.show(player, BarColour.ORANGE, 12, 10)
        assertEquals(ProgressBar.WIDTH, moves()[1])

        bar.show(player, BarColour.ORANGE, Long.MAX_VALUE, Long.MAX_VALUE)
        assertEquals(ProgressBar.WIDTH, moves()[1])

        bar.show(player, BarColour.ORANGE, Long.MAX_VALUE - 1, Long.MAX_VALUE)
        assertEquals(ProgressBar.WIDTH - 1, moves()[1])

        bar.show(player, BarColour.ORANGE, 1, Long.MAX_VALUE)
        assertEquals(1, moves()[1])

        assertThrows(IllegalArgumentException::class.java) { bar.show(player, BarColour.ORANGE, 0, 0) }
    }

    /**
     * The packer draws the bar and the server moves its boxes, so both need the same width.
     */
    @Test
    fun aBarIsAsWideAsThePackerDrawsIt() {
        val layout = Files.readString(Path.of("data", "tools", "interfaces", "layout.py"))
        val drawn = Regex("""(?m)^BAR_WIDTH, BAR_HEIGHT = (\d+),""").find(layout)

        assertEquals(ProgressBar.WIDTH, drawn?.groupValues?.get(1)?.toInt())
    }

    @Test
    fun aMistypedButtonIsNamed() {
        val failure = assertThrows(IllegalArgumentException::class.java) { OptionButton("exchange_parts.solt") }

        assertTrue("exchange_parts.solt" in failure.message!!, failure.message)
    }

    @Test
    fun buttonsAreOnlyTakenWhileTheirWindowIsOpen() {
        BUTTONS.forEach { assertFalse(takes(it)) }

        InterfaceMessageWriter(ROOT).recordInterfaceState(player, state)
        BUTTONS.forEach { assertTrue(takes(it)) }

        CloseWindowsMessageWriter().recordInterfaceState(player, state)
        BUTTONS.forEach { assertFalse(takes(it)) }
    }

    @Test
    fun anOptionThatWasTakenAwayIsNotTakenUntilItIsShownAgain() {
        val button = OptionButton(BUTTONS, LAYERS)
        InterfaceMessageWriter(ROOT).recordInterfaceState(player, state)

        button.showOnly(player, 1, 3)
        assertEquals(listOf(true, false, true), BUTTONS.map(::takes))

        button.showOnly(player)
        assertEquals(listOf(false, false, false), BUTTONS.map(::takes))

        button.showAll(player)
        assertEquals(listOf(true, true, true), BUTTONS.map(::takes))
        assertThrows(IllegalArgumentException::class.java) { button.showOnly(player, 4) }
    }

    @Test
    fun partsAreFoundByTheNamesThatThePackerGivesThem() {
        val button = OptionButton("exchange_parts.slot")

        assertEquals(3, button.size)
        assertEquals(ImportedWidgets.id("exchange_parts.slot.2"), button.id(2))
        ProgressBar("exchange_parts.part").show(player, BarColour.ORANGE, 40)
        assertEquals(42, moves()[ImportedWidgets.id("exchange_parts.part.orange")])
    }
}

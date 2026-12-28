package io.luna.game.model.mob

import io.luna.net.codec.ByteMessage
import io.luna.util.StringUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * @author cbartram
 */
class HeardChatTest {

    private val chat = HeardChat()

    private fun packed(text: String): ByteArray {
        val buffer = ByteMessage.raw()
        return try {
            StringUtils.packText(text, buffer)
            buffer.getBytes(buffer.content().readableBytes())
        } finally {
            buffer.releaseAll()
        }
    }

    @Test
    fun keepsTheNewestLinesOfASenderForAMinute() {
        repeat(15) { chat.add(1, false, packed("line $it"), 1_000L + it) }

        val lines = chat.from(1, false, 2_000)

        assertEquals(10, lines.size)
        assertEquals("line 5", lines.first().text().lowercase())
        assertEquals("line 14", lines.last().text().lowercase())
        assertTrue(chat.from(1, true, 2_000).isEmpty())
        assertTrue(chat.from(1, false, 1_015 + HeardChat.KEEP_MILLIS).isEmpty())
    }

    @Test
    fun aCrowdDoesNotPushOutTheLinesOfSomebody() {
        chat.add(1, false, packed("first"), 0)
        chat.add(1, true, packed("secret"), 0)
        repeat(1_000) { chat.add(2, false, packed("noise"), 1) }

        assertEquals(1, chat.from(1, false, 1).size)
        assertEquals(1, chat.from(1, true, 1).size)
    }

    @Test
    fun theLongestSilentSenderMakesRoom() {
        repeat(HeardChat.CAPACITY + 1) { chat.add(it + 1L, false, packed("hello"), 0) }

        assertTrue(chat.from(1, false, 0).isEmpty())
        assertEquals(1, chat.from(2, false, 0).size)
    }

    @Test
    fun bytesThatAreNoTextDoNotThrow() {
        chat.add(1, true, byteArrayOf(0xD0.toByte()), 0)
        chat.add(1, true, ByteArray(250) { -1 }, 0)

        assertEquals(2, chat.from(1, true, 0).size)
    }
}

package io.luna.net.msg.out

import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.chunk.ChunkManager
import io.luna.game.model.chunk.ChunkUpdatableRequest
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.GroundItem
import io.luna.game.model.mob.Player
import io.luna.net.codec.ByteMessage
import io.luna.net.msg.GameMessageWriter
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*

/**
 * Checks the ground item packets for clients that read amounts in full and for clients that do not.
 *
 * @author cbartram
 */
class GroundItemAmountTest {

    private val old = player(false)
    private val full = player(true)

    private fun player(readsFullAmounts: Boolean): Player {
        val player = mock(Player::class.java)
        `when`(player.readsFullGroundAmounts()).thenReturn(readsFullAmounts)
        return player
    }

    /** The opcode and the bytes that [writer] writes for [player]. */
    private fun write(writer: GameMessageWriter, player: Player): Pair<Int, ByteArray> {
        val buffer = ByteMessage.pooledBuffer()
        try {
            val msg = writer.write(player, buffer)
            val bytes = ByteArray(msg.buffer.readableBytes())
            msg.buffer.getBytes(msg.buffer.readerIndex(), bytes)
            return msg.opcode to bytes
        } finally {
            buffer.release(buffer.refCnt())
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun amountsBelowTheShortLimitLookTheSameToEveryClient() {
        val add = AddGroundItemMessageWriter(995, 65_534, 0x12)
        for (player in listOf(old, full)) {
            val (opcode, sent) = write(add, player)
            assertEquals(107, opcode)
            // the id, the negated offset and the amount with 128 added to its low byte
            assertArrayEquals(bytes(0x03, 0xe3, -0x12, 0xff, 0x7e), sent)
        }
        val (opcode, sent) = write(UpdateGroundItemMessageWriter(0x12, 995, 5, 65_534), full)
        assertEquals(121, opcode)
        assertArrayEquals(bytes(0x12, 0x03, 0xe3, 0, 5, 0xff, 0xfe), sent)
    }

    @Test fun aClientThatReadsFullAmountsGetsLargeOnesInFourBytes() {
        val (opcode, sent) = write(AddGroundItemMessageWriter(995, 100_000, 0x12), full)
        assertEquals(11, opcode)
        assertArrayEquals(bytes(0x03, 0xe3, -0x12, 0, 0x01, 0x86, 0xa0), sent)
        // the limit itself too, so that a client can tell it from a capped amount
        assertEquals(11, write(AddGroundItemMessageWriter(995, 65_535, 0), full).first)
    }

    @Test fun otherClientsKeepTheShortFormWithTheAmountCapped() {
        val (opcode, sent) = write(AddGroundItemMessageWriter(995, 100_000, 0x12), old)
        assertEquals(107, opcode)
        assertArrayEquals(bytes(0x03, 0xe3, -0x12, 0xff, 0x7f), sent)
        val update = write(UpdateGroundItemMessageWriter(0x12, 995, 100_000, 200_000), old)
        assertEquals(121, update.first)
        assertArrayEquals(bytes(0x12, 0x03, 0xe3, 0xff, 0xff, 0xff, 0xff), update.second)
    }

    @Test fun anUpdateFromOrToALargeAmountNamesBothInFull() {
        val grown = write(UpdateGroundItemMessageWriter(0x12, 995, 5, 100_000), full)
        assertEquals(12, grown.first)
        assertArrayEquals(bytes(0x12, 0x03, 0xe3, 0, 0, 0, 5, 0, 0x01, 0x86, 0xa0), grown.second)
        assertEquals(12, write(UpdateGroundItemMessageWriter(0x12, 995, 100_000, 5), full).first)
    }

    @Test fun sayingSoAfterTheItemsWereShownSendsTheirFullAmounts() {
        val manager = ChunkManager(mock(World::class.java, RETURNS_DEEP_STUBS))
        val position = Position(3200, 3200)
        for (amount in listOf(100, 100_000)) {
            val item = mock(GroundItem::class.java)
            `when`(item.position).thenReturn(position)
            `when`(item.computeCurrentView()).thenReturn(ChunkUpdatableView.globalView())
            val repository = manager.load(position)
            repository.queueUpdate(ChunkUpdatableRequest(item, AddGroundItemMessageWriter(995, amount, 0), true))
            repository.resetUpdates()
        }
        val player = player(true)
        `when`(player.position).thenReturn(position)
        `when`(player.lastRegion).thenReturn(position)

        manager.sendFullGroundAmounts(player)

        val queued = ArgumentCaptor.forClass(GameMessageWriter::class.java)
        verify(player).queue(queued.capture())
        // the chunk frame: its place, and the one update of the large stack from the capped amount to the true one
        val (opcode, sent) = write(queued.value, player)
        assertEquals(183, opcode)
        assertArrayEquals(bytes(0, 0, 0xff, 0xff, 0, 0x01, 0x86, 0xa0), sent.takeLast(8).toByteArray())
        assertEquals(2 + 1 + 11, sent.size)
        assertEquals(12, sent[2].toInt())
    }
}

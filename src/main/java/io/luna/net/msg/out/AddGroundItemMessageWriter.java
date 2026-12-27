package io.luna.net.msg.out;

import io.luna.game.model.chunk.ChunkUpdatableMessage;
import io.luna.game.model.item.GroundItem;
import io.luna.game.model.mob.Player;
import io.luna.net.codec.ByteMessage;
import io.luna.net.codec.ValueType;
import io.luna.net.msg.GameMessageWriter;
import io.netty.buffer.ByteBuf;

import java.util.Optional;

/**
 * A {@link GameMessageWriter} implementation that displays a {@link GroundItem}.
 *
 * @author lare96
 */
public final class AddGroundItemMessageWriter extends GameMessageWriter implements ChunkUpdatableMessage {

    /**
     * The item identifier.
     */
    private final int id;

    /**
     * The amount.
     */
    private final int amount;

    /**
     * The offset.
     */
    private final int offset;

    /**
     * Creates a new {@link AddGroundItemMessageWriter}.
     *
     * @param id The item identifier.
     * @param amount The amount.
     * @param offset The position offset.
     */
    public AddGroundItemMessageWriter(int id, int amount, int offset) {
        this.id = id;
        this.amount = amount;
        this.offset = offset;
    }

    /**
     * The update that gives a client that reads full amounts the amount of an item that it was shown in the two byte
     * form, or nothing if that form held all of it.
     */
    public Optional<UpdateGroundItemMessageWriter> fullAmountUpdate() {
        if (amount < GroundItem.SHORT_AMOUNT_LIMIT) {
            return Optional.empty();
        }
        return Optional.of(new UpdateGroundItemMessageWriter(offset, id, GroundItem.SHORT_AMOUNT_LIMIT, amount));
    }

    @Override
    public ByteMessage write(Player player, ByteBuf buffer) {
        boolean full = amount >= GroundItem.SHORT_AMOUNT_LIMIT && player.readsFullGroundAmounts();
        ByteMessage msg = ByteMessage.message(full ? 11 : 107, buffer);
        msg.putShort(id);
        msg.put(offset, ValueType.NEGATE);
        if (full) {
            msg.putInt(amount);
        } else {
            msg.putShort(Math.min(amount, GroundItem.SHORT_AMOUNT_LIMIT), ValueType.ADD);
        }
        return msg;
    }
}

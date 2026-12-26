package io.luna.game.model.mob.block;

import io.luna.game.model.mob.block.UpdateFlagSet.UpdateFlag;
import io.luna.game.model.mob.Player;
import io.luna.net.codec.ByteMessage;
import io.luna.net.codec.ValueType;

/**
 * An {@link UpdateBlock} implementation for the {@code PRIMARY_HIT} update block.
 *
 * @author lare96
 */
public final class PrimaryHitUpdateBlock extends UpdateBlock {

    /**
     * Creates a new {@link PrimaryHitUpdateBlock}.
     */
    public PrimaryHitUpdateBlock() {
        super(UpdateFlag.PRIMARY_HIT);
    }

    @Override
    public void encodeForPlayer(ByteMessage msg, UpdateBlockData data, Player viewer) {
        msg.put(data.hit1.getDamage(), ValueType.SUBTRACT);
        msg.put(data.hit1.getOpcode(viewer), ValueType.NEGATE);
        msg.put(data.hit1.getCurrentHealth(), ValueType.SUBTRACT);
        msg.put(data.hit1.getTotalHealth());
    }

    @Override
    public void encodeForNpc(ByteMessage msg, UpdateBlockData data, Player viewer) {
        msg.put(data.hit1.getDamage(), ValueType.ADD);
        msg.put(data.hit1.getOpcode(viewer), ValueType.ADD);
        msg.put(data.hit1.getCurrentHealth());
        msg.put(data.hit1.getTotalHealth(), ValueType.SUBTRACT);
    }

    @Override
    public int getPlayerMask() {
        return 0x80;
    }

    @Override
    public int getNpcMask() {
        return 0x80;
    }
}
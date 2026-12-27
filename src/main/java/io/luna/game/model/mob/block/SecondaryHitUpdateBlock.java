package io.luna.game.model.mob.block;

import io.luna.game.model.mob.block.UpdateFlagSet.UpdateFlag;
import io.luna.game.model.mob.Player;
import io.luna.net.codec.ByteMessage;
import io.luna.net.codec.ValueType;

/**
 * An {@link UpdateBlock} implementation for the {@code SECONDARY_HIT} update block.
 *
 * @author lare96
 */
public final class SecondaryHitUpdateBlock extends UpdateBlock {

    /**
     * Creates a new {@link SecondaryHitUpdateBlock}.
     */
    public SecondaryHitUpdateBlock() {
        super(UpdateFlag.SECONDARY_HIT);
    }

    @Override
    public void encodeForPlayer(ByteMessage msg, UpdateBlockData data, Player viewer) {
        msg.put(data.hit2.getDamage(), ValueType.ADD);
        msg.put(data.hit2.getOpcode(viewer), ValueType.SUBTRACT);
        msg.put(data.hit2.getCurrentHealth(), ValueType.NEGATE);
        msg.put(data.hit2.getTotalHealth());
    }

    @Override
    public void encodeForNpc(ByteMessage msg, UpdateBlockData data, Player viewer) {
        msg.put(data.hit2.getDamage(), ValueType.SUBTRACT);
        boolean exact = data.hit2.sendsExactHealth(viewer);
        int opcode = data.hit2.getOpcode(viewer);
        msg.put(exact ? opcode | Hit.EXACT_HEALTH : opcode, ValueType.SUBTRACT);
        msg.put(data.hit2.getCurrentHealth());
        msg.put(data.hit2.getTotalHealth(), ValueType.NEGATE);
        if (exact) {
            msg.putShort(data.hit2.getExactCurrentHealth());
            msg.putShort(data.hit2.getExactTotalHealth());
        }
    }

    @Override
    public int getPlayerMask() {
        return 0x400;
    }

    @Override
    public int getNpcMask() {
        return 0x10;
    }
}

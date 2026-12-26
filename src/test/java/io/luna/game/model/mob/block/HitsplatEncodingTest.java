package io.luna.game.model.mob.block;

import io.luna.game.model.EntityType;
import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.block.Hit.HitType;
import io.luna.net.codec.ByteMessage;
import io.netty.buffer.ByteBuf;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests which hitsplat each viewer is sent for a hit on a player or an NPC.
 *
 * @author cbartram
 */
final class HitsplatEncodingTest {

    private static final Player ATTACKER = viewer(true);
    private static final Player ONLOOKER = viewer(true);
    private static final Player SECOND_ONLOOKER = viewer(true);
    private static final Player OLD_CLIENT = viewer(false);

    @Test
    void theWireNumberDependsOnTheViewer() {
        Player victim = viewer(true);
        Hit normal = hit(5, HitType.NORMAL, ATTACKER, victim, false);
        assertEquals(1, normal.getOpcode(ATTACKER));
        assertEquals(1, normal.getOpcode(victim));
        assertEquals(Hit.TINTED_NORMAL, normal.getOpcode(ONLOOKER));
        assertEquals(1, normal.getOpcode(OLD_CLIENT));

        Hit max = hit(20, HitType.NORMAL, ATTACKER, victim, true);
        assertEquals(Hit.MAXIMUM, max.getOpcode(ATTACKER));
        assertEquals(1, max.getOpcode(victim));
        assertEquals(Hit.TINTED_NORMAL, max.getOpcode(ONLOOKER));
        assertEquals(1, max.getOpcode(OLD_CLIENT));

        Hit block = hit(0, HitType.BLOCKED, ATTACKER, victim, false);
        assertEquals(0, block.getOpcode(ATTACKER));
        assertEquals(0, block.getOpcode(victim));
        assertEquals(Hit.TINTED_BLOCKED, block.getOpcode(ONLOOKER));
        assertEquals(0, block.getOpcode(OLD_CLIENT));

        assertEquals(2, hit(3, HitType.POISON, null, victim, false).getOpcode(ONLOOKER));
        assertEquals(3, hit(3, HitType.DISEASE, null, victim, false).getOpcode(ONLOOKER));
        assertEquals(Hit.TINTED_NORMAL, hit(3, HitType.NORMAL, null, victim, false).getOpcode(ONLOOKER));
        assertEquals(1, hit(3, HitType.NORMAL, null, victim, false).getOpcode(victim));
    }

    @Test
    void npcViewersShareOneBlockWithoutSharingTheAttackersOrAnOldClients() {
        Npc npc = npc();
        hitOn(npc, hit(20, HitType.NORMAL, ATTACKER, npc, true), hit(0, HitType.BLOCKED, ONLOOKER, npc, false));
        NpcUpdateBlockSet set = new NpcUpdateBlockSet();

        // The attacker of the first hit goes first, so a shared block made from its view would show up below.
        assertNpcTypes(set, npc, ATTACKER, Hit.MAXIMUM, Hit.TINTED_BLOCKED);
        assertNpcTypes(set, npc, SECOND_ONLOOKER, Hit.TINTED_NORMAL, Hit.TINTED_BLOCKED);
        assertNpcTypes(set, npc, ONLOOKER, Hit.TINTED_NORMAL, 0);
        assertNpcTypes(set, npc, OLD_CLIENT, 1, 0);
        assertNpcTypes(set, npc, ATTACKER, Hit.MAXIMUM, Hit.TINTED_BLOCKED);
        assertNpcTypes(set, npc, SECOND_ONLOOKER, Hit.TINTED_NORMAL, Hit.TINTED_BLOCKED);
    }

    @Test
    void playerViewersShareOneBlockWithoutSharingTheAttackersOrAnOldClients() {
        Player victim = mock(Player.class, RETURNS_DEEP_STUBS);
        when(victim.getType()).thenReturn(EntityType.PLAYER);
        when(victim.asPlr()).thenReturn(victim);
        cache(victim);
        hitOn(victim, hit(20, HitType.NORMAL, ATTACKER, victim, true), null);
        PlayerUpdateBlockSet set = new PlayerUpdateBlockSet();

        assertEquals(Hit.TINTED_NORMAL, playerType(set, victim, ONLOOKER));
        assertEquals(Hit.MAXIMUM, playerType(set, victim, ATTACKER));
        assertEquals(1, playerType(set, victim, OLD_CLIENT));
        assertEquals(Hit.TINTED_NORMAL, playerType(set, victim, SECOND_ONLOOKER));
    }

    private static void assertNpcTypes(NpcUpdateBlockSet set, Npc npc, Player viewer, int first, int second) {
        byte[] bytes = encode(set, npc, viewer);
        // Mask, then the first hit's damage, type, health and maximum, then the same of the second.
        assertEquals(9, bytes.length);
        assertEquals(first, bytes[2] - 128 & 0xff, "first hit");
        assertEquals(second, 128 - bytes[6] & 0xff, "second hit");
    }

    private static int playerType(PlayerUpdateBlockSet set, Player victim, Player viewer) {
        return -encode(set, victim, viewer)[2] & 0xff;
    }

    private static <E extends Mob> byte[] encode(AbstractUpdateBlockSet<E> set, E mob, Player viewer) {
        ByteMessage msg = ByteMessage.raw();
        try {
            set.encode(mob, msg, UpdateState.UPDATE_LOCAL, viewer);
            byte[] bytes = new byte[msg.getBuffer().readableBytes()];
            msg.getBuffer().getBytes(msg.getBuffer().readerIndex(), bytes);
            return bytes;
        } finally {
            msg.release();
        }
    }

    private static Hit hit(int damage, HitType type, Player source, Mob victim, boolean maximum) {
        return new Hit(damage, type, 50, 99, source, victim, maximum);
    }

    private static Player viewer(boolean drawsViewerHitsplats) {
        Player player = mock(Player.class);
        when(player.drawsViewerHitsplats()).thenReturn(drawsViewerHitsplats);
        return player;
    }

    private static Npc npc() {
        Npc npc = mock(Npc.class);
        when(npc.getType()).thenReturn(EntityType.NPC);
        cache(npc);
        return npc;
    }

    private static void cache(Mob mob) {
        AtomicReference<ByteBuf> cached = new AtomicReference<>();
        when(mob.acquireCachedBlock())
                .thenAnswer(call -> cached.get() == null ? null : cached.get().retainedDuplicate());
        doAnswer(call -> cached.compareAndSet(null, ((ByteMessage) call.getArgument(0)).getBuffer().copy()))
                .when(mob).cacheBlockIfAbsent(any());
    }

    private static void hitOn(Mob mob, Hit first, Hit second) {
        UpdateFlagSet flags = new UpdateFlagSet();
        when(mob.getFlags()).thenReturn(flags);
        UpdateBlockData.Builder builder = new UpdateBlockData.Builder(mob);
        builder.hit1(first);
        if (second != null) {
            builder.hit2(second);
        }
        UpdateBlockData data = builder.build();
        when(mob.getFlagData()).thenReturn(flags.snapshot());
        when(mob.getBlockData()).thenReturn(data);
    }
}

package io.luna.game.model.mob.combat.damage;

import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Checks that the record of damage can be carried over to another form of the same mob.
 *
 * @author cbartram
 */
class CombatDamageStackTest {

    private final Npc npc = mock(Npc.class, RETURNS_DEEP_STUBS);

    private final CombatDamageStack stack = new CombatDamageStack(npc);

    private Player player(long hash) {
        Player player = mock(Player.class);
        when(player.asPlr()).thenReturn(player);
        when(player.getUsernameHash()).thenReturn(hash);
        when(npc.getWorld().getPlayer(hash)).thenReturn(Optional.of(player));
        return player;
    }

    private void hit(Player player, int amount) {
        when(npc.getHealth()).thenReturn(255);
        stack.push(new CombatDamage(player, npc, CombatDamageType.MELEE, OptionalInt.of(amount), true));
    }

    @Test
    void restoredDamageCountsTogetherWithWhatFollows() {
        Player first = player(1);
        Player second = player(2);
        hit(first, 100);
        hit(second, 20);
        Map<Long, Integer> damage = stack.copy();
        stack.clear();
        assertNull(stack.getHighestDamage());

        stack.restore(damage);
        hit(second, 70);
        assertSame(first, stack.getHighestDamage());
        assertEquals(List.of(first, second), stack.getContributors());
        hit(second, 20);
        assertSame(second, stack.getHighestDamage());
    }

    @Test
    void theTotalCountsWhoIsOfflineAndTheListDoesNot() {
        Player first = player(1);
        Player second = player(2);
        hit(first, 30);
        hit(second, 20);
        when(npc.getWorld().getPlayer(1)).thenReturn(Optional.empty());
        assertEquals(Map.of(second, 20), stack.getDamageByPlayer());
        assertEquals(50, stack.getTotalDamage());

        stack.clear();
        assertEquals(Map.of(), stack.getDamageByPlayer());
        assertEquals(0, stack.getTotalDamage());
    }

    @Test
    void theCopyDoesNotChangeWithTheRecord() {
        Player player = player(1);
        hit(player, 10);
        Map<Long, Integer> damage = stack.copy();
        hit(player, 10);
        assertEquals(Map.of(1L, 10), damage);

        stack.restore(damage);
        hit(player, 5);
        assertEquals(Map.of(1L, 10), damage);
        assertEquals(Map.of(1L, 15), stack.copy());
    }

    @Test
    void anEmptyRecordStaysEmpty() {
        stack.restore(stack.copy());
        assertEquals(Map.of(), stack.copy());
        assertNull(stack.getHighestDamage());
        assertEquals(List.of(), stack.getContributors());
    }
}

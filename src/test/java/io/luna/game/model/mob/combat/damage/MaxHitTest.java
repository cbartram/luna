package io.luna.game.model.mob.combat.damage;

import io.luna.game.model.mob.Npc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Tests which hits count as the max hit of their attack.
 *
 * @author cbartram
 */
final class MaxHitTest {

    private final Npc attacker = mock(Npc.class);
    private final Npc victim = mock(Npc.class);

    private CombatDamageRequest.Builder request(int maxHit) {
        return CombatDamageRequest.builder(attacker, victim, CombatDamageType.MELEE)
                .setBaseAccuracy(1.0)
                .setFlatBonusAccuracy(1.0)
                .setBaseMaxHit(maxHit);
    }

    @Test
    void onlyTheHighestRollIsAMaxHit() {
        assertMaximumAt(request(3), 3);
        assertMaximumAt(request(10).setPercentBonusDamage(0.5), 15);
        assertMaximumAt(request(10).setPercentBonusDamage(-0.5), 5);
        assertMaximumAt(request(2).setFlatBonusDamage(4), 6);
    }

    @Test
    void aHitOfNothingIsNeverAMaxHit() {
        for (int roll = 0; roll < 50; roll++) {
            assertFalse(request(0).build().resolve().isMaximum());
        }
        assertFalse(CombatDamageRequest.inaccurate(attacker, victim, CombatDamageType.MELEE).resolve().isMaximum());
    }

    @Test
    void aCutDownHitIsNoLongerAMaxHit() {
        CombatDamage max = resolveMaximum(request(5));
        assertTrue(max.cappedAt(5).isMaximum());
        assertTrue(max.withLaunchExperience().isMaximum());
        assertFalse(max.cappedAt(4).isMaximum());
    }

    private static CombatDamage resolveMaximum(CombatDamageRequest.Builder request) {
        for (int roll = 0; roll < 1000; roll++) {
            CombatDamage damage = request.build().resolve();
            if (damage.isMaximum()) {
                return damage;
            }
        }
        throw new AssertionError("no max hit in 1000 rolls");
    }

    private static void assertMaximumAt(CombatDamageRequest.Builder request, int top) {
        assertEquals(top, resolveMaximum(request).getRawAmount());
        for (int roll = 0; roll < 200; roll++) {
            CombatDamage damage = request.build().resolve();
            assertEquals(damage.getRawAmount() == top, damage.isMaximum(), "rolled " + damage.getRawAmount());
        }
    }
}

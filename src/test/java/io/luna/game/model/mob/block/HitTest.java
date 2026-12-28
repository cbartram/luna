package io.luna.game.model.mob.block;

import io.luna.game.model.mob.block.Hit.HitType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the health that a {@link Hit} tells the client.
 *
 * @author cbartram
 */
final class HitTest {

    private static Hit hit(int currentHealth, int totalHealth) {
        return new Hit(1, HitType.NORMAL, currentHealth, totalHealth);
    }

    @Test
    void healthThatFitsIsSentAsItIs() {
        for (int health = 0; health <= 255; health++) {
            assertEquals(health, hit(health, 255).getCurrentHealth());
        }
        assertEquals(255, hit(9, 255).getTotalHealth());
        assertEquals(99, hit(9, 99).getTotalHealth());
    }

    /**
     * Compares what the client makes out of the two bytes with the real share of health, for a boss with 1,500 hitpoints.
     */
    @Test
    void barOfABossShrinksWithEveryHit() {
        int last = 255;
        for (int health = 1500; health >= 0; health--) {
            Hit hit = hit(health, 1500);
            int current = hit.getCurrentHealth() & 0xFF;
            int total = hit.getTotalHealth() & 0xFF;
            assertEquals(hit.getCurrentHealth(), current);
            assertEquals(health / 1500.0, (double) current / total, 1.0 / 255, "at " + health);
            assertTrue(current <= last, "at " + health);
            last = current;
        }
    }

    @Test
    void barIsOnlyEmptyOnceTheBossIsDead() {
        assertEquals(255, hit(1500, 1500).getCurrentHealth());
        assertEquals(1, hit(1, 1500).getCurrentHealth());
        assertEquals(0, hit(0, 1500).getCurrentHealth());
    }

    @Test
    void healthAboveTheMaximumFillsTheBar() {
        assertEquals(255, hit(1600, 1500).getCurrentHealth());
    }

    @Test
    void aNormalHitTakesTheCurrentHealthBeforeTheTotal() {
        Hit hit = new Hit(1, 30, 99);
        assertEquals(30, hit.getCurrentHealth());
        assertEquals(99, hit.getTotalHealth());
    }
}

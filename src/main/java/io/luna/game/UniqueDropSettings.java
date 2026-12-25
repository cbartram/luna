package io.luna.game;

import java.util.HashMap;
import java.util.Map;

/**
 * Settings parsed from {@code game.unique_drops} of {@code ./data/luna.jsonc}: how often monsters drop what sets them
 * apart, such as the abyssal whip. Without the section they drop it at the normal rate.
 *
 * @author cbartram
 */
public final class UniqueDropSettings {

    /**
     * The multiplier of every monster without one of its own.
     */
    private Double multiplier;

    /**
     * Multipliers by the names of monsters.
     */
    private Map<String, Double> monsters;

    /**
     * Returns how many times as often every monster without a multiplier of its own gives its unique drops. 1 is the
     * normal rate, and 0 turns them off.
     */
    public double multiplier() {
        return valid(multiplier);
    }

    /**
     * Returns the multipliers that take the place of {@link #multiplier()} for single monsters, by their names.
     */
    public Map<String, Double> monsters() {
        Map<String, Double> valid = new HashMap<>();
        if (monsters != null) {
            monsters.forEach((name, value) -> valid.put(name, valid(value)));
        }
        return valid;
    }

    private static double valid(Double multiplier) {
        return multiplier == null || !Double.isFinite(multiplier) ? 1.0 : Math.max(0.0, multiplier);
    }
}

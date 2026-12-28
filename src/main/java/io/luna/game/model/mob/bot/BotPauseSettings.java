package io.luna.game.model.mob.bot;

/**
 * Settings for the short breaks and misclicks of bots, {@code bots.pauses} in {@code luna.jsonc}. A missing value takes
 * its default.
 *
 * @author cbartram
 */
public final class BotPauseSettings {

    /**
     * The settings of a file without the {@code pauses} section.
     */
    static final BotPauseSettings DEFAULT = new BotPauseSettings(null, null, null, null);

    private final Boolean enabled;

    private final Integer breakEveryMinutes;

    private final Double longBreakChance;

    private final Double misclickChance;

    public BotPauseSettings(Boolean enabled, Integer breakEveryMinutes, Double longBreakChance,
                            Double misclickChance) {
        this.enabled = enabled;
        this.breakEveryMinutes = breakEveryMinutes;
        this.longBreakChance = longBreakChance;
        this.misclickChance = misclickChance;
    }

    /**
     * @return {@code true} if bots take breaks and misclick.
     */
    public boolean enabled() {
        return enabled == null || enabled;
    }

    /**
     * @return About how many minutes a bot of average dexterity works between two breaks, or 0 for no breaks.
     */
    public int breakEveryMinutes() {
        return breakEveryMinutes == null ? 30 : Math.max(0, breakEveryMinutes);
    }

    /**
     * @return The part of the breaks that lasts minutes instead of seconds, from 0 to 1.
     */
    public double longBreakChance() {
        return longBreakChance == null ? 0.15 : Math.clamp(longBreakChance, 0.0, 1.0);
    }

    /**
     * @return The chance that a bot of average dexterity misclicks when it clicks a tree or a rock, from 0 to 1.
     */
    public double misclickChance() {
        return misclickChance == null ? 0.02 : Math.clamp(misclickChance, 0.0, 1.0);
    }
}

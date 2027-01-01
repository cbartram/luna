package io.luna.game.model.mob.bot;

/**
 * Settings for the raids of player killers on the lairs of the Wilderness bosses, {@code bots.lair_raids} in
 * {@code luna.jsonc}. A missing value takes its default.
 *
 * @author cbartram
 */
public final class LairRaidSettings {

    /**
     * The settings of a file without the {@code lair_raids} section.
     */
    static final LairRaidSettings DEFAULT = new LairRaidSettings(null, null, null, null);

    private final Double frequency;

    private final Integer pauseMinutes;

    private final Double clanShare;

    private final Double ambushShare;

    public LairRaidSettings(Double frequency, Integer pauseMinutes, Double clanShare, Double ambushShare) {
        this.frequency = frequency;
        this.pauseMinutes = pauseMinutes;
        this.clanShare = clanShare;
        this.ambushShare = ambushShare;
    }

    /**
     * @return How often raids come, where 1 is the normal rate and 0 is never.
     */
    public double frequency() {
        return frequency == null ? 1.0 : Math.max(0.0, frequency);
    }

    /**
     * @return How many minutes a lair is left alone after a raid.
     */
    public int pauseMinutes() {
        return pauseMinutes == null ? 20 : Math.max(0, pauseMinutes);
    }

    /**
     * @return The part of the raids on the large lairs that clans make, from 0 to 1.
     */
    public double clanShare() {
        return clanShare == null ? 0.4 : Math.clamp(clanShare, 0.0, 1.0);
    }

    /**
     * @return The part of the raids that wait on the way out instead of going in, from 0 to 1.
     */
    public double ambushShare() {
        return ambushShare == null ? 0.3 : Math.clamp(ambushShare, 0.0, 1.0);
    }
}

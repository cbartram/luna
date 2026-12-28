package io.luna.game.event.impl;

import io.luna.game.model.mob.Player;

/**
 * An event sent when a player reports another one with the report abuse screen.
 *
 * @author cbartram
 */
public final class ReportPlayerEvent extends PlayerEvent {

    /**
     * The number of rules on the report abuse screen.
     */
    public static final int RULES = 13;

    /**
     * The username hash of the reported player.
     */
    private final long name;

    /**
     * The broken rule, counting from zero.
     */
    private final int rule;

    /**
     * If the reporter asked for the reported player to be muted.
     */
    private final boolean mute;

    /**
     * Creates a new {@link ReportPlayerEvent}.
     *
     * @param player The reporter.
     * @param name The username hash of the reported player.
     * @param rule The broken rule, counting from zero.
     * @param mute If the reporter asked for a mute.
     */
    public ReportPlayerEvent(Player player, long name, int rule, boolean mute) {
        super(player);
        this.name = name;
        this.rule = rule;
        this.mute = mute;
    }

    /**
     * @return The username hash of the reported player.
     */
    public long getName() {
        return name;
    }

    /**
     * @return The broken rule, counting from zero.
     */
    public int getRule() {
        return rule;
    }

    /**
     * @return If the reporter asked for a mute, which only staff may.
     */
    public boolean isMute() {
        return mute;
    }
}

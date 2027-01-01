package io.luna.game.model.mob.block;

import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Npc;
import io.luna.game.model.mob.Player;

/**
 * Represents single damage hit applied to a mob.
 * <p>
 * Hits are displayed to nearby players as "hitsplats"—numeric damage bubbles above the mob. A hit combines:
 * </p>
 * <ul>
 *     <li>The damage amount inflicted.</li>
 *     <li>A visual style that describes how the hit occurred (blocked, normal, poison, venom, disease).</li>
 *     <li>The mob's current and maximum health after the hit is applied, for updating the HP bar.</li>
 *     <li>Who dealt and who took the hit, and whether it was a max hit, which decide how each viewer sees it.</li>
 * </ul>
 *
 * @author lare96
 */
public final class Hit {

    /**
     * Defines the different hitsplat styles supported by the 317 protocol.
     */
    public enum HitType {

        /**
         * A hit that was successfully blocked or absorbed, usually displayed as a zero
         * with a blue style.
         */
        BLOCKED(0),

        /**
         * Standard red damage hitsplat, shown for normal melee/ranged/magic hits.
         */
        NORMAL(1),

        /**
         * Poison damage over time, typically shown as a green hitsplat.
         */
        POISON(2),

        /**
         * Disease damage over time, yellow hitsplat.
         */
        DISEASE(3),

        /**
         * Venom damage over time. Clients that draw {@link Hit#VENOM} show it dark green, others like poison.
         */
        VENOM(2);

        /**
         * Internal opcode sent to the client when encoding this hitsplat type.
         */
        private final int opcode;

        HitType(int opcode) {
            this.opcode = opcode;
        }

        /**
         * Returns the numeric opcode used by the protocol for this hitsplat type.
         *
         * @return The type opcode.
         */
        public int getOpcode() {
            return opcode;
        }
    }

    /**
     * The virtual button a client clicks after login to say that it draws {@link #TINTED_BLOCKED},
     * {@link #TINTED_NORMAL}, {@link #MAXIMUM} and {@link #VENOM}. Other clients are only ever sent the
     * {@link HitType} opcodes.
     */
    public static final int CLIENT_BUTTON = 20090;

    /**
     * A blocked hit between others than the viewer.
     */
    public static final int TINTED_BLOCKED = 5;

    /**
     * A normal hit between others than the viewer.
     */
    public static final int TINTED_NORMAL = 6;

    /**
     * A max hit that the viewer dealt.
     */
    public static final int MAXIMUM = 7;

    /**
     * A venom hit, whoever took it.
     */
    public static final int VENOM = 8;

    /**
     * The virtual button a client clicks after login to say that it reads {@link #EXACT_HEALTH} hits.
     */
    public static final int EXACT_HEALTH_CLIENT_BUTTON = 20091;

    /**
     * Added to the hitsplat number of a hit whose exact health follows it, as two shorts.
     */
    public static final int EXACT_HEALTH = 0x80;

    /**
     * The most health that a hit can carry, because the protocol has one byte for it.
     */
    private static final int MAX_HEALTH = 255;

    /**
     * The raw damage amount inflicted by this hit.
     * <p>
     * This value is rendered in the hitsplat and is also used to update the mob's health on the server side before
     * encoding {@link #currentHealth}.
     * </p>
     */
    private final int damage;

    /**
     * The visual style of the hitsplat (blocked, normal, poison, venom, disease).
     */
    private final HitType type;

    /**
     * The mob's current health after this hit is applied.
     * <p>
     * This value is used by the client to update the HP bar corresponding to the hitsplat. It is a share of
     * {@link #totalHealth}, so it is scaled along with it.
     * </p>
     */
    private final int currentHealth;

    /**
     * The mob's maximum (total) health.
     * <p>
     * Together with {@link #currentHealth}, this lets the client render the correct proportion of the HP bar. Mobs with
     * more than {@link #MAX_HEALTH} are shown as if they had that much.
     * </p>
     */
    private final int totalHealth;

    /**
     * The mob's current and maximum health as they are, without the scaling of {@link #currentHealth}.
     */
    private final int exactCurrentHealth, exactTotalHealth;

    /**
     * The mob that dealt this hit, or {@code null} if nobody did.
     */
    private final Mob source;

    /**
     * The mob that took this hit, or {@code null} if it is not known.
     */
    private final Mob victim;

    /**
     * Whether this is the highest damage that the attack could deal.
     */
    private final boolean maximum;

    /**
     * Creates a new {@link Hit} with an explicit type, that nobody dealt.
     * <p>
     * Health that does not fit into the protocol is scaled down. It is rounded up, so that the HP bar is only empty once
     * the mob is dead.
     *
     * @param damage The damage amount.
     * @param type The hitsplat type.
     * @param currentHealth The mob's health after this hit.
     * @param totalHealth The mob's maximum health.
     */
    public Hit(int damage, HitType type, int currentHealth, int totalHealth) {
        this(damage, type, currentHealth, totalHealth, null, null, false);
    }

    /**
     * Creates a new {@link Hit} with its participants. Health that does not fit into the protocol is scaled down.
     *
     * @param damage The damage amount.
     * @param type The hitsplat type.
     * @param currentHealth The mob's health after this hit.
     * @param totalHealth The mob's maximum health.
     * @param source The mob that dealt the hit, or {@code null}.
     * @param victim The mob that took the hit, or {@code null}.
     * @param maximum Whether this is the highest damage that the attack could deal.
     */
    public Hit(int damage, HitType type, int currentHealth, int totalHealth, Mob source, Mob victim,
               boolean maximum) {
        this.source = source;
        this.victim = victim;
        this.maximum = maximum;
        this.damage = damage;
        this.type = type;
        exactCurrentHealth = currentHealth;
        exactTotalHealth = totalHealth;
        if (totalHealth > MAX_HEALTH) {
            this.currentHealth = Math.min(MAX_HEALTH, Math.ceilDiv(currentHealth * MAX_HEALTH, totalHealth));
            this.totalHealth = MAX_HEALTH;
        } else {
            this.currentHealth = currentHealth;
            this.totalHealth = totalHealth;
        }
    }

    /**
     * Creates a new {@link Hit} with {@link HitType#NORMAL} as the hitsplat type.
     *
     * @param damage The damage amount.
     * @param currentHealth The mob's health after this hit.
     * @param totalHealth The mob's maximum health.
     */
    public Hit(int damage, int currentHealth, int totalHealth) {
        this(damage, HitType.NORMAL, currentHealth, totalHealth);
    }

    /**
     * Returns the hitsplat number that a viewer is sent. Viewers whose client does not draw the extra splats get the
     * number of the {@link HitType}. Others see blocked and normal hits tinted when they neither dealt nor took them,
     * and their own max hits as {@link #MAXIMUM}. Poison, venom and disease look the same to all of them.
     *
     * @param viewer The player who is sent the hit.
     * @return The hitsplat number.
     */
    public int getOpcode(Player viewer) {
        if (!viewer.drawsViewerHitsplats()) {
            return type.getOpcode();
        }
        if (type == HitType.VENOM) {
            return VENOM;
        }
        if (maximum && source == viewer && type == HitType.NORMAL) {
            return MAXIMUM;
        }
        if (!concerns(viewer)) {
            if (type == HitType.BLOCKED) {
                return TINTED_BLOCKED;
            }
            if (type == HitType.NORMAL) {
                return TINTED_NORMAL;
            }
        }
        return type.getOpcode();
    }

    /**
     * Returns whether the viewer is sent the exact health of this hit. That is for monsters whose health fills the byte
     * or had to be scaled into it, and only for viewers whose client reads it. Players never show theirs.
     *
     * @param viewer The player who is sent the hit.
     * @return Whether {@link #EXACT_HEALTH} is added to the hitsplat number.
     */
    public boolean sendsExactHealth(Player viewer) {
        return hasExactHealth() && viewer.readsExactHealth();
    }

    /**
     * @return Whether there is an exact health that {@link #getTotalHealth()} does not tell for sure.
     */
    public boolean hasExactHealth() {
        return victim instanceof Npc && exactTotalHealth >= MAX_HEALTH;
    }

    /**
     * @return The mob's post-hit health without scaling, at most what a short holds.
     */
    public int getExactCurrentHealth() {
        return Math.min(exactCurrentHealth, 0xffff);
    }

    /**
     * @return The mob's maximum health without scaling, at most what a short holds.
     */
    public int getExactTotalHealth() {
        return Math.min(exactTotalHealth, 0xffff);
    }

    /**
     * @param player The player.
     * @return Whether the player dealt or took this hit.
     */
    public boolean concerns(Player player) {
        return source == player || victim == player;
    }

    /**
     * Returns the damage amount inflicted by this hit.
     *
     * @return The raw damage value.
     */
    public int getDamage() {
        return damage;
    }

    /**
     * Returns the visual hitsplat type for this hit.
     *
     * @return The {@link HitType}.
     */
    public HitType getType() {
        return type;
    }

    /**
     * Returns the mob's current health after applying this hit, as the client is told.
     *
     * @return The mob's post-hit health, scaled if its maximum is.
     */
    public int getCurrentHealth() {
        return currentHealth;
    }

    /**
     * Returns the mob's maximum (total) health, as the client is told.
     *
     * @return The mob's maximum health, at most {@link #MAX_HEALTH}.
     */
    public int getTotalHealth() {
        return totalHealth;
    }
}

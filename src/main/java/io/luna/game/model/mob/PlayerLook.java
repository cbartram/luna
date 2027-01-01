package io.luna.game.model.mob;

import io.luna.game.model.item.Equipment;
import io.luna.game.model.item.Item;
import io.luna.game.model.mob.block.Animation;
import io.luna.game.model.mob.block.UpdateFlagSet;
import io.luna.game.model.mob.block.UpdateFlagSet.UpdateFlag;

import java.util.Arrays;

/**
 * What the clients of other players show of a player, as of the last finished tick.
 * <p>
 * The world captures it once the updates of a tick were sent. A bot that decides by this instead of the live player cannot
 * see a weapon, a prayer or a health bar before a real client shows it.
 *
 * @author cbartram
 */
public final class PlayerLook {

    /**
     * The animation of eating and drinking.
     */
    private static final int CONSUME_ANIMATION = 829;

    /**
     * How many ticks clients show a health bar after a hit.
     */
    private static final int HEALTH_BAR_TICKS = 10;

    /**
     * The number of equipment slots. Rings and ammunition are among them, but no client shows those on others.
     */
    private static final int SLOTS = Equipment.AMMUNITION + 1;

    private final Player player;
    private final int[] equipment = new int[SLOTS];
    private PrayerIcon overhead = PrayerIcon.NONE;
    private long overheadTick = -1;
    private long weaponTick = -1;
    private int healthPercent = 100;
    private long healthTick = -1;
    private long consumeTick = -1;
    private boolean held;
    private boolean captured;

    /**
     * Creates a new {@link PlayerLook}.
     *
     * @param player The player that is looked at.
     */
    PlayerLook(Player player) {
        this.player = player;
        Arrays.fill(equipment, -1);
    }

    /**
     * Takes over what this tick's updates told other clients. Call it after they were sent, before the flags are cleared.
     *
     * @param tick The tick that ends.
     */
    public void capture(long tick) {
        UpdateFlagSet flags = player.getFlags();
        if (!captured || flags.flagged(UpdateFlag.APPEARANCE)) {
            captured = true;
            int weapon = equipment[Equipment.WEAPON];
            for (int slot = 0; slot < equipment.length; slot++) {
                equipment[slot] = wornIn(slot);
            }
            if (equipment[Equipment.WEAPON] != weapon) {
                weaponTick = tick;
            }
            if (overhead != player.getPrayerIcon()) {
                overhead = player.getPrayerIcon();
                overheadTick = tick;
            }
        }
        if (flags.flagged(UpdateFlag.PRIMARY_HIT) || flags.flagged(UpdateFlag.SECONDARY_HIT)) {
            healthPercent = player.getHealthPercent();
            healthTick = tick;
        } else if (tick - healthTick >= HEALTH_BAR_TICKS || healthPercent == 0 && player.isAlive()) {
            // Without a bar nobody knows better than to expect a healthy player.
            healthPercent = 100;
        }
        Animation animation = player.pendingBlockData.getAnimation();
        if (animation != null && animation.getId() == CONSUME_ANIMATION) {
            consumeTick = tick;
        }
        held = player.getStatus().isImmobilized();
    }

    private int wornIn(int slot) {
        Item item = slot == Equipment.RING || slot == Equipment.AMMUNITION ? null : player.getEquipment().get(slot);
        return item == null ? -1 : item.getId();
    }

    /**
     * Returns whether clients show the gear and the prayer that the player has now. They do not in the tick in which it
     * changes them.
     */
    public boolean isCurrent() {
        if (overhead != player.getPrayerIcon()) {
            return false;
        }
        for (int slot = 0; slot < equipment.length; slot++) {
            if (equipment[slot] != wornIn(slot)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the id of the item worn in {@code slot}, or {@code -1}. That is always so for rings and ammunition.
     */
    public int getEquipment(int slot) {
        return equipment[slot];
    }

    /**
     * Returns the tick since which the player wears its weapon, or {@code -1}.
     */
    public long getWeaponTick() {
        return weaponTick;
    }

    /**
     * Returns the prayer over the head of the player.
     */
    public PrayerIcon getOverhead() {
        return overhead;
    }

    /**
     * Returns the tick since which the overhead prayer is shown, or {@code -1}.
     */
    public long getOverheadTick() {
        return overheadTick;
    }

    /**
     * Returns the health percent on the bar over the head of the player, or 100 while none is shown. It only moves when the
     * player is hit, so food eaten since is not in it.
     */
    public int getHealthPercent() {
        return healthPercent;
    }

    /**
     * Returns the tick of the last hit that moved the health bar, or {@code -1}.
     */
    public long getHealthTick() {
        return healthTick;
    }

    /**
     * Returns whether something holds the player in place, which others see by the spell that hit it.
     */
    public boolean isHeld() {
        return held;
    }

    /**
     * Returns the tick at which the player was last seen to eat or drink, or {@code -1}.
     */
    public long getConsumeTick() {
        return consumeTick;
    }
}

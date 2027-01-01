package io.luna.game.model.mob.combat.damage;

import io.luna.game.model.mob.Mob;
import io.luna.game.model.mob.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Records how much damage each player has dealt to a single {@link Mob}, to decide who killed it.
 * <p>
 * Only players are recorded, by username hash, so no other mob is kept alive by this record and a player who logs back
 * in keeps their progress towards the kill. Each hit counts up to the hitpoints the mob had left. The record is cleared
 * when the mob dies and whenever its hitpoints are back to full. A mob that fights on in another form can keep it with
 * {@link #copy()} and {@link #restore(Map)}.
 *
 * @author lare96
 */
public final class CombatDamageStack {

    /**
     * The mob this record belongs to.
     */
    private final Mob mob;

    /**
     * The damage dealt by each player, by username hash, in the order they first hit the mob. Created by the first
     * hit and dropped when cleared, so a mob that is not being attacked holds no record. Most mobs die to one player,
     * so it starts small.
     */
    private Map<Long, Integer> damageByPlayer;

    /**
     * Creates a new {@link CombatDamageStack}.
     *
     * @param mob The mob this record belongs to.
     */
    public CombatDamageStack(Mob mob) {
        this.mob = mob;
    }

    /**
     * Records {@code damage} if a player dealt it. Called before the damage is applied, so the killing hit counts.
     *
     * @param damage The hit about to be applied to the mob.
     */
    public void push(CombatDamage damage) {
        Mob attacker = damage.getAttacker();
        if (!(attacker instanceof Player) || attacker == mob) {
            return;
        }
        int amount = Math.min(damage.getRawAmount(), mob.getHealth());
        if (amount < 1) {
            return;
        }
        if (damageByPlayer == null) {
            damageByPlayer = new LinkedHashMap<>(4);
        }
        damageByPlayer.merge(attacker.asPlr().getUsernameHash(), amount, Integer::sum);
    }

    /**
     * Returns every online player who has damaged the mob.
     */
    public List<Player> getContributors() {
        if (damageByPlayer == null) {
            return List.of();
        }
        return damageByPlayer.keySet().stream()
                .flatMap(hash -> mob.getWorld().getPlayer(hash).stream())
                .collect(Collectors.toList());
    }

    /**
     * Returns the damage of every online player who has damaged the mob, in the order they first hit it.
     */
    public Map<Player, Integer> getDamageByPlayer() {
        Map<Player, Integer> damage = new LinkedHashMap<>();
        if (damageByPlayer != null) {
            damageByPlayer.forEach((hash, amount) ->
                    mob.getWorld().getPlayer(hash).ifPresent(player -> damage.put(player, amount)));
        }
        return damage;
    }

    /**
     * Returns the damage of all players together, also of those who are offline.
     */
    public int getTotalDamage() {
        return damageByPlayer == null ? 0 : damageByPlayer.values().stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * Clears every recorded player.
     */
    public void clear() {
        damageByPlayer = null;
    }

    /**
     * Returns a copy of the damage dealt by each player, by username hash, for {@link #restore(Map)}.
     */
    public Map<Long, Integer> copy() {
        return damageByPlayer == null ? Map.of() : new LinkedHashMap<>(damageByPlayer);
    }

    /**
     * Replaces the record with {@code damage}. A mob that changes its form in the middle of a fight uses this, because
     * the full hitpoints of the new form clear the record.
     *
     * @param damage The damage from {@link #copy()}.
     */
    public void restore(Map<Long, Integer> damage) {
        damageByPlayer = damage.isEmpty() ? null : new LinkedHashMap<>(damage);
    }

    /**
     * Returns the player who has dealt the most damage, if they are still online. On a tie, the player who hit the mob
     * first wins.
     *
     * @return The player, or {@code null} if no player has damaged the mob or that player is offline.
     */
    public Player getHighestDamage() {
        if (damageByPlayer == null) {
            return null;
        }
        long highest = 0;
        int highestDamage = 0;
        for (Map.Entry<Long, Integer> entry : damageByPlayer.entrySet()) {
            if (entry.getValue() > highestDamage) {
                highest = entry.getKey();
                highestDamage = entry.getValue();
            }
        }
        return highestDamage == 0 ? null : mob.getWorld().getPlayer(highest).orElse(null);
    }
}

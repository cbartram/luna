package engine.combat.prayer

import api.predef.*
import api.predef.ext.*
import engine.combat.status.StatusEffectType
import game.player.Sound
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PrayerIcon
import io.luna.game.model.mob.SkillRestorationAction
import java.util.Collections
import java.util.EnumSet

/**
 * A model representing the currently active set of [CombatPrayer] types for a single [player].
 *
 * This class is responsible for:
 * - Toggling prayers on/off (including mutual exclusion via [CombatPrayer.group]).
 * - Driving client state (varps, head icons, sounds/messages) for [Player]s.
 * - Adding the combined drain of active prayers to the drain counter each tick.
 *
 * @author lare96
 */
class CombatPrayerSet(private val player: Player) {

    /**
     * The active prayers, changed only through activation and deactivation so the drain action stays in sync.
     */
    private val activePrayers = EnumSet.noneOf(CombatPrayer::class.java)

    /**
     * An unmodifiable view of the currently active prayers.
     */
    val active: Set<CombatPrayer> = Collections.unmodifiableSet(activePrayers)

    /**
     * The world tick on which each prayer was last turned on, indexed by ordinal.
     */
    private val activatedAt = LongArray(CombatPrayer.VALUES.size)

    /**
     * Drain not yet taken as prayer points. Turning prayers off keeps it, only [resetDrain] clears it.
     */
    private var drainCounter = 0

    /**
     * Activates [prayer] and ensures any mutually-exclusive prayers in the same [CombatPrayer.group] are deactivated.
     *
     * This also:
     * - Checks level requirements and remaining prayer points.
     * - Updates the client via varps, plays sounds, and sets the head icon (if applicable).
     * - Starts the drain action ([CombatPrayerDrainAction]) if not already running.
     * - Restarts the affected shared recovery clock for rapid restore/heal.
     *
     * If [prayer] is already active, this method toggles it off (non-silently).
     * Requirements are checked before replacing prayers in the same group, so rejected upgrades preserve the active
     * prayer. The dragon scimitar status restricts protection prayers only.
     * A valid replacement becomes active before conflicting prayers are removed, so the drain action keeps running.
     */
    fun activate(prayer: CombatPrayer) {

        // The dragon scimitar blocks protection prayers only; other prayers remain available.
        if (StatusEffectType.DRAGON_SCIMITAR in player.status &&
            (prayer == CombatPrayer.PROTECT_FROM_MELEE || prayer == CombatPrayer.PROTECT_FROM_MISSILES ||
                    prayer == CombatPrayer.PROTECT_FROM_MAGIC)) {
            player.sendMessage("Your protection prayers have been disabled by a recent attack.")
            showRefused(prayer)
            return
        }

        // Prayer is already active, deactivate non-silently.
        if (active.contains(prayer)) {
            deactivate(prayer, false)
            return
        }
        // Send varbits, head icons, sounds, relevant messages.
        if (player.prayer.staticLevel < prayer.level) {
            player.playSound(Sound.PRAYER_OFF)
            player.sendMessage("Your Prayer level is not high enough to use this.")
            showRefused(prayer)
            return
        } else if (player.prayer.level == 0) {
            QuickPrayers.sendActiveVarp(player, prayer, 0)
            player.playSound(Sound.PRAYER_OFF)
            player.sendMessage("Use an altar to recharge your Prayer points.")
            return
        }
        // Keep the set nonempty during a group switch so deactivation cannot cancel the drain action.
        activePrayers.add(prayer)
        activatedAt[prayer.ordinal] = player.world.currentTick
        if (prayer.group != null) {
            for (otherPrayer in prayer.group.getPrayers()) {
                if (otherPrayer != prayer) {
                    deactivate(otherPrayer, true)
                }
            }
        }
        QuickPrayers.sendActiveVarp(player, prayer, 1)
        player.playSound(prayer.sound)
        if (prayer.icon != PrayerIcon.NONE) {
            player.prayerIcon = prayer.icon
        }

        // Start the shared drain action if needed.
        if (!player.actions.contains(CombatPrayerDrainAction::class)) {
            player.submitAction(CombatPrayerDrainAction(player))
        }

        restartRecovery(prayer)
    }

    /**
     * Sends [prayer]'s real state after a refused click, which the client has already flipped on its own.
     */
    private fun showRefused(prayer: CombatPrayer) {
        QuickPrayers.sendActiveVarp(player, prayer, if (isActive(prayer)) 1 else 0)
    }

    /**
     * Restarts only the recovery clock controlled by [prayer]. Active rapid prayers retain a clock even at full
     * stats, so later damage or drains join the existing cadence instead of starting a duplicate timer.
     */
    private fun restartRecovery(prayer: CombatPrayer) {
        if (prayer != CombatPrayer.RAPID_HEAL && prayer != CombatPrayer.RAPID_RESTORE) {
            return
        }
        var restoration = player.actions.first(SkillRestorationAction::class.java)
        if (restoration == null && isActive(prayer)) {
            restoration = SkillRestorationAction(player)
            player.submitAction(restoration)
        }
        restoration?.restartRecovery(prayer)
    }

    /**
     * Activates [prayer] if it is not already active.
     *
     * This is a safe activation helper for scripts and combat logic that want to ensure a prayer is enabled without
     * accidentally toggling it off. If [prayer] is already  active, this method does nothing.
     *
     * @param prayer The prayer to activate.
     */
    fun activateIfOff(prayer: CombatPrayer) {
        if (!active.contains(prayer)) {
            activate(prayer)
        }
    }

    /**
     * Deactivates [prayer].
     *
     * This also clears the prayer varp and (if applicable) removes the head icon. If [silent] is `false`, the standard
     * deactivation sound is played.
     * The affected rapid-prayer recovery clock restarts at the normal interval immediately.
     *
     * @param prayer The prayer to deactivate.
     * @param silent If `true`, no deactivation sound is played (useful for auto-deactivations within a group).
     * @return `true` if the prayer was active and was removed, otherwise `false`.
     */
    fun deactivate(prayer: CombatPrayer, silent: Boolean): Boolean {
        val removed = activePrayers.remove(prayer)
        if (removed) {
            restartRecovery(prayer)
            QuickPrayers.sendActiveVarp(player, prayer, 0)
            if (!silent) {
                player.playSound(Sound.CANCEL_PRAYER)
            }
            if (prayer.icon != PrayerIcon.NONE) {
                player.prayerIcon = PrayerIcon.NONE
            }
            if (activePrayers.isEmpty()) {
                player.actions.first(CombatPrayerDrainAction::class.java)?.interrupt()
            }
        }
        return removed
    }

    /**
     * Deactivates all prayers for this set.
     *
     * This also clears all prayer varps, the drain action, and any active head icon. The drain counter is kept.
     * Recovery clocks controlled by active rapid prayers restart at their normal intervals.
     */
    fun deactivateAll() {
        CombatPrayer.VALUES.forEach { QuickPrayers.sendActiveVarp(player, it, 0) }
        player.prayerIcon = PrayerIcon.NONE
        val rapidHeal = isActive(CombatPrayer.RAPID_HEAL)
        val rapidRestore = isActive(CombatPrayer.RAPID_RESTORE)
        activePrayers.clear()
        if (rapidHeal) restartRecovery(CombatPrayer.RAPID_HEAL)
        if (rapidRestore) restartRecovery(CombatPrayer.RAPID_RESTORE)
        player.actions.first(CombatPrayerDrainAction::class.java)?.interrupt()
    }

    /**
     * Returns `true` if [prayer] is currently active in this set.
     */
    fun isActive(prayer: CombatPrayer): Boolean = active.contains(prayer)

    /**
     * Adds one tick of drain to the drain counter and returns the whole prayer points to deduct.
     *
     * A prayer counts from the tick after it was turned on, so one that is turned off and on again within every tick
     * never drains. A point is taken each time the counter passes the resistance, which is read each time so that
     * equipment changes take effect at once.
     *
     * @return The number of prayer points consumed on this tick.
     */
    internal fun drain(): Int {
        val now = player.world.currentTick
        var effect = 0
        for (prayer in activePrayers) {
            if (activatedAt[prayer.ordinal] < now) {
                effect += prayer.drain
            }
        }
        drainCounter += effect
        // The resistance is never below its base, so the equipment is only read once the counter passes that.
        if (effect == 0 || drainCounter <= CombatPrayer.BASE_RESISTANCE) {
            return 0
        }
        val resistance = computeResistance()
        val points = (drainCounter - 1) / resistance
        drainCounter -= points * resistance
        return points
    }

    /**
     * Empties the drain counter, as a death does.
     */
    fun resetDrain() {
        drainCounter = 0
    }

    /**
     * Computes the prayer drain resistance from the player's current equipment bonus.
     */
    private fun computeResistance() = (CombatPrayer.BASE_RESISTANCE +
            CombatPrayer.PRAYER_BONUS_BOOST * player.equipment.getBonus(EquipmentBonus.PRAYER))
        .coerceAtLeast(CombatPrayer.BASE_RESISTANCE)
}

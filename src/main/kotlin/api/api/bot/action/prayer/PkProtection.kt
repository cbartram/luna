package api.bot.action.prayer

import api.bot.action.CombatLoadout
import api.bot.action.PkFightSkill
import api.bot.action.PkSkillTuning
import engine.combat.prayer.CombatPrayer
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import io.luna.game.model.mob.combat.CombatAttackHistory
import io.luna.game.model.mob.combat.Weapon
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * Chooses the protection prayer in a fight against a player.
 *
 * A bot that is good at it prays against the weapon its opponent holds, and others wait until something hit them. Both need
 * time to react, and both get it wrong now and then. They only know what a client has shown: a weapon counts from the tick
 * after it was drawn, and a hit from the tick after it landed.
 *
 * @param bot The praying bot.
 * @param skill Its skill in this fight.
 * @author cbartram
 */
class PkProtection(private val bot: Bot, private val skill: PkFightSkill) {

    private class Choice(val prayer: CombatPrayer?)

    private var opponent: Player? = null
    private var weapon = -1
    private var weaponSeen = 0L
    private var foresees = false
    private var hit: CombatAttackHistory? = null
    private var hitSeen = 0L
    private var threat: CombatDamageType? = null
    private var readyAt = 0L
    private var prayer: CombatPrayer? = null
    private val decision = skill.sticky<CombatDamageType, Choice>(Area.PRAYER)

    /**
     * Returns the protection prayer the bot wants now against [enemy], or `null` for none.
     */
    fun select(enemy: Player): CombatPrayer? {
        val now = bot.world.currentTick
        if (opponent !== enemy) start(enemy)
        look(enemy, now)
        val (type, seenAt) = evidence() ?: return prayer
        if (type != threat) {
            threat = type
            readyAt = seenAt + skill.reaction(Area.PRAYER)
        }
        if (now >= readyAt) prayer = decision.decide(type) { right -> Choice(if (right) against(type) else mistake(type)) }.prayer
        return prayer
    }

    private fun start(enemy: Player) {
        opponent = enemy
        weapon = NOT_SEEN
        // The attack that started the fight counts, and one from long ago does not.
        val last = bot.combat.lastAttackReceived
        hit = last
        hitSeen = if (last?.attacker === enemy && bot.world.currentTick - last.launchTick <= RECENT_TICKS) bot.world.currentTick else -1
        threat = null
        prayer = null
        decision.clear()
    }

    /**
     * Takes in what the client shows of [enemy], and when the bot first had a look at it.
     */
    private fun look(enemy: Player, now: Long) {
        val look = enemy.look
        val held = look.getEquipment(Equipment.WEAPON)
        if (held != weapon) {
            // A weapon drawn in the middle of a fight was on screen since its own tick, which the bot may have missed.
            weaponSeen = if (weapon == NOT_SEEN) now else look.weaponTick
            weapon = held
            foresees = skill.roll(PkSkillTuning.foresight(skill.level(Area.PRAYER)))
        }
        val last = bot.combat.lastAttackReceived
        if (last != null && last !== hit && last.attacker === enemy) {
            hit = last
            hitSeen = now
        }
    }

    /**
     * Returns the style that the bot expects, and the tick it learned of it.
     */
    private fun evidence(): Pair<CombatDamageType, Long>? {
        val struck = hit?.takeIf { hitSeen >= 0 }?.let { it.type to hitSeen }
        if (!foresees || struck != null && struck.second > weaponSeen) return struck
        return styleOf(weapon) to weaponSeen
    }

    /**
     * Returns a wrong answer to an attack of [type]: nothing at all, or a prayer against another style.
     */
    private fun mistake(type: CombatDamageType): CombatPrayer? =
        skill.pick(listOf(null, null) + CombatDamageType.entries.filter { it != type }.map(::against))

    companion object {
        private const val NOT_SEEN = -2
        private const val RECENT_TICKS = 10

        /**
         * Returns the prayer against [type].
         */
        fun against(type: CombatDamageType): CombatPrayer = when (type) {
            CombatDamageType.MELEE -> CombatPrayer.PROTECT_FROM_MELEE
            CombatDamageType.RANGED -> CombatPrayer.PROTECT_FROM_MISSILES
            CombatDamageType.MAGIC -> CombatPrayer.PROTECT_FROM_MAGIC
        }

        /**
         * Returns how somebody who holds [weapon] most likely attacks.
         */
        fun styleOf(weapon: Int): CombatDamageType = when (WeaponDefinition.ALL.get(weapon).orElse(null)?.type) {
            null -> CombatDamageType.MELEE
            Weapon.STAFF, Weapon.BLADED_STAFF -> CombatDamageType.MAGIC
            in Weapon.BOWS, in CombatLoadout.thrown, Weapon.BLOWPIPE -> CombatDamageType.RANGED
            else -> CombatDamageType.MELEE
        }
    }
}

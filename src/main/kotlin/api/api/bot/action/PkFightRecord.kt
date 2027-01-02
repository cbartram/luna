package api.bot.action

import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatAttackHistory
import engine.combat.prayer.CombatPrayer
import api.bot.action.prayer.PkProtection
import api.predef.prayer
import api.predef.weapon

/**
 * What a bot did in one fight against a player, for the log and for [PkFightStats].
 *
 * @param bot The fighting bot.
 * @param opponent The player it fights.
 * @author cbartram
 */
class PkFightRecord(private val bot: Bot, val opponent: Player) {

    /**
     * How a fight ended for the bot.
     */
    enum class Result { WON, LOST, LEFT, BROKEN_OFF }

    private var lastAttack: CombatAttackHistory? = bot.combat.lastAttackReceived
    private val before = lastAttack
    private val sentBefore = bot.combat.lastAttackSent
    private var energy = bot.combat.specialBar.energy

    /**
     * The attacks of the opponent that landed while the bot could have prayed against them, and those that it did pray against.
     */
    var attacks = 0
        private set
    var prayed = 0
        private set

    /**
     * The special attacks of the bot, and those of them at an opponent with a health bar of half or less.
     */
    var specials = 0
        private set
    var lowSpecials = 0
        private set

    /**
     * The special attacks that came right after another attack: a second one, or the granite maul after a hit.
     */
    var combos = 0
        private set

    /**
     * The spells that the bot cast to hold its opponent.
     */
    var holds = 0
    private var lastSpecial = -COMBO_TICKS - 1L

    /**
     * Whether the bot left the fight to get away.
     */
    var left = false

    private var won = false

    /**
     * Whether the two really fought.
     */
    val isFight: Boolean get() = lastAttack !== before || bot.combat.lastAttackSent.let { it !== sentBefore && it?.victim === opponent }

    /**
     * Takes in what happened since the last look, and returns whether the bot used a special attack.
     */
    fun observe(): Boolean {
        // The winner waits for the loot, and by then the loser may live again.
        if (!opponent.isAlive && bot.isAlive) won = true
        val attack = bot.combat.lastAttackReceived
        if (attack != null && attack !== lastAttack && attack.attacker === opponent) {
            lastAttack = attack
            val prayer = PkProtection.against(attack.type)
            if (bot.prayer.level > 0 && bot.prayer.staticLevel >= prayer.level) {
                attacks++
                if (bot.combat.prayers.isActive(prayer)) prayed++
            }
        }
        val before = energy
        energy = bot.combat.specialBar.energy
        if (energy >= before) return false
        specials++
        val now = bot.world.currentTick
        val instant = PkSpecial.of(bot.equipment.weapon?.id ?: -1)?.instant == true
        val followsHit = instant && bot.combat.lastAttackSent.let { it != null && it !== sentBefore && now - it.launchTick <= INSTANT_TICKS }
        if (now - lastSpecial <= COMBO_TICKS || followsHit) combos++
        lastSpecial = now
        if (opponent.look.healthPercent <= 50) lowSpecials++
        return true
    }

    private companion object {
        private const val COMBO_TICKS = 6L
        private const val INSTANT_TICKS = 3L
    }

    /**
     * Returns how the fight ended.
     */
    fun result(): Result = when {
        !bot.isAlive -> Result.LOST
        won -> Result.WON
        left -> Result.LEFT
        else -> Result.BROKEN_OFF
    }
}

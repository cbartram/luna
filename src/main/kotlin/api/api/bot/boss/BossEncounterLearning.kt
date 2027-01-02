package api.bot.boss

import api.attr.Attr
import api.attr.getValue
import api.bot.bank.BankFood
import api.bot.isRealBot
import api.predef.hitpoints
import game.combat.npcHooks.bryophyta.BryophytaFight
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack
import game.combat.npcHooks.obor.OborAttack
import game.combat.npcHooks.scurrius.Scurrius
import game.combat.npcHooks.venenatis.Spindel
import game.combat.npcHooks.venenatis.Venenatis
import game.combat.npcHooks.vetion.Calvarion
import game.combat.npcHooks.vetion.Vetion
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.game.model.mob.combat.damage.CombatDamage
import kotlin.math.ceil

/**
 * Bounded personal boss experience used only to decide whether an unsupported bot can finish its current opponent.
 * Delivered personal hits, including misses, teach offence; other participants' damage never contributes to it.
 * No live NPC, party or player reference is retained in the persisted four-entry memory.
 *
 * @author lare96
 */
object BossEncounterLearning {
    /**
     * Aggregates at most sixty-four attack samples before ageing older observations.
     * Weapon identity invalidates offence after a gear change without erasing incoming boss experience.
     *
     * @author lare96
     */
    class Memory {
        var weapon = -1
        var attacks = 0
        var damage = 0.0
        var attackTicks = 0.0
        var incomingAttacks = 0
        var incomingDamage = 0.0
        var incomingTicks = 0.0
        var largestIncomingHit = 0
    }

    /**
     * Fixed-size saved record, indexed only by the four supported destinations.
     *
     * @author lare96
     */
    class Progress {
        var memories = Array(BossTarget.entries.size) { Memory() }
    }

    private val Bot.bossExperience by Attr.obj { Progress() }.persist("boss_encounter_learning_v1")

    /**
     * Recognizes native boss families, including both Queen forms.
     */
    private fun target(id: Int): BossTarget? = when (id) {
        3340 -> BossTarget.MOLE
        50 -> BossTarget.KBD
        3200 -> BossTarget.CHAOS_ELEMENTAL
        1158, 1160, 3835, 3836 -> BossTarget.KALPHITE_QUEEN
        Scurrius.ID -> BossTarget.SCURRIUS
        CrazyArchaeologistAttack.CRAZY_ARCHAEOLOGIST -> BossTarget.CRAZY_ARCHAEOLOGIST
        ChaosFanaticAttack.CHAOS_FANATIC -> BossTarget.CHAOS_FANATIC
        OborAttack.OBOR -> BossTarget.OBOR
        Vetion.STATS.first, Vetion.STATS.second -> BossTarget.VETION
        Calvarion.STATS.first, Calvarion.STATS.second -> BossTarget.CALVARION
        ImportedNpcs.npc(11992) -> BossTarget.ARTIO
        ImportedNpcs.npc(6609) -> BossTarget.CALLISTO
        Spindel.ID -> BossTarget.SPINDEL
        Venenatis.ID -> BossTarget.VENENATIS
        BryophytaFight.BRYOPHYTA -> BossTarget.BRYOPHYTA
        else -> null
    }

    /**
     * Returns one bounded personal record, rejecting malformed saved array lengths by rebuilding the record.
     */
    internal fun memory(bot: Bot, target: BossTarget): Memory {
        val progress = bot.bossExperience
        // A save from before a boss was added has a shorter list, whose bosses keep their places.
        if (progress.memories.size != BossTarget.entries.size) {
            val saved = progress.memories
            progress.memories = Array(BossTarget.entries.size) { saved.getOrNull(it) ?: Memory() }
        }
        return progress.memories[target.ordinal]
    }

    /**
     * Records applied damage after health capping. Splashes and physical misses count as spent attack time.
     * Effect-only markers do not train offensive damage. Source delay is bounded to one through twenty ticks.
     */
    @JvmStatic fun record(damage: CombatDamage, attackDelay: Int) {
        if (damage.rawAmount < 0) return
        val delay = attackDelay.coerceIn(1, 20).toDouble()
        val attacker = damage.attacker
        val victim = damage.victim
        if (attacker.isRealBot() && victim is Npc) {
            val boss = target(victim.id) ?: return
            val memory = memory(attacker, boss)
            val weapon = attacker.equipment[Equipment.WEAPON]?.id ?: -1
            if (memory.weapon != weapon) {
                memory.weapon = weapon
                memory.attacks = 0
                memory.damage = 0.0
                memory.attackTicks = 0.0
            }
            if (memory.attacks >= 64) {
                memory.attacks /= 2
                memory.damage /= 2
                memory.attackTicks /= 2
            }
            memory.attacks++
            memory.damage += damage.rawAmount.coerceIn(0, 255)
            memory.attackTicks += delay
        } else if (attacker is Npc && victim.isRealBot()) {
            val boss = target(attacker.id) ?: return
            val memory = memory(victim, boss)
            if (memory.incomingAttacks >= 64) {
                memory.incomingAttacks /= 2
                memory.incomingDamage /= 2
                memory.incomingTicks /= 2
            }
            memory.incomingAttacks++
            memory.incomingDamage += damage.rawAmount.coerceIn(0, 255)
            memory.incomingTicks += delay
            memory.largestIncomingHit = maxOf(memory.largestIncomingHit, damage.rawAmount.coerceIn(0, 255))
        }
    }

    /**
     * Forecasts only one remaining life, with a reserve for another hit and time lost to eating.
     * An unsupported first-form Queen is never treated as an almost-completed two-form encounter.
     * Native incoming damage floors prevent earlier tanking by companions from implying future safety.
     */
    @JvmStatic fun canFinish(bot: Bot, target: BossTarget, npc: Npc): Boolean {
        if (this.target(npc.id) != target || !npc.isAlive || npc.health <= 0 || !bot.isAlive) return false
        if (target == BossTarget.KALPHITE_QUEEN && npc.id in setOf(1158, 3835)) return false
        if (npc.id == Vetion.STATS.first || npc.id == Calvarion.STATS.first) return false
        val memory = memory(bot, target)
        if (memory.attacks < 3 || memory.weapon != (bot.equipment[Equipment.WEAPON]?.id ?: -1) ||
            !memory.damage.isFinite() || memory.damage <= 0 || !memory.attackTicks.isFinite() || memory.attackTicks <= 0)
            return false
        val maximum = maxOf(memory.largestIncomingHit, when (target) {
            BossTarget.MOLE -> 21
            BossTarget.KBD -> 25
            BossTarget.CHAOS_ELEMENTAL -> 28
            BossTarget.KALPHITE_QUEEN -> 31
            BossTarget.SCURRIUS -> Scurrius.BRICK_DAMAGE.last
            BossTarget.CRAZY_ARCHAEOLOGIST -> CrazyArchaeologistAttack.RAIN_MAX_HIT
            BossTarget.CHAOS_FANATIC -> ChaosFanaticAttack.EXPLOSION_MAX_HIT
            BossTarget.OBOR -> OborAttack.STAMP_MAX_HIT
            BossTarget.CALVARION -> 26
            BossTarget.ARTIO, BossTarget.CALLISTO -> 50
            BossTarget.SPINDEL -> 37
            BossTarget.VENENATIS -> 42
            BossTarget.VETION -> Vetion.STATS.enraged.bash
            BossTarget.BRYOPHYTA -> 16
        })
        val poison = bot.status.needsAntiPoison()
        val reserve = maxOf(maximum + if (poison) 10 else 4, bot.hitpoints.staticLevel / 5)
        if (bot.health <= reserve || poison && bot.health <= maximum * 2) return false
        val nativeDelay = if (target == BossTarget.KBD) 5.0 else 4.0
        val observedRate = if (memory.incomingTicks.isFinite() && memory.incomingTicks > 0 &&
            memory.incomingDamage.isFinite()) memory.incomingDamage / memory.incomingTicks else 0.0
        val incomingRate = maxOf(maximum / (2 * nativeDelay), observedRate) + if (poison) 0.5 else 0.0
        val confidence = bot.personality.confidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val intelligence = bot.personality.intelligence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.5
        val margin = 1.1 + (1.0 - confidence) * 0.5 + intelligence * 0.25
        val ticks = ceil(npc.health / (memory.damage / memory.attackTicks) * margin)
        if (!ticks.isFinite() || ticks > 2000) return false
        var availableHealth = bot.health.toDouble() - reserve
        if (availableHealth >= incomingRate * ticks) return true
        val foodPolicy = BossFood.policy(target, true)
        val food = bot.inventory.filterNotNull().mapNotNull { item ->
            BankFood.portion(item.id)?.takeIf { it.biteHealing >= foodPolicy.minimumBiteHealing }?.let {
                Triple(it, item.amount.coerceIn(0, 28), maxOf(4, it.delay))
            }
        }.sortedByDescending { it.first.biteHealing }
        var physicalItems = 0
        var eatingTicks = 0
        for ((portion, count, delay) in food) repeat(minOf(count, 28 - physicalItems)) {
            physicalItems++
            repeat(portion.remainingBites.coerceIn(0, 4)) {
                eatingTicks += delay
                availableHealth += minOf(portion.biteHealing, bot.hitpoints.staticLevel)
                // Each remaining bite costs its own food action and delayed outgoing attack.
                if (availableHealth >= incomingRate * (ticks + eatingTicks)) return true
            }
        }
        return false
    }
}

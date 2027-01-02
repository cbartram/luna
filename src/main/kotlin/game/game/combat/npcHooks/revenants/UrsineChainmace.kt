package game.combat.npcHooks.revenants

import api.predef.*
import api.predef.ext.*
import engine.combat.status.BasicStatusEffect
import engine.combat.status.StatusEffectType
import io.luna.game.model.EntityState
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.util.parser.impl.ImportedNpcs
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * The ursine chainmace, which is Viggora's chainmace with the claws of Callisto on it. Smiths and Andros Mai
 * put the two together, see [UPGRADE].
 *
 * It works like the other [RevenantWeapons]. Its special attack, Bear Down, leaves a wound that bleeds and stops its
 * target from running.
 *
 * @author cbartram
 */
object UrsineChainmace {

    const val CLAWS = 8170
    const val VIGGORAS_CHAINMACE = 8121
    const val UNCHARGED = 8181
    const val CHARGED = 8183

    /**
     * The Old School number of Andros Mai.
     */
    const val ANDROS_MAI = 10388

    /**
     * How the chainmace is put together and comes apart.
     */
    val UPGRADE = RevenantWeaponUpgrade(part = CLAWS, weapon = VIGGORAS_CHAINMACE, upgraded = UNCHARGED,
                                        skill = SKILL_SMITHING, smith = ANDROS_MAI, smithName = "Andros Mai",
                                        partName = "the claws of Callisto", weaponName = "Viggora's chainmace",
                                        shortName = "chainmace")

    /**
     * Percentage of a full special bar that Bear Down takes.
     */
    const val ENERGY_COST = 50

    /**
     * The accuracy of Bear Down, in percent of an ordinary attack.
     */
    const val BEAR_DOWN_PERCENT = 200

    /**
     * The wound takes [BLEED_DAMAGE] hitpoints every [BLEED_TICKS] ticks, [BLEED_HITS] times.
     */
    const val BLEED_DAMAGE = 4
    const val BLEED_HITS = 5
    const val BLEED_TICKS = 2

    /**
     * For how many ticks the target can't run.
     */
    const val SLOW_TICKS = 6

    /**
     * How many levels of Agility the target loses.
     */
    const val AGILITY_DRAIN = 20

    /**
     * The newest wound of everybody who bleeds. A new one takes the place of the old one.
     */
    private val wounds = WeakHashMap<Mob, WeakReference<Bleeding>>()

    // The numbers of the newer graphics and animations, which are looked up at the first attack.
    private val swing by lazy { ImportedNpcs.animation(9963) }
    private val swingGraphic by lazy { ImportedNpcs.graphic(2341) }
    private val woundGraphic by lazy { ImportedNpcs.graphic(2342) }

    /**
     * Whether the next attack of [plr] with the chainmace is Bear Down.
     */
    fun isBearingDown(plr: Player): Boolean =
        plr.equipment.weapon?.id == CHARGED && plr.combat.specialBar.let { it.isActivated || it.isForced }

    /**
     * Returns the special attack of [plr] on [victim].
     */
    fun bearDown(plr: Player, victim: Mob): CombatAttack<Player> = BearDownAttack(plr, victim)

    /**
     * Lets [victim] bleed from a hit of [attacker], stops it from running and weakens its Agility.
     */
    fun wound(attacker: Player, victim: Mob) {
        victim.status.add(BasicStatusEffect(victim, StatusEffectType.SLOWED, SLOW_TICKS.ticks, refreshable = true))
        if (victim is Player) victim.agility.adjustLevel(-AGILITY_DRAIN)
        val wound = Bleeding(attacker, victim)
        val life = (victim as? Npc)?.spawnCount
        var hits = 0
        wounds[victim] = WeakReference(wound)
        victim.world.schedule(BLEED_TICKS) { task ->
            if (wounds[victim]?.get() !== wound) {
                task.cancel()
            } else if (!victim.isAlive || victim.state != EntityState.ACTIVE || (victim as? Npc)?.spawnCount != life) {
                wounds.remove(victim)
                task.cancel()
            } else {
                victim.submitAction(CombatDamageAction(wound.calculateDamage(victim), wound, true))
                if (++hits == BLEED_HITS) {
                    wounds.remove(victim)
                    task.cancel()
                }
            }
        }
    }

    /**
     * The source of the damage of a wound. It counts for the loot, but draws nobody into a fight that they walk away from.
     */
    private class Bleeding(attacker: Player, victim: Mob) :
        CombatAttack<Player>(attacker, victim, InteractionPolicy.STANDARD_SIZE, BLEED_TICKS) {

        public override fun calculateDamage(other: Mob): CombatDamage =
            CombatDamageRequest.builder(attacker, other, CombatDamageType.MELEE)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(0)
                .setFlatBonusDamage(BLEED_DAMAGE)
                .ignoreProtectionPrayers()
                .build().resolve()

        override fun attack() = Unit

        override fun suppressesCombatEngagement(damage: CombatDamage) = true
    }

    /**
     * Bear Down. It takes a charge like an ordinary attack, also when it misses, and is rolled against the defence of its
     * target against slashes.
     */
    private class BearDownAttack(attacker: Player, victim: Mob) :
        PlayerMeleeCombatAttack(attacker, victim, swing, attacker.combat.weapon.range, attacker.combat.weapon.speed) {

        override fun calculateDamage(other: Mob): CombatDamage =
            RevenantWeapons.request(attacker, other, CombatDamageType.MELEE, BEAR_DOWN_PERCENT,
                                    EquipmentBonus.SLASH_DEFENCE).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!attacker.combat.specialBar.checkEnergy(ENERGY_COST) || !RevenantWeapons.useEther(attacker)) return null
            val launched = super.onAttack(damage) ?: return null
            attacker.combat.specialBar.drain(ENERGY_COST, true)
            attacker.graphic(Graphic(swingGraphic))
            return launched
        }

        override fun onDamageApplied(damage: CombatDamage) {
            super.onDamageApplied(damage)
            if (!damage.isAccurate) return
            victim.graphic(Graphic(woundGraphic))
            wound(attacker, victim)
        }
    }
}

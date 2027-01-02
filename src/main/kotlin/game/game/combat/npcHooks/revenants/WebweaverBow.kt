package game.combat.npcHooks.revenants

import api.predef.*
import engine.combat.status.hooks.PoisonStatusEffect
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.RandomUtils
import io.luna.util.Rational
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The webweaver bow, which is Craw's bow with the fangs of Venenatis on it. Fletchers and Derse Venator put the two
 * together, see [UPGRADE].
 *
 * It works like the other [RevenantWeapons]. Its special attack, Swarm, hits four times.
 *
 * @author cbartram
 */
object WebweaverBow {

    const val FANGS = 8172
    const val CRAWS_BOW = 8118
    const val UNCHARGED = 8178
    const val CHARGED = 8180

    /**
     * The Old School number of Derse Venator.
     */
    const val DERSE_VENATOR = 10387

    /**
     * How the bow is put together and comes apart.
     */
    val UPGRADE = RevenantWeaponUpgrade(part = FANGS, weapon = CRAWS_BOW, upgraded = UNCHARGED,
                                        skill = SKILL_FLETCHING, smith = DERSE_VENATOR, smithName = "Derse Venator",
                                        partName = "the fangs of Venenatis", weaponName = "Craw's bow",
                                        shortName = "bow")

    /**
     * Percentage of a full special bar that Swarm takes.
     */
    const val ENERGY_COST = 50

    /**
     * How often Swarm hits. Each hit rolls its own accuracy and damage.
     */
    const val SWARM_HITS = 4

    /**
     * The accuracy of each hit of Swarm, in percent of an ordinary shot.
     */
    const val SWARM_ACCURACY = 200

    /**
     * The most that a hit of Swarm deals, in percent of the highest hit of an ordinary shot.
     */
    const val SWARM_HIT_PERCENT = 40

    /**
     * The damage that the poison of Swarm starts with.
     */
    const val POISON_DAMAGE = 4

    private val POISON_CHANCE = Rational(1, 8)

    /**
     * The most that one hit of Swarm deals for somebody whose ordinary shots hit up to [maxHit].
     */
    fun swarmMaxHit(maxHit: Int): Int = (maxHit * SWARM_HIT_PERCENT + 99) / 100

    /**
     * Whether the next attack of [plr] with the bow is Swarm.
     */
    fun isSwarming(plr: Player): Boolean =
        plr.equipment.weapon?.id == CHARGED && plr.combat.specialBar.let { it.isActivated || it.isForced }

    /**
     * Returns the special attack of [plr] on [victim].
     */
    fun swarm(plr: Player, victim: Mob): CombatAttack<Player> = SwarmAttack(plr, victim)

    // The numbers of the newer graphics and animations, which are looked up at the first attack.
    private val launch by lazy { ImportedNpcs.graphic(2354) }
    private val impact by lazy { ImportedNpcs.graphic(2355) }
    private val draw by lazy { ImportedNpcs.animation(9964) }

    /**
     * Swarm. It takes the ether of one attack, also when it misses.
     */
    private class SwarmAttack(attacker: Player, victim: Mob) : RevenantWeapons.BowAttack(attacker, victim) {

        /**
         * The hits behind the first one.
         */
        private var others: List<CombatDamage> = emptyList()

        override fun calculateDamage(other: Mob): CombatDamage {
            val usual = attacker.combat.getDefaultMaxHit(CombatDamageType.RANGED)
            val maxHit = if (RevenantWeapons.hasBonus(other)) usual + usual * RevenantWeapons.BONUS_PERCENT / 100 else usual
            return RevenantWeapons.request(attacker, other, CombatDamageType.RANGED, SWARM_ACCURACY)
                .setPercentBonusStrength(0.0)
                .setBaseMaxHit(swarmMaxHit(maxHit))
                .build().resolve()
        }

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!attacker.combat.specialBar.checkEnergy(ENERGY_COST)) return null
            val first = super.onAttack(damage) ?: return null
            attacker.combat.specialBar.drain(ENERGY_COST, true)
            others = List(SWARM_HITS - 1) { calculateDamage(victim) }
            // The arrows leave upwards and come down on the target, so nothing flies across.
            setEffects(Graphic(launch, 0, 0), null, Graphic(impact, 0, 0))
            return first
        }

        override fun attack() {
            super.attack()
            attacker.animation(Animation(draw, AnimationPriority.HIGH))
            // The first hit lands as that of any shot does, and one of the others in each tick after it.
            others.forEachIndexed { index, damage ->
                val hit = awardLaunchExperience(damage)
                victim.combat.impacts.schedule(ammoLandingDelay + 2 + index, {
                    victim.submitAction(CombatDamageAction(hit, this, true))
                }, {})
            }
        }

        override fun onDamageApplied(damage: CombatDamage) {
            super.onDamageApplied(damage)
            // One showing of the impact has the arrows of all four hits.
            setEffects(null, null, null)
            if (damage.isAccurate && damage.rawAmount > 0 && RandomUtils.roll(POISON_CHANCE)) {
                victim.status.add(PoisonStatusEffect(victim, PoisonStatusEffect.severityOf(POISON_DAMAGE)))
            }
        }
    }
}

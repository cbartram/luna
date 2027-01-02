package game.combat.npcHooks.revenants

import api.predef.*
import io.luna.game.model.LocalProjectile
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The accursed sceptre, which is Thammaron's sceptre with the skull of Vet'ion on it. Crafters and Phabelle Bile put the
 * two together, see [UPGRADE].
 *
 * It works like the other [RevenantWeapons]. Its special attack, Condemn, also drains Defence and Magic.
 *
 * @author cbartram
 */
object AccursedSceptre {

    const val SKULL = 8155
    const val THAMMARONS_SCEPTRE = 8124
    const val UNCHARGED = 8157
    const val CHARGED = 8159

    /**
     * The Old School number of Phabelle Bile.
     */
    const val PHABELLE_BILE = 10386

    /**
     * Percentage of a full special bar that Condemn takes.
     */
    const val ENERGY_COST = 50

    /**
     * The accuracy and the highest hit of Condemn, in percent of an ordinary attack.
     */
    const val CONDEMN_PERCENT = 150

    /**
     * How far Condemn takes Defence and Magic below their full level, in percent.
     */
    const val DRAIN_PERCENT = 15

    /**
     * The highest hit of the sceptre's own spell for somebody with [magic], without the bonus in the Wilderness.
     */
    fun maxHit(magic: Int): Int = (magic / 3 - 6).coerceAtLeast(1)

    /**
     * The highest hit of Condemn for somebody with [magic], without the bonus in the Wilderness.
     */
    fun condemnMaxHit(magic: Int): Int = maxHit(magic) * CONDEMN_PERCENT / 100

    /**
     * Whether the next attack of [plr] with the sceptre is Condemn.
     */
    fun isCondemning(plr: Player): Boolean =
        plr.equipment.weapon?.id == CHARGED && plr.combat.specialBar.let { it.isActivated || it.isForced }

    /**
     * Returns an ordinary attack of [plr] on [victim], which throws a skull.
     */
    fun attack(plr: Player, victim: Mob): CombatAttack<Player> = SkullAttack(plr, victim)

    /**
     * Returns the special attack of [plr] on [victim].
     */
    fun condemn(plr: Player, victim: Mob): CombatAttack<Player> = CondemnAttack(plr, victim)

    /**
     * Takes Defence and Magic of [victim] down to [DRAIN_PERCENT] percent below their full level. A level that is there
     * already stays as it is, so that the special attack never adds up.
     */
    fun drain(victim: Mob) {
        for (skill in listOf(victim.defence, victim.magic)) skill.weaken(skill.staticLevel * DRAIN_PERCENT / 100)
    }

    /**
     * How the sceptre is put together and comes apart.
     */
    val UPGRADE = RevenantWeaponUpgrade(part = SKULL, weapon = THAMMARONS_SCEPTRE, upgraded = UNCHARGED,
                                        skill = SKILL_CRAFTING, smith = PHABELLE_BILE, smithName = "Phabelle Bile",
                                        partName = "the skull of Vet'ion", weaponName = "Thammaron's sceptre",
                                        shortName = "sceptre")

    // The numbers of the newer graphics and animations, which are looked up at the first attack.
    private val skull by lazy { ImportedNpcs.graphic(2337) }
    private val skullAbove by lazy { ImportedNpcs.graphic(2338) }
    private val burningSkull by lazy { ImportedNpcs.graphic(2339) }
    private val condemnCast by lazy { ImportedNpcs.animation(9961) }

    private val fireWave get() = CombatSpell.FIRE_WAVE.def

    /**
     * The flight of the graphic [id] from [source] to [target], as fast as that of other spells.
     */
    private fun flight(source: Mob, target: Mob, id: Int): LocalProjectile {
        val distance = source.position.computeLongestDistance(target.position)
        return LocalProjectile.followEntity(source.context)
            .setSourceEntity(source)
            .setTargetEntity(target)
            .setId(id)
            .setTiming(51, 46 + distance * 10)
            .setLaunchOffset(64)
            .setStartHeight(43)
            .setEndHeight(31)
            .setInitialSlope(16)
            .build()
    }

    /**
     * The spell of the sceptre, which throws a skull and ends in flames.
     */
    private class SkullAttack(attacker: Player, victim: Mob) :
        RevenantWeapons.SceptreAttack(attacker, victim, fireWave.castAnimation, null,
                                      { source, target -> flight(source, target, skull) },
                                      CombatSpell.FLAMES_OF_ZAMORAK.def.endGraphic) {

        override fun maxHit() = maxHit(attacker.magic.level)
    }

    /**
     * Condemn. It takes a charge like an ordinary attack, also when it misses.
     */
    private class CondemnAttack(attacker: Player, victim: Mob) :
        RevenantWeapons.SceptreAttack(attacker, victim, Animation(condemnCast), Graphic(skullAbove, 100, 0),
                                      { source, target -> flight(source, target, burningSkull) }, fireWave.endGraphic) {

        override val accuracy get() = CONDEMN_PERCENT

        override fun maxHit() = condemnMaxHit(attacker.magic.level)

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (!attacker.combat.specialBar.checkEnergy(ENERGY_COST)) return null
            val launched = super.onAttack(damage) ?: return null
            attacker.combat.specialBar.drain(ENERGY_COST, true)
            return launched
        }

        override fun onDamageApplied(damage: CombatDamage) {
            super.onDamageApplied(damage)
            if (damage.isAccurate) drain(victim)
        }
    }
}

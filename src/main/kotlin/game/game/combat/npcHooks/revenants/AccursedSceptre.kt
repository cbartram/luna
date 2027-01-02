package game.combat.npcHooks.revenants

import api.predef.*
import io.luna.game.model.LocalProjectile
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The accursed sceptre, which is Thammaron's sceptre with the skull of Vet'ion on it. Whoever has [LEVEL] Crafting puts
 * the two together, and Phabelle Bile in Ferox Enclave does it for [FEE] coins. It comes apart again as long as it holds
 * no ether.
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

    const val LEVEL = 85
    const val FEE = 500_000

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

    private const val COINS = 995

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
     * Puts the skull on Thammaron's sceptre in the inventory of [plr], who needs the Crafting level for it.
     */
    fun combine(plr: Player) {
        if (plr.crafting.level < LEVEL) {
            plr.sendMessage("You need a Crafting level of $LEVEL to put the skull on the sceptre.")
            plr.sendMessage("Phabelle Bile in Ferox Enclave does it for ${numF(FEE)} coins.")
            return
        }
        if (join(plr)) plr.sendMessage("You put the skull of Vet'ion on the sceptre.")
    }

    /**
     * Lets the person [npc] offer [plr] to put the skull on the sceptre.
     */
    fun askPhabelle(plr: Player, npc: Int) {
        if (!hasParts(plr)) {
            plr.newDialogue()
                .npc(npc, "Bring me the skull of Vet'ion and Thammaron's", "sceptre without ether, and I can join them.")
                .open()
            return
        }
        plr.newDialogue()
            .npc(npc, "I can put that skull on your sceptre.", "It costs ${numF(FEE)} coins.")
            .options("Pay ${numF(FEE)} coins.", { payPhabelle(it) },
                     "No, thank you.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Takes the fee from [plr] and puts the skull on the sceptre, whatever their Crafting level.
     */
    fun payPhabelle(plr: Player) {
        plr.overlays.closeWindows()
        if (!hasParts(plr)) return
        val fee = Item(COINS, FEE)
        if (!plr.inventory.contains(fee)) {
            plr.sendMessage("You need ${numF(FEE)} coins for that.")
            return
        }
        plr.inventory.remove(fee)
        join(plr)
        plr.sendMessage("Phabelle Bile puts the skull of Vet'ion on the sceptre.")
    }

    /**
     * Takes the sceptre in slot [index] of the inventory of [plr] apart again.
     */
    fun dismantle(plr: Player, index: Int) {
        val inventory = plr.inventory
        if (inventory[index]?.id != UNCHARGED) return
        if (inventory.computeRemainingSize() < 1) {
            plr.sendMessage("You need a free inventory space to take the sceptre apart.")
            return
        }
        inventory[index] = Item(THAMMARONS_SCEPTRE)
        inventory.add(Item(SKULL))
        plr.sendMessage("You take the skull of Vet'ion off the sceptre.")
    }

    private fun hasParts(plr: Player): Boolean =
        plr.inventory.contains(SKULL) && plr.inventory.contains(THAMMARONS_SCEPTRE)

    private fun join(plr: Player): Boolean {
        if (!hasParts(plr)) return false
        plr.inventory.remove(Item(SKULL))
        plr.inventory.remove(Item(THAMMARONS_SCEPTRE))
        plr.inventory.add(Item(UNCHARGED))
        return true
    }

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

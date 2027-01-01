package game.combat.npcHooks

import api.item.charge.ChargedWeapons
import api.predef.*
import game.item.degradable.DegradableEquipmentHandler
import game.item.degradable.DegradableEquipmentHandler.charges
import game.item.degradable.DegradableItemType
import io.luna.game.model.LocalProjectile
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.DynamicItem
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMagicCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The weapons that the cave krakens drop: the trident of the seas, which casts a spell of its own from the runes inside
 * it, and the kraken tentacle, which makes an abyssal whip stronger until it has worn the whip away.
 *
 * @author cbartram
 */
object KrakenWeapons {

    const val UNCHARGED_TRIDENT = 8128
    const val TRIDENT = 8130
    const val KRAKEN_TENTACLE = 8131
    const val ABYSSAL_TENTACLE = 8133
    const val ABYSSAL_WHIP = 4151

    /**
     * How many attacks a whip lasts below a tentacle.
     */
    const val TENTACLE_ATTACKS = 10_000

    /**
     * How strong the poison of the tentacle is, which starts with 4 damage.
     */
    const val POISON_SEVERITY = 20

    private const val BROKEN_GARGOYLE = 1611
    private const val TRIDENT_SPEED = 4
    private const val TRIDENT_RANGE = 7

    /**
     * How many attacks before the end a warning comes.
     */
    private const val WARNING = 100

    /**
     * Whether the cache has the weapons.
     */
    fun inCache(): Boolean = ItemDefinition.ALL.get(TRIDENT).filter { it.name == "Trident of the Seas" }.isPresent

    /**
     * The highest hit of the trident with a Magic level of [level].
     */
    fun tridentMaxHit(level: Int): Int = (level / 3 - 5).coerceAtLeast(1)

    /**
     * Whether [plr] attacks with the spell of a charged trident, rather than with a spell of their own.
     */
    fun castsTrident(plr: Player): Boolean =
        plr.equipment.weapon?.id == TRIDENT && !plr.combat.magic.isCasting

    /**
     * Whether [plr] makes an ordinary attack with an abyssal tentacle, rather than its special attack or a spell.
     */
    fun wieldsTentacle(plr: Player): Boolean =
        plr.equipment.weapon?.id == ABYSSAL_TENTACLE && !plr.combat.magic.isCasting &&
            !plr.combat.specialBar.isActivated && !plr.combat.specialBar.isForced

    /**
     * Whether [victim] is a gargoyle that only waits for the rock hammer.
     */
    fun isBroken(victim: Mob): Boolean = victim is Npc && victim.id == BROKEN_GARGOYLE

    /**
     * Why [plr] can't attack [victim] with the trident, or `null` if they can.
     */
    fun tridentRefusal(plr: Player, victim: Mob): String? = when {
        !castsTrident(plr) -> null
        victim is Player -> "The power of the trident can't be used against other players."
        ChargedWeapons.chargesLeft(plr.equipment.weapon) == 0 ->
            "Your trident needs more runes and coins before it can attack."
        else -> null
    }

    /**
     * The attack of [plr] on [victim] with the trident.
     */
    fun trident(plr: Player, victim: Mob): CombatAttack<Player> = TridentAttack(plr, victim, CombatSpell.WATER_WAVE)

    /**
     * The attack of [plr] on [victim] with the abyssal tentacle.
     */
    fun tentacle(plr: Player, victim: Mob): CombatAttack<Player> = TentacleAttack(plr, victim)

    /**
     * Wears the whip below the tentacle that [plr] wields by one attack. After the last one only the tentacle is left.
     */
    fun wear(plr: Player) {
        if (plr.equipment.weapon !is DynamicItem) {
            plr.equipment[Equipment.WEAPON] = DynamicItem(ABYSSAL_TENTACLE).also { it.charges = TENTACLE_ATTACKS }
        }
        val worn = DegradableEquipmentHandler.degrade(
            plr, Equipment.WEAPON, TENTACLE_ATTACKS,
            { it == DegradableItemType.ABYSSAL_TENTACLE }, { --it.charges <= 0 },
            { "Your abyssal whip has worn away, and only the kraken tentacle is left." })
        if (!worn && attacksLeft(plr.equipment.weapon) == WARNING) {
            plr.sendMessage("Your abyssal tentacle has $WARNING attacks left before the whip wears away.")
        }
    }

    /**
     * How many attacks are left in the abyssal tentacle [item].
     */
    fun attacksLeft(item: Item?): Int = (item as? DynamicItem)?.charges ?: TENTACLE_ATTACKS

    /**
     * Tells [plr] how long the abyssal tentacle in slot [index] lasts.
     */
    fun check(plr: Player, index: Int) {
        val item = plr.inventory[index] ?: return
        plr.sendMessage("Your abyssal tentacle has ${numF(attacksLeft(item))} attacks left before the whip wears away.")
    }

    /**
     * Asks [plr] whether a kraken tentacle should grow on their abyssal whip.
     */
    fun askCombine(plr: Player) {
        plr.newDialogue()
            .text("The tentacle will wear the whip away after ${numF(TENTACLE_ATTACKS)} attacks.",
                  "You can't get the whip back. Do you want to combine them?")
            .options("Combine them.", { combine(it) },
                     "Keep them apart.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Makes an abyssal tentacle of the whip and the tentacle in the inventory of [plr].
     */
    private fun combine(plr: Player) {
        plr.overlays.closeWindows()
        val inventory = plr.inventory
        if (!inventory.contains(ABYSSAL_WHIP) || !inventory.contains(KRAKEN_TENTACLE)) return
        inventory.remove(Item(ABYSSAL_WHIP))
        inventory.remove(Item(KRAKEN_TENTACLE))
        inventory.add(Item(ABYSSAL_TENTACLE))
        plr.sendMessage("The tentacle grows around the whip.")
    }

    /**
     * Asks [plr] whether to dissolve the abyssal tentacle in slot [index].
     *
     * @return `false` if there is another item in the slot.
     */
    fun askDissolve(plr: Player, index: Int): Boolean {
        val item = plr.inventory[index]
        if (item?.id != ABYSSAL_TENTACLE) return false
        plr.newDialogue()
            .text("Dissolving the abyssal tentacle destroys the whip for good.", "You only get the kraken tentacle back.")
            .options("Dissolve it.", { dissolve(it, item, index) },
                     "Keep it.", { it.overlays.closeWindows() })
            .open()
        return true
    }

    private fun dissolve(plr: Player, item: Item, index: Int) {
        plr.overlays.closeWindows()
        if (plr.inventory[index] !== item) return
        plr.inventory[index] = Item(KRAKEN_TENTACLE)
        plr.sendMessage("The whip dissolves, and you keep the kraken tentacle.")
    }

    private class TentacleAttack(attacker: Player, victim: Mob) :
        PlayerMeleeCombatAttack(attacker, victim, attacker.combat.styleDef) {

        override fun onAttack(damage: CombatDamage): CombatDamage? = super.onAttack(damage).also { wear(attacker) }
    }

    /**
     * The spell of the trident, which has the sounds and the cast of [look].
     */
    private class TridentAttack(attacker: Player, victim: Mob, private val look: CombatSpell) :
        PlayerMagicCombatAttack(attacker, victim, look.def.castAnimation, Graphic(CAST, 100, 0),
                                { source, target -> wave(source, target) },
                                Graphic(HIT, 100, 0), look.def.endSound, null, TRIDENT_SPEED, TRIDENT_RANGE) {

        override fun usesProjectileTiming() = true

        override fun calculateDamage(other: Mob): CombatDamage =
            CombatDamageRequest.builder(attacker, other, CombatDamageType.MAGIC)
                .setBaseMaxHit(tridentMaxHit(attacker.magic.level)).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (ChargedWeapons.use(attacker) == null) return null
            look.def.startSound?.let { attacker.playSound(it) }
            when (ChargedWeapons.chargesLeft(attacker.equipment.weapon)) {
                0 -> attacker.sendMessage("Your trident has run out of charges.")
                WARNING -> attacker.sendMessage("Your trident has $WARNING charges left.")
            }
            return damage
        }
    }

    private val CAST = ImportedNpcs.graphic(1251)
    private val WAVE = ImportedNpcs.graphic(1252)
    private val HIT = ImportedNpcs.graphic(1253)

    /**
     * The wave that flies from [source] to [target], as fast as those of the wave spells.
     */
    private fun wave(source: Mob, target: Mob): LocalProjectile {
        val distance = source.position.computeLongestDistance(target.position)
        return LocalProjectile.followEntity(source.context)
            .setSourceEntity(source)
            .setTargetEntity(target)
            .setId(WAVE)
            .setTiming(51, 46 + distance * 10)
            .setLaunchOffset(64)
            .setStartHeight(43)
            .setEndHeight(31)
            .setInitialSlope(16)
            .build()
    }
}

package game.combat.npcHooks.scurrius

import api.item.charge.ChargedWeapons
import api.predef.*
import api.predef.ext.*
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMagicCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType

/**
 * The weapons that players make from the spine of [Scurrius]. They only work against rats, which they hit harder, and
 * they need no time between two attacks on the rats that he calls. The staff attacks with the chaos runes inside of
 * it, see [ChargedWeapons].
 *
 * The items come from `data/tools/maps/items.txt`, so versions of the cache before 2.1.0 do not have them.
 *
 * @author cbartram
 */
object RatBoneWeapons {

    const val MACE = 7956
    const val SHORTBOW = 7957
    const val STAFF = 7958
    const val SPINE = 7959

    val WEAPONS = setOf(MACE, SHORTBOW, STAFF)

    /**
     * What the weapons add to the highest hit on a rat.
     */
    const val BONUS_MAX_HIT = 10

    /**
     * Ticks between two attacks on the rats of Scurrius, one of which is enough for each.
     */
    const val RAT_SPEED = 1

    const val LEVEL = 35
    const val EXPERIENCE = 300.0

    private const val STAFF_SPEED = 4
    private const val STAFF_RANGE = 8
    private const val STAFF_EXPERIENCE = 35.0

    /**
     * What somebody makes a weapon from, besides a spine.
     */
    enum class Recipe(val weapon: Int, val base: Int, val tool: Int, val toolName: String, val skill: Int) {
        MACE(RatBoneWeapons.MACE, 1432, 2347, "a hammer", Skill.SMITHING),
        SHORTBOW(RatBoneWeapons.SHORTBOW, 857, 946, "a knife", Skill.FLETCHING),
        STAFF(RatBoneWeapons.STAFF, 1391, 1755, "a chisel", Skill.CRAFTING)
    }

    /**
     * Whether the cache has the weapons. Older ones have another item, or none, under their numbers.
     */
    fun inCache(): Boolean = ItemDefinition.ALL.get(MACE).filter { it.name == "Bone mace" }.isPresent

    /**
     * Whether [plr] wields one of the weapons.
     */
    fun wields(plr: Player): Boolean = plr.equipment.weapon?.id in WEAPONS

    /**
     * Whether [mob] is a rat, for which the Slayer masters keep the list.
     */
    fun isRat(mob: Mob): Boolean = mob is Npc && mob.id in SlayerTaskType.RAT.npcs

    /**
     * Returns the highest hit of the staff's own spell for somebody with [magic], without the bonus against rats.
     */
    fun staffMaxHit(magic: Int): Int = magic / 3 + 5

    /**
     * Returns the attack of [plr] on the rat [victim], or `null` if they cast a spell of their own.
     */
    fun attack(plr: Player, victim: Mob): CombatAttack<Player>? = when {
        plr.combat.magic.isCasting -> null
        plr.equipment.weapon?.id == MACE -> MaceAttack(plr, victim)
        plr.equipment.weapon?.id == SHORTBOW -> ShortbowAttack(plr, victim)
        else -> StaffAttack(plr, victim, CombatSpell.EARTH_BOLT)
    }

    /**
     * Joins a spine and the base of [recipe].
     */
    fun make(plr: Player, recipe: Recipe) {
        val skill = plr.skill(recipe.skill)
        val inventory = plr.inventory
        when {
            skill.level < LEVEL ->
                plr.sendMessage("You need a ${Skill.getName(recipe.skill)} level of $LEVEL to do that.")
            !inventory.contains(recipe.tool) -> plr.sendMessage("You need ${recipe.toolName} to do that.")
            inventory.contains(recipe.base) && inventory.remove(Item(SPINE)) -> {
                inventory.remove(Item(recipe.base))
                inventory.add(Item(recipe.weapon))
                skill.addExperience(EXPERIENCE)
                plr.sendMessage("You make a ${ItemDefinition.ALL.retrieve(recipe.weapon).name.lowercase()}.")
            }
        }
    }

    private fun request(attacker: Player, victim: Mob, type: CombatDamageType) =
        CombatDamageRequest.builder(attacker, victim, type).setFlatBonusMaxHit(BONUS_MAX_HIT)

    /**
     * Lets [attacker] go on with the next one at once if [victim] is a rat of Scurrius.
     */
    private fun hurry(attacker: Player, victim: Mob) {
        if (victim is Npc && victim.id == Scurrius.RAT) {
            attacker.combat.attackDelay = RAT_SPEED
        }
    }

    private class MaceAttack(attacker: Player, victim: Mob) :
        PlayerMeleeCombatAttack(attacker, victim, attacker.combat.styleDef) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MELEE).build().resolve()

        override fun attack() {
            super.attack()
            hurry(attacker, victim)
        }
    }

    private class ShortbowAttack(attacker: Player, victim: Mob) : PlayerRangedCombatAttack(attacker, victim) {

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.RANGED).build().resolve()

        override fun attack() {
            super.attack()
            hurry(attacker, victim)
        }
    }

    /**
     * The staff's own spell, which looks like [look] and takes a charge from the staff, whether it hits or not. No
     * spellbook has it.
     */
    private class StaffAttack(attacker: Player, victim: Mob, private val look: CombatSpell) :
        PlayerMagicCombatAttack(attacker, victim, look.def.castAnimation, look.def.startGraphic, look.def.projectile,
                                look.def.endGraphic, look.def.endSound, null, STAFF_SPEED, STAFF_RANGE) {

        override fun usesProjectileTiming() = true

        override fun calculateDamage(other: Mob): CombatDamage =
            request(attacker, other, CombatDamageType.MAGIC)
                .setBaseMaxHit(staffMaxHit(attacker.magic.level)).build().resolve()

        override fun onAttack(damage: CombatDamage): CombatDamage? {
            if (ChargedWeapons.use(attacker) == null) {
                attacker.sendMessage("Your Bone staff needs chaos runes to attack.")
                return null
            }
            if (ChargedWeapons.chargesLeft(attacker.equipment.weapon) == 0) {
                attacker.sendMessage("Your Bone staff has run out of chaos runes.")
            }
            look.def.startSound?.let { attacker.playSound(it) }
            if (damage.isAccurate) {
                attacker.magic.addExperience(STAFF_EXPERIENCE)
            }
            return damage
        }

        override fun attack() {
            super.attack()
            hurry(attacker, victim)
        }
    }
}

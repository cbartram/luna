package game.content.miningCamp

import api.predef.*
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The guards of the desert mining camp. They call out anyone inside the camp who wields a weapon or wears armour, and
 * attack those who stand next to them.
 *
 * @author cbartram
 */
object MiningCampGuards {

    /**
     * The Old School numbers of the five looks of the guards.
     */
    private val LOOKS = listOf(4660, 4661, 4662, 4664, 4665)

    /**
     * The numbers of the guards in the cache. A cache without the camp has none.
     */
    val GUARDS: Set<Int> by lazy { LOOKS.map(ImportedNpcs::npc).toSet() }

    /**
     * The ground inside the camp's walls.
     */
    private val CAMP = Area.of(3274, 3011, 3306, 3043)

    /**
     * How often, in ticks, the guards look around.
     */
    const val LOOK_TICKS = 10

    /**
     * How far, in tiles, a guard calls out to somebody.
     */
    private const val CALL_DISTANCE = 4

    private val ARMOUR_SLOTS = listOf(Equipment.HEAD, Equipment.CHEST, Equipment.SHIELD, Equipment.LEGS,
                                      Equipment.HANDS, Equipment.BOOTS)

    private val DEFENCE = listOf(EquipmentBonus.STAB_DEFENCE, EquipmentBonus.SLASH_DEFENCE,
                                 EquipmentBonus.CRUSH_DEFENCE, EquipmentBonus.MAGIC_DEFENCE,
                                 EquipmentBonus.RANGED_DEFENCE)

    /**
     * What a guard shouts at [plr], or `null` if nothing that [plr] wears bothers the guards. Armour is anything with a
     * defence bonus, which the clothes of the slaves and of the desert lack.
     */
    fun shout(plr: Player): String? = when {
        plr.equipment[Equipment.WEAPON] != null -> "Hey - you with the weapon!"
        ARMOUR_SLOTS.any { isArmour(plr.equipment[it]) } -> "Hey - you with the armour!"
        else -> null
    }

    private fun isArmour(item: Item?): Boolean {
        val def = item?.equipDef ?: return false
        return DEFENCE.any { def.getBonus(it.index) > 0 }
    }

    /**
     * Whether [position] is inside the camp, on either floor.
     */
    fun inCamp(position: Position): Boolean = CAMP.contains(Position(position.x, position.y))

    /**
     * One look around of every guard. Each player is called out by one guard at most.
     */
    fun lookAround() {
        val called = HashSet<Player>()
        for (guard in world.npcs.byCurrentNpcIds(GUARDS)) {
            lookAround(guard, called)
        }
    }

    private fun lookAround(guard: Npc, called: MutableSet<Player>) {
        if (!guard.isAlive || guard.combat.target != null || !inCamp(guard.position)) {
            return
        }
        for (plr in world.locator.findViewablePlayers(guard)) {
            if (plr in called || plr.position.z != guard.position.z || !inCamp(plr.position) || !plr.isAlive || plr.isLocked ||
                !plr.isWithinDistance(guard, CALL_DISTANCE) ||
                !world.collisionManager.raycast(guard.position, plr.position)) {
                continue
            }
            val shout = shout(plr) ?: continue
            called.add(plr)
            guard.speak(shout)
            if (plr.isWithinDistance(guard, 1) && guard.combat.isAttackable && guard.combat.checkMultiCombat(plr)) {
                guard.combat.attack(plr)
            }
            return
        }
    }
}

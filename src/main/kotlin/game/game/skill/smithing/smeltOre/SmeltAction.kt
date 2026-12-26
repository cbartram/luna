package game.skill.smithing.smeltOre

import api.predef.*
import api.predef.ext.*
import game.content.familyCrest.FamilyCrestQuest
import game.content.randomEvents.RandomEvents
import game.item.degradable.jewellery.RingOfForging
import game.player.Animations
import game.player.Sound
import game.skill.mining.Ore
import game.skill.smithing.BarType
import io.luna.game.action.impl.ItemContainerAction.InventoryAction
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.net.client.ClientPacketValidator

/**
 * Smelts ore with the native success rolls and experience awards. A ready general random event
 * can interrupt the initial attempt before ore is consumed; batch continuations do not offer again.
 *
 * @author lare96
 */
class SmeltAction @JvmOverloads constructor(plr: Player, val barType: BarType, times: Int,
                                           private val furnace: GameObject,
                                           private val perfectGold: Boolean = false) : InventoryAction(plr, true, barType.smeltTicks, times) {

    /**
     * Ticks since the last smelting attempt.
     */
    private var ticksSinceAttempt = 0


    override fun executeIf(start: Boolean): Boolean =
        when {
            !ClientPacketValidator.reaches(mob, furnace, InteractionPolicy.STANDARD_SIZE) -> false
            perfectGold && (barType != BarType.GOLD || !FamilyCrestQuest.canWorkPerfectGold(mob)) -> {
                mob.sendMessage("You only need to smelt perfect gold while making jewellery for Avan.")
                false
            }

            mob.smithing.level < barType.level -> {
                mob.sendMessage("You need a Smithing level of ${barType.level}.")
                false
            }

            start && RandomEvents.offerProduction(mob, remove()) -> false
            else -> true
        }

    /**
     * The smelting animation outlasts a four tick attempt, and the client ignores a request for an animation it is
     * still playing. Stopping it one tick early lets every attempt show it.
     */
    override fun onProcess() {
        if (++ticksSinceAttempt == 3 && barType.smeltTicks == 4) {
            mob.animation(Animation.CANCEL)
        }
    }

    override fun execute() {
        ticksSinceAttempt = 0
        val wearingGoldsmithGauntlet = mob.equipment.computeIdForIndex(Equipment.HANDS) == 776
        val xp = if (wearingGoldsmithGauntlet && barType == BarType.GOLD) barType.smeltXp * 2.5 else barType.smeltXp

        mob.playSound(Sound.FURNACE)
        mob.animation(Animations.SMELT)
        if (currentAdd.isNotEmpty()) { // Only add XP if we're getting a bar (for Iron ore).
            val oreRequired = barType.oreRequired
            val baseOre = name(oreRequired.first).lowercase()
            val secondOre = if(oreRequired.second == null) null else name(oreRequired.second!!).lowercase()
            val oreMessage = if (secondOre == null) baseOre else "$baseOre and $secondOre together"
            mob.smithing.addExperience(xp)
            mob.sendMessage("You smelt the $oreMessage in the furnace.")
            mob.sendMessage("You retrieve a bar of ${barType.lowercaseName}.")
            if (barType == BarType.IRON && RingOfForging.isWorn(mob)) {
                RingOfForging.useCharge(mob)
            }
        }
    }

    override fun add(): List<Item> {
        val barList = arrayListOf(Item(if (perfectGold) FamilyCrestQuest.PERFECT_BAR else barType.id))
        if (barType == BarType.IRON) {
            // Iron has 50% chance of actually getting an ore. A worn ring of forging never fails.
            return if (RingOfForging.isWorn(mob) || rand().nextBoolean()) barList else emptyList()
        }
        return barList
    }

    override fun remove(): List<Item> = if (perfectGold) listOf(Item(Ore.PERFECT_GOLD_ORE)) else barType.oreList
}

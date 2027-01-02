package game.content.bryophyta

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.killcount.CountedBoss
import api.killcount.KillCounts
import game.combat.npcHooks.bryophyta.BryophytaFight
import game.combat.npcHooks.bryophyta.GrowthlingCut
import game.content.giantLairs.GiantLair
import game.content.privateLair.LairCopy
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Direction
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import java.util.Optional

/**
 * The lair of Bryophyta behind the gate east of the moss giants in the Varrock Sewers.
 *
 * Players arrive in her chamber, where she attacks on sight and never leaves her place.
 *
 * @author cbartram
 */
object BryophytaLair : GiantLair() {

    const val MOSSY_KEY = 8213

    private const val BRONZE_AXE = 1351

    override val southWest = Position(3200, 9920)
    override val northEast = Position(3239, 9951)
    override val arrival = Position(3214, 9937)
    override val outside = Position(3174, 9900)

    override val boss = CountedBoss.BRYOPHYTA
    override val npc get() = BryophytaFight.BRYOPHYTA
    override val spawn = Position(3219, 9932)
    override val key = MOSSY_KEY
    override val chestMessage = "You hear the leaves stir..."
    override val openChest get() = ImportedObjects.number(56379)

    override var Player.gateUnlocked by Attr.boolean().persist("bryophyta_gate_unlocked")

    override fun arrived(copy: LairCopy, giant: Npc) {
        giant.setDefaultDirection(Optional.of(Direction.WEST))
    }

    /**
     * Tells [player] how often they have beaten her.
     */
    fun sendCount(player: Player) {
        player.sendMessage("Your Bryophyta ${boss.counter} count is: ${KillCounts.get(player, boss)}.")
    }

    /**
     * Lets [player] take the axe out of the log pile, unless they have something to cut growthlings with.
     */
    fun takeAxe(player: Player) {
        when {
            GrowthlingCut.hasTool(player) -> player.sendMessage("You already have something to cut with.")
            !player.inventory.hasSpaceFor(Item(BRONZE_AXE)) ->
                player.sendMessage("You do not have enough room in your inventory to take the axe.")
            else -> {
                player.inventory.add(Item(BRONZE_AXE))
                player.sendMessage("You take a bronze axe from the logs.")
            }
        }
    }
}

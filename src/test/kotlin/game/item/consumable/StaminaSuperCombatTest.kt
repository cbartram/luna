package game.item.consumable

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.combat.status.StatusEffectType
import engine.combat.status.hooks.PoisonStatusEffect
import game.player.item.consume.potion.Potion
import game.player.item.consume.potion.PotionDecanting
import game.skill.herblore.makePotion.MixedPotion
import game.skill.herblore.makePotion.MixedPotionActionItem
import io.luna.Luna
import io.luna.LunaContext
import io.luna.game.model.Direction
import io.luna.game.model.EntityType
import io.luna.game.model.Position
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.PlayerCredentials
import io.luna.game.model.mob.varp.PersistentVarp
import io.luna.game.model.path.route.RouteStrategy
import io.luna.net.client.GameClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.ArrayDeque

/**
 * Checks the stamina potion and the super combat potion: what drinking them does and how they are mixed.
 *
 * @author cbartram
 */
class StaminaSuperCombatTest {

    companion object {
        private val START = Position(3200, 3200)

        /** The one line text box, which says that materials are missing. */
        private const val TEXT_BOX = 356

        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            if (WidgetDefinition.ALL.get(TEXT_BOX).isEmpty) {
                val definition = mock(WidgetDefinition::class.java)
                `when`(definition.id()).thenReturn(TEXT_BOX)
                WidgetDefinition.ALL.storeDefinition(definition)
            }
            // A login also tells the client whether the player is poisoned.
            for (varp in listOf(PersistentVarp.RUNNING.clientId, PoisonStatusEffect.POISON_VARP)) {
                if (VarpDefinition.ALL.get(varp).isEmpty) {
                    VarpDefinition.ALL.storeDefinition(VarpDefinition(varp, 0))
                }
            }
        }
    }

    private fun player(): Player {
        val context = mock(LunaContext::class.java, RETURNS_DEEP_STUBS)
        `when`(context.game.thread).thenReturn(Thread.currentThread())
        `when`(context.world.collisionManager.traversable(any<Position>(), any<EntityType>(), any<Direction>(),
            anyInt(), any<RouteStrategy>())).thenReturn(true)
        return Player(context, PlayerCredentials("drinker", "fixture")).also {
            it.setClient(mock(GameClient::class.java, RETURNS_DEEP_STUBS))
            it.position = START
        }
    }

    private fun Player.runOneTick() {
        isRunning = true
        walking.replacePath(ArrayDeque(listOf(position.translate(10, 0))))
        walking.process()
    }

    @Test
    fun aStaminaPotionRestoresRunEnergyAndSlowsTheDrain() {
        val player = player()
        player.setRunEnergy(50.0, false)
        Potion.STAMINA_POTION.effect(player)
        assertEquals(70.0, player.runEnergy, 1e-9)
        assertEquals(200, player.status.remainingTicks(StatusEffectType.STAMINA))

        player.runOneTick()
        assertEquals(70.0 - 0.59 * 0.3, player.runEnergy, 1e-9)
    }

    @Test
    fun theEffectEndsAfterTwoMinutesAndAnotherDoseStartsItOver() {
        val player = player()
        Potion.STAMINA_POTION.effect(player)
        repeat(150) { player.status.run() }
        Potion.STAMINA_POTION.effect(player)
        assertEquals(200, player.status.remainingTicks(StatusEffectType.STAMINA))
        repeat(200) { player.status.run() }
        assertFalse(StatusEffectType.STAMINA in player.status)

        player.setRunEnergy(70.0, false)
        player.runOneTick()
        assertEquals(70.0 - 0.59, player.runEnergy, 1e-9)
    }

    @Test
    fun theEffectIsKeptThroughALogout() {
        val player = player()
        Potion.STAMINA_POTION.effect(player)
        repeat(50) { player.status.run() }
        player.status.save()
        player.status.remove(StatusEffectType.STAMINA)

        player.status.load()
        assertEquals(150, player.status.remainingTicks(StatusEffectType.STAMINA))
    }

    @Test
    fun aSuperCombatPotionBoostsAllThreeMeleeSkills() {
        val player = player()
        val skills = listOf(player.attack, player.strength, player.defence)
        skills.forEach {
            it.experience = 14_000_000.0
            it.level = 99
        }
        Potion.SUPER_COMBAT.effect(player)
        assertEquals(listOf(118, 118, 118), skills.map { it.level })
    }

    @Test
    fun bothPotionsDrinkAndDecantByTheDose() {
        for (potion in listOf(Potion.STAMINA_POTION, Potion.SUPER_COMBAT)) {
            assertEquals(potion, Potion.DOSE_TO_POTION[potion.oneDose])
            assertEquals(potion.fourDose to PotionDecanting.EMPTY_VIAL,
                         PotionDecanting.outputs(potion.threeDose, potion.oneDose))
        }
    }

    private fun mix(potion: MixedPotion, herblore: Int, vararg carried: Item): Player {
        val player = player()
        player.herblore.experience = 14_000_000.0
        player.herblore.level = herblore
        carried.forEach { player.inventory.add(it) }
        val action = MixedPotionActionItem(player, potion, 1)
        player.actions.submit(action)
        action.run()
        return player
    }

    @Test
    fun amylaseCrystalsTurnSuperEnergyIntoStaminaByTheDose() {
        val player = mix(MixedPotion.STAMINA.getValue(3018), 77, Item(3018), Item(7972, 5))
        assertEquals(1, player.inventory.computeAmountForId(7987))
        assertEquals(2, player.inventory.computeAmountForId(7972))
        assertEquals(0, player.inventory.computeAmountForId(3018))
        val awarded = 76.5 * Luna.settings().game().experienceMultiplier()
        assertEquals(14_000_000.0 + awarded, player.herblore.experience, 1e-6)
    }

    @Test
    fun aSuperCombatPotionTakesThreeSuperPotionsAndTorstol() {
        for (torstol in listOf(269, 111)) {
            val player = mix(MixedPotion.SUPER_COMBATS.getValue(torstol), 90,
                             Item(2436), Item(2440), Item(2442), Item(torstol))
            assertEquals(1, player.inventory.computeAmountForId(7993))
            assertEquals(27, player.inventory.computeRemainingSize())
        }
    }

    @Test
    fun nothingIsUsedUpWithoutTheLevelOrAllTheIngredients() {
        val recipe = MixedPotion.SUPER_COMBATS.getValue(269)
        val tooLow = mix(recipe, 89, Item(2436), Item(2440), Item(2442), Item(269))
        val tooFew = mix(recipe, 90, Item(2436), Item(2440), Item(269))
        assertEquals(24, tooLow.inventory.computeRemainingSize())
        assertEquals(25, tooFew.inventory.computeRemainingSize())
        assertTrue(listOf(tooLow, tooFew).none { it.inventory.contains(7993) })
    }
}

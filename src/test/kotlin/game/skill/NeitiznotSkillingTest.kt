package game.skill

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.skill.cooking.cookFood.Food
import game.skill.crafting.armorCrafting.CraftArmorActionItem
import game.skill.crafting.armorCrafting.YakHideArmor
import game.skill.crafting.hideTanning.Hide
import game.skill.crafting.textileCrafting.Textile
import game.skill.crafting.textileCrafting.TextileType
import game.skill.firemaking.Log
import game.skill.woodcutting.woodcuttingStump.NeitiznotShieldActionItem
import game.skill.woodcutting.woodcuttingStump.SplitLogActionItem
import game.skill.woodcutting.woodcuttingStump.WoodcuttingStump
import io.luna.game.action.Action
import io.luna.game.action.ActionQueue
import io.luna.game.model.EntityState
import io.luna.game.model.item.Inventory
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.attr.AttributeMap
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*

/**
 * Verifies the skilling recipes of Neitiznot and Jatizso.
 *
 * @author cbartram
 */
class NeitiznotSkillingTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initialize()
    }

    private var tick = 0L
    private val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
    private lateinit var actions: ActionQueue

    @BeforeEach
    fun setUp() {
        val fixtureWorld = world
        `when`(fixtureWorld.currentTick).thenAnswer { tick }
        `when`(player.world).thenReturn(fixtureWorld)
        `when`(player.attributes()).thenReturn(AttributeMap())
        `when`(player.state).thenReturn(EntityState.ACTIVE)
        `when`(player.isAlive).thenReturn(true)
        for (skill in listOf(SKILL_CRAFTING, SKILL_WOODCUTTING)) {
            `when`(player.skill(skill).level).thenReturn(99)
            `when`(player.skill(skill).staticLevel).thenReturn(99)
        }
        val inventory = Inventory(player)
        `when`(player.inventory).thenReturn(inventory)
        actions = ActionQueue(player)
        `when`(player.actions).thenReturn(actions)
    }

    @AfterEach
    fun tearDown() {
        `when`(world.currentTick).thenReturn(0L)
    }

    private fun carry(id: Int, amount: Int = 1) = repeat(amount) { check(player.inventory.add(Item(id))) }

    private fun amount(id: Int) = player.inventory.computeAmountForId(id)

    private fun run(action: Action<Player>) {
        actions.submit(action)
        repeat(16) {
            actions.process()
            actions.processAfterMovement()
            actions.normalize()
            tick++
        }
    }

    @Test
    fun `cooked meat is not looked up as yak meat`() {
        assertEquals(Food.YAK_MEAT, Food.RAW_TO_FOOD[8014])
        assertNotEquals(Food.YAK_MEAT, Food.COOKED_TO_FOOD[2142])
        assertEquals(Food.BEEF.chance, Food.YAK_MEAT.chance)
    }

    @Test
    fun `arctic pine logs burn and hair is spun into rope`() {
        assertEquals(42 to 125.0, Log.ARCTIC_PINE.level to Log.ARCTIC_PINE.exp)
        val rope = Textile.RAW_IDS_TO_TEXTILES.getValue(8016).single()
        assertEquals(954, rope.processedItem.id)
        assertEquals(TextileType.SPINNING_WHEEL, rope.type)
    }

    @Test
    fun `tanners do not handle yak hides`() {
        assertNull(Hide.TAN_TO_HIDE[YakHideArmor.CURED_HIDE])
    }

    @Test
    fun `the yak-hide body takes two hides`() {
        carry(CraftArmorActionItem.NEEDLE_ID)
        carry(CraftArmorActionItem.THREAD_ID)
        carry(YakHideArmor.CURED_HIDE, 3)

        run(CraftArmorActionItem(player, YakHideArmor.BODY, 2))

        assertEquals(1, amount(YakHideArmor.BODY.id))
        assertEquals(1, amount(YakHideArmor.CURED_HIDE))
    }

    @Test
    fun `an axe splits arctic pine logs`() {
        carry(1359)
        carry(WoodcuttingStump.ARCTIC_PINE_LOGS, 2)

        run(SplitLogActionItem(player, 2))

        assertEquals(2, amount(WoodcuttingStump.SPLIT_LOG))
        assertEquals(0, amount(WoodcuttingStump.ARCTIC_PINE_LOGS))
    }

    @Test
    fun `logs are not split without an axe`() {
        carry(WoodcuttingStump.ARCTIC_PINE_LOGS)

        run(SplitLogActionItem(player, 1))

        assertEquals(1, amount(WoodcuttingStump.ARCTIC_PINE_LOGS))
    }

    @Test
    fun `a shield takes two logs, a nail and a rope, and keeps the hammer`() {
        carry(2347)
        carry(WoodcuttingStump.ARCTIC_PINE_LOGS, 2)
        carry(WoodcuttingStump.BRONZE_NAIL)
        carry(WoodcuttingStump.ROPE)

        run(NeitiznotShieldActionItem(player, 1))

        assertEquals(1, amount(WoodcuttingStump.NEITIZNOT_SHIELD))
        assertEquals(1, amount(2347))
        assertEquals(0, amount(WoodcuttingStump.ARCTIC_PINE_LOGS))
        assertEquals(0, amount(WoodcuttingStump.ROPE))
    }
}

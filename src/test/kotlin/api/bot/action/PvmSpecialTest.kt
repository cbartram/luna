package api.bot.action

import api.bot.script.InventoryProductionFixtures
import api.combat.specialAttack.SpecialAttackHandler
import api.predef.*
import com.google.common.collect.ImmutableList
import io.luna.game.model.World
import io.luna.game.model.def.WeaponSpecialBarDefinition
import io.luna.game.model.def.WidgetDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.SpecialAttackType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.*
import kotlin.random.Random

/**
 * Special attacks of bots against monsters.
 *
 * @author cbartram
 */
class PvmSpecialTest {
    companion object {
        private const val DAGGER = 5698
        private const val WHIP = 4151
        private const val DARKLIGHT = 6746
        private const val SCIMITAR = 4587
        private const val DRAGON_2H = 7158
        private const val RUNE_SCIMITAR = 1333
        private const val DEFENDER = 1540
        private const val MAGIC_LONGBOW = 859
        private const val BAR = 7574
        private const val BUTTON = 7587

        @JvmStatic
        @BeforeAll
        fun initialize() {
            InventoryProductionFixtures.initializeCombat()
            for ((type, drain) in listOf(SpecialAttackType.DRAGON_DAGGER to 25, SpecialAttackType.ABYSSAL_WHIP to 50,
                SpecialAttackType.DARKLIGHT to 50, SpecialAttackType.DRAGON_2H_SWORD to 60,
                SpecialAttackType.DRAGON_SCIMITAR to 55, SpecialAttackType.MAGIC_LONGBOW to 25)) {
                if (runCatching { SpecialAttackHandler.getDrain(type.ids.first()) }.isFailure) {
                    SpecialAttackHandler.attack(type, drain) {}
                }
            }
            if (WidgetDefinition.ALL[BAR].isEmpty) {
                val bar = mock(WidgetDefinition::class.java)
                `when`(bar.id()).thenReturn(BAR)
                `when`(bar.children).thenReturn(ImmutableList.of(BUTTON))
                WidgetDefinition.ALL.storeDefinition(bar)
            }
        }
    }

    private class Fight(val bot: Bot, val target: Npc) {
        var tick = 100L
        var weapon: Int? = DAGGER
        val pvm = PvmFight(target, listOf(target))

        fun weapon(id: Int?) {
            weapon = id
        }

        /** Checks once a tick for [ticks] ticks, stopping at the first click. */
        fun run(special: PvmSpecial, ticks: Int = 20) {
            repeat(ticks) {
                special.check(pvm)
                if (mockingDetails(bot.output).invocations.any { it.method.name == "clickButton" }) return
                tick++
            }
        }

        fun clicks() = mockingDetails(bot.output).invocations.count { it.method.name == "clickButton" }
    }

    private fun fight(energy: Int = 100, hitpoints: Int = 200, maximum: Int = 250, boss: Boolean = true,
                      dexterity: Double = 1.0): Fight {
        val bot = InventoryProductionFixtures.bot()
        val target = mock(Npc::class.java, RETURNS_DEEP_STUBS)
        `when`(target.isAlive).thenReturn(true)
        `when`(target.health).thenReturn(hitpoints)
        `when`(target.totalHealth).thenReturn(maximum)
        `when`(target.healthPercent).thenReturn(hitpoints * 100 / maximum)
        `when`(target.isBoss).thenReturn(boss)
        `when`(target.skill(SKILL_DEFENCE).level).thenReturn(100)
        `when`(target.skill(SKILL_DEFENCE).staticLevel).thenReturn(100)
        val fight = Fight(bot, target)
        val world = mock(World::class.java)
        `when`(world.currentTick).thenAnswer { fight.tick }
        `when`(bot.world).thenReturn(world)
        `when`(bot.healthPercent).thenReturn(100)
        `when`(bot.combat.target).thenReturn(target)
        `when`(bot.combat.specialBar.energy).thenReturn(energy)
        `when`(bot.combat.weapon.typeDef.special).thenReturn(WeaponSpecialBarDefinition(BAR, BAR))
        `when`(bot.equipment.weapon).thenAnswer { fight.weapon?.let { Item(it) } }
        `when`(bot.personality.dexterity).thenReturn(dexterity)
        `when`(bot.personality.isDextrous).thenReturn(dexterity >= 0.7)
        return fight
    }

    @Test
    fun clicksTheSpecialButtonWithEnoughEnergy() {
        val fight = fight()
        fight.run(PvmSpecial(fight.bot))
        verify(fight.bot.output).clickButton(BUTTON)
    }

    @Test
    fun doesNotClickWithoutTheEnergy() {
        val fight = fight(energy = 20)
        fight.run(PvmSpecial(fight.bot))
        assertEquals(0, fight.clicks())
    }

    @Test
    fun doesNotSpendOnANearlyDeadMonster() {
        val fight = fight(hitpoints = PvmSpecial.MINIMUM_HITPOINTS - 1)
        fight.run(PvmSpecial(fight.bot))
        assertEquals(0, fight.clicks())
    }

    @Test
    fun doesNotClickWhileItHasToEat() {
        val fight = fight()
        `when`(fight.bot.healthPercent).thenReturn(PvmSpecial.BUSY_HEALTH_PERCENT - 1)
        fight.run(PvmSpecial(fight.bot))
        assertEquals(0, fight.clicks())
    }

    @Test
    fun leavesOutSpecialsThatDoNothingToAMonster() {
        val fight = fight()
        fight.weapon(SCIMITAR)
        fight.run(PvmSpecial(fight.bot))
        assertEquals(0, fight.clicks())
        assertFalse(PvmSpecial.usable(SCIMITAR))
    }

    @Test
    fun drainsOnlyMonstersWorthDraining() {
        val weak = fight(hitpoints = 60, maximum = 60, boss = false)
        weak.weapon(DARKLIGHT)
        weak.run(PvmSpecial(weak.bot))
        assertEquals(0, weak.clicks())

        val boss = fight()
        boss.weapon(DARKLIGHT)
        boss.run(PvmSpecial(boss.bot))
        assertEquals(1, boss.clicks())

        val drained = fight()
        drained.weapon(DARKLIGHT)
        `when`(drained.target.skill(SKILL_DEFENCE).level).thenReturn(70)
        drained.run(PvmSpecial(drained.bot))
        assertEquals(0, drained.clicks())
    }

    @Test
    fun savesACrowdSpecialForACrowd() {
        val fight = fight()
        fight.weapon(DRAGON_2H)
        fight.run(PvmSpecial(fight.bot))
        assertEquals(0, fight.clicks())
    }

    @Test
    fun aClumsyBotCanForgetForAWhile() {
        val fight = fight(dexterity = 0.1)
        val forgetful = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextDouble() = 0.0
        }
        val special = PvmSpecial(fight.bot, forgetful)
        fight.run(special)
        assertEquals(0, fight.clicks())
    }

    @Test
    fun aSlowBotClicksLaterThanADextrousOne() {
        val late = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextDouble() = 0.99
            override fun nextInt(from: Int, until: Int) = until - 1
        }
        fun tickOfClick(dexterity: Double): Long {
            val fight = fight(dexterity = dexterity)
            fight.run(PvmSpecial(fight.bot, late), 40)
            assertEquals(1, fight.clicks())
            return fight.tick
        }
        assertTrue(tickOfClick(0.5) > tickOfClick(1.0))
    }

    @Test
    fun wieldsTheMainWeaponAndShieldAgainAfterASwitch(): Unit = runBlocking<Unit> {
        val fight = fight()
        fight.weapon(RUNE_SCIMITAR)
        var shield: Int? = DEFENDER
        `when`(fight.bot.equipment.shield).thenAnswer { shield?.let { Item(it) } }
        InventoryProductionFixtures.inventory(fight.bot, Item(DRAGON_2H))
        fun swap(wield: Int) {
            val old = fight.weapon!!
            fight.bot.inventory.remove(Item(wield))
            fight.bot.inventory.add(Item(old))
            fight.weapon(wield)
        }
        `when`(fight.bot.actionHandler.equipment.equip(DRAGON_2H)).thenAnswer {
            swap(DRAGON_2H)
            fight.bot.inventory.add(Item(shield!!))
            shield = null
            true
        }
        `when`(fight.bot.output.sendInventoryItemClick(anyInt(), anyInt(), anyInt())).thenAnswer {
            when (val id = it.getArgument<Int>(2)) {
                DEFENDER -> {
                    fight.bot.inventory.remove(Item(DEFENDER))
                    shield = DEFENDER
                }
                else -> swap(id)
            }
            true
        }

        val special = PvmSpecial(fight.bot)
        assertTrue(special.switchTo(DRAGON_2H))
        assertTrue(special.switched)
        // The fight is over, and the script that switched is gone.
        PvmSpecial(fight.bot).check(null)

        assertEquals(RUNE_SCIMITAR, fight.weapon)
        assertEquals(DEFENDER, shield)
        special.giveBack()
        assertFalse(special.switched)
    }

    @Test
    fun forgetsTheSwitchWhenTheMainWeaponIsGone(): Unit = runBlocking<Unit> {
        val fight = fight()
        fight.weapon(RUNE_SCIMITAR)
        InventoryProductionFixtures.inventory(fight.bot, Item(DAGGER))
        `when`(fight.bot.actionHandler.equipment.equip(anyInt())).thenReturn(true)
        val special = PvmSpecial(fight.bot)
        special.switchTo(DAGGER)
        fight.weapon(null)
        special.giveBack()
        assertFalse(special.switched)
    }

    @Test
    fun aSwitchedBotDoesNotForgetWhyItSwitched(): Unit = runBlocking<Unit> {
        val fight = fight(dexterity = 0.1)
        fight.weapon(RUNE_SCIMITAR)
        InventoryProductionFixtures.inventory(fight.bot, Item(DAGGER))
        `when`(fight.bot.actionHandler.equipment.equip(DAGGER)).thenAnswer { fight.weapon(DAGGER); true }
        val forgetful = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextDouble() = 0.0
        }
        val special = PvmSpecial(fight.bot, forgetful)
        special.switchTo(DAGGER)
        fight.run(special, 40)
        assertEquals(1, fight.clicks())
    }

    @Test
    fun aBowWithoutArrowsHasNoSpecial() {
        val fight = fight()
        assertFalse(PvmSpecial(fight.bot).wants(MAGIC_LONGBOW, fight.pvm))
    }

    @Test
    fun aFullInventoryKeepsTheShieldOn(): Unit = runBlocking<Unit> {
        val fight = fight()
        fight.weapon(RUNE_SCIMITAR)
        `when`(fight.bot.equipment.shield).thenReturn(Item(DEFENDER))
        InventoryProductionFixtures.inventory(fight.bot, Item(DRAGON_2H), Item(995, 1))
        repeat(26) { InventoryProductionFixtures.inventory(fight.bot, Item(DAGGER)) }
        assertTrue(fight.bot.inventory.isFull)
        val special = PvmSpecial(fight.bot)
        assertFalse(special.switchTo(DRAGON_2H))
        assertFalse(special.switched)
    }
}

package game.content.pestControl

import api.bot.script.InventoryProductionFixtures
import api.combat.death.PlayerDeathItems
import engine.bot.gear.BotGearSelector
import game.content.pestControl.PestControl.commendations
import game.content.pestControl.PestControl.singlePoints
import game.content.pestControl.PestControlRewards.Piece
import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatFormula
import io.luna.game.model.mob.combat.CombatStance
import io.luna.game.model.mob.combat.VoidKnightSet
import io.luna.game.model.mob.combat.damage.CombatDamageType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * The void armour: the set effect, the price in commendation points and what bots know of it.
 *
 * @author cbartram
 */
class VoidKnightTest {

    private companion object {
        @BeforeAll
        @JvmStatic
        fun initialize() = InventoryProductionFixtures.initializeCombat()

        val SKILLS = listOf(Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.HITPOINTS, Skill.RANGED,
            Skill.MAGIC, Skill.PRAYER)
    }

    private fun player(level: Int = 99): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.asPlr()).thenReturn(bot)
        val equipment = Equipment(bot)
        `when`(bot.equipment).thenReturn(equipment)
        `when`(bot.position).thenReturn(PestControl.OUTPOST)
        for (id in SKILLS) {
            `when`(bot.skill(id).staticLevel).thenReturn(level)
            `when`(bot.skills.getSkill(id).level).thenReturn(level)
        }
        return bot
    }

    private fun wear(bot: Bot, helm: Int) {
        bot.equipment.set(Equipment.HEAD, Item(helm))
        bot.equipment.set(Equipment.CHEST, Item(VoidKnightSet.TOP))
        bot.equipment.set(Equipment.LEGS, Item(VoidKnightSet.ROBE))
        bot.equipment.set(Equipment.HANDS, Item(VoidKnightSet.GLOVES))
    }

    @Test
    fun `each helm boosts its own style and a missing piece boosts nothing`() {
        val bot = player()
        for (type in CombatDamageType.entries) {
            assertEquals(110, VoidKnightSet.accuracy(bot, type, 110))
        }

        wear(bot, VoidKnightSet.MELEE_HELM)
        assertEquals(121, VoidKnightSet.accuracy(bot, CombatDamageType.MELEE, 110))
        assertEquals(121, VoidKnightSet.strength(bot, CombatDamageType.MELEE, 110))
        assertEquals(110, VoidKnightSet.accuracy(bot, CombatDamageType.RANGED, 110))

        wear(bot, VoidKnightSet.RANGER_HELM)
        assertEquals(121, VoidKnightSet.accuracy(bot, CombatDamageType.RANGED, 110))
        assertEquals(121, VoidKnightSet.strength(bot, CombatDamageType.RANGED, 110))
        assertEquals(110, VoidKnightSet.strength(bot, CombatDamageType.MELEE, 110))

        wear(bot, VoidKnightSet.MAGE_HELM)
        assertEquals(156, VoidKnightSet.accuracy(bot, CombatDamageType.MAGIC, 108))
        assertEquals(108, VoidKnightSet.strength(bot, CombatDamageType.MAGIC, 108))

        bot.equipment.set(Equipment.HANDS, null)
        assertEquals(108, VoidKnightSet.accuracy(bot, CombatDamageType.MAGIC, 108))
    }

    @Test
    fun `the combat formulas use the set`() {
        val bot = player()
        fun meleeMax() = CombatFormula.calculatePhysicalMaxHit(bot, CombatFormula.PhysicalType.MELEE, CombatStance.AGGRESSIVE, 100)
        val plainRoll = CombatFormula.calculateMagicAttackRoll(bot)
        assertEquals(28, meleeMax())
        assertEquals(108 * 64, plainRoll)

        wear(bot, VoidKnightSet.MELEE_HELM)
        assertEquals(31, meleeMax())
        assertEquals(plainRoll, CombatFormula.calculateMagicAttackRoll(bot))

        wear(bot, VoidKnightSet.MAGE_HELM)
        assertEquals(156 * 64, CombatFormula.calculateMagicAttackRoll(bot))
    }

    @Test
    fun `a piece costs its points and is only paid for when it is given`() {
        val bot = player()
        bot.commendations = 600
        assertTrue(PestControlRewards.buy(bot, Piece.TOP))
        assertEquals(350, bot.commendations)
        assertTrue(bot.inventory.contains(VoidKnightSet.TOP))

        while (bot.inventory.computeRemainingSize() > 0) bot.inventory.add(Item(1351))
        assertFalse(PestControlRewards.buy(bot, Piece.ROBE))
        assertEquals(350, bot.commendations)
        assertFalse(bot.inventory.contains(VoidKnightSet.ROBE))
    }

    @Test
    fun `nothing is sold without the points, the levels or a Void Knight at hand`() {
        val poor = player()
        poor.commendations = 149
        assertFalse(PestControlRewards.buy(poor, Piece.GLOVES))

        val young = player(21)
        young.commendations = 1000
        assertFalse(PestControlRewards.buy(young, Piece.GLOVES))

        val away = player()
        away.commendations = 1000
        `when`(away.position).thenReturn(Position(3222, 3222))
        assertFalse(PestControlRewards.buy(away, Piece.GLOVES))

        for (bot in listOf(poor, young, away)) assertFalse(bot.inventory.contains(VoidKnightSet.GLOVES))
    }

    @Test
    fun `the prices and the levels are those of Old School`() {
        assertEquals(850, listOf(Piece.TOP, Piece.ROBE, Piece.GLOVES, Piece.MELEE_HELM).sumOf { it.cost })
        assertEquals(VoidKnightSet.PIECES, Piece.entries.map { it.id }.toSet())
        for (piece in Piece.entries) {
            val levels = EquipmentDefinition.ALL.get(piece.id).orElseThrow().requirements.map { it.level }
            assertEquals(listOf(42, 42, 42, 42, 42, 42, 22), levels)
        }
    }

    @Test
    fun `points from a win of one are worth three, once`() {
        val bot = player()
        bot.singlePoints = 15
        PestControl.login(bot)
        PestControl.login(bot)
        assertEquals(45, bot.commendations)
        assertEquals(0, bot.singlePoints)
    }

    @Test
    fun `a death does not take the armour`() {
        for (id in VoidKnightSet.PIECES) assertFalse(PlayerDeathItems.canBeLost(Item(id)))
    }

    @Test
    fun `bots do not pick void pieces`() {
        assertTrue(BotGearSelector.ALL_GEAR_IDS.value.keys.none { it in VoidKnightSet.PIECES })
    }

    @Test
    fun `a point pays the experience of Old School`() {
        assertEquals(35, PestControlTraining.experience(25, Skill.ATTACK))
        assertEquals(560, PestControlTraining.experience(99, Skill.HITPOINTS))
        assertEquals(512, PestControlTraining.experience(99, Skill.RANGED))
        assertEquals(288, PestControlTraining.experience(99, Skill.PRAYER))
        assertEquals(0, PestControlTraining.experience(24, Skill.ATTACK))
    }
}

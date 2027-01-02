package api.bot.boss

import api.bot.action.trading.BotTradeIntentions
import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.combat.npcHooks.vetion.VetionTiles
import game.content.wildernessLairs.WildernessLairs.lairDiedAt
import io.luna.game.model.Position
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Tests with what bots fight Vet'ion, and how they get out of his lightning and away from his shield.
 *
 * @author cbartram
 */
class VetionBotFightTest {

    private companion object {
        val VETION = BossTarget.VETION
        const val PRAYER_POTION = 2434
        const val GRANITE_MAUL = 4153
        const val DRAGON_MACE = 1434
        const val RUNE_WARHAMMER = 1347
        const val ABYSSAL_WHIP = 4151
        const val DRAGON_SCIMITAR = 4587
        const val UNCHARGED_CHAINMACE = 8121

        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    private val boss = Position(3294, 10201, 1)

    private fun refuge(from: Position, warned: Set<Position>) =
        BossDodge.refuge(from, warned, boss, VetionTiles.SIZE, 1) { _, _ -> true }

    private fun area(centre: Position) = (-1..1).flatMap { x -> (-1..1).map { y -> centre.translate(x, y) } }.toSet()

    private fun fighter(coins: Int = 1_000_000): Bot = InventoryProductionFixtures.bot().also { bot ->
        `when`(bot.preferences.isSkiller).thenReturn(false)
        `when`(bot.combatLevel).thenReturn(115)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_PRAYER)) {
            `when`(bot.skill(id).staticLevel).thenReturn(90)
            `when`(bot.skill(id).level).thenReturn(90)
            val skill = bot.skill(id)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        InventoryProductionFixtures.bank(bot, Item(995, coins))
    }

    @Test
    fun `a bot without prayer potions gets some instead of joining a party`() {
        val bot = fighter()
        assertNull(VETION.zone.entryBlocker(bot))
        assertNull(BossRecruitment.recruitPurpose(bot, VETION))
        assertTrue(BotTradeIntentions.literalSupplyTarget(bot, PRAYER_POTION) > 0)
    }

    private fun wanted(bot: Bot) = VetionBotFight.WEAPONS.filter { BotTradeIntentions.literalSupplyTarget(bot, it) > 0 }

    @Test
    fun `a bot that is strong enough gets the best crush weapon that it can pay for`() {
        `when`(world.economy.getPrice(RUNE_WARHAMMER)).thenReturn(41_500)
        `when`(world.economy.getPrice(GRANITE_MAUL)).thenReturn(50_000)
        `when`(world.economy.getPrice(ABYSSAL_WHIP)).thenReturn(20_000)
        val rich = fighter()
        BossRecruitment.recruitPurpose(rich, VETION)
        assertEquals(1, wanted(rich).size)
        assertEquals(0, BotTradeIntentions.literalSupplyTarget(rich, ABYSSAL_WHIP))

        // The fee and the reserve leave nothing for a weapon.
        val poor = fighter(coins = 110_000)
        BossRecruitment.recruitPurpose(poor, VETION)
        assertEquals(emptyList<Int>(), wanted(poor))
    }

    @Test
    fun `bots get ready while too few of them are online for a party`() {
        `when`(world.economy.getPrice(RUNE_WARHAMMER)).thenReturn(41_500)
        val alone = fighter()
        val checks = intArrayOf(40)
        BossCalls.prepareForLater(mapOf(VETION to listOf(alone), BossTarget.SCURRIUS to listOf(fighter())), 1_000_000L, checks)
        assertEquals(1, wanted(alone).size)
        assertTrue(BotTradeIntentions.literalSupplyTarget(alone, PRAYER_POTION) > 0)
        assertEquals(39, checks[0])

        // Not again right away, and not by this way once there are enough for a party.
        BossCalls.prepareForLater(mapOf(VETION to listOf(alone)), 1_000_001L, checks)
        assertEquals(39, checks[0])
        BossCalls.prepareForLater(mapOf(VETION to List(VETION.companions + 1) { fighter() }), 1_000_000L, checks)
        assertEquals(39, checks[0])
    }

    @Test
    fun `every boss gets its turn for a party`() {
        val last = mapOf(BossTarget.MOLE to 300L, BossTarget.SCURRIUS to 200L, BossTarget.KBD to 100L)
        repeat(20) {
            val turns = BossCalls.inTurn(last.keys + VETION, last)
            assertEquals(listOf(VETION, BossTarget.KBD, BossTarget.SCURRIUS, BossTarget.MOLE), turns)
        }
        // Without any party yet, no boss is always the first one.
        assertTrue((1..200).map { BossCalls.inTurn(BossTarget.entries, emptyMap()).first() }.toSet().size > 1)
    }

    @Test
    fun `a bot that owns a crush weapon wants no other`() {
        `when`(world.economy.getPrice(GRANITE_MAUL)).thenReturn(50_000)
        val bot = fighter()
        InventoryProductionFixtures.bank(bot, Item(RUNE_WARHAMMER))
        BossRecruitment.recruitPurpose(bot, VETION)
        assertEquals(emptyList<Int>(), wanted(bot))
    }

    @Test
    fun `a bot that died in a lair a short time ago stays away and buys nothing for it`() {
        val bot = fighter()
        bot.lairDiedAt = System.currentTimeMillis()
        assertNull(BossRecruitment.recruitPurpose(bot, VETION))
        assertEquals(0, BotTradeIntentions.literalSupplyTarget(bot, PRAYER_POTION))
    }

    @Test
    fun `a bot takes a crushing style, also with a mace that can stab`() {
        for (weapon in listOf(DRAGON_MACE, GRANITE_MAUL, RUNE_WARHAMMER)) {
            assertEquals(EquipmentBonus.CRUSH_ATTACK, VetionBotFight.crushingStyle(fighter(), weapon)?.bonus, "$weapon")
        }
        val mace = WeaponDefinition.ALL.retrieve(DRAGON_MACE).typeDef.styles
        assertTrue(mace.any { it.bonus == EquipmentBonus.STAB_ATTACK })
        assertNull(VetionBotFight.crushingStyle(fighter(), ABYSSAL_WHIP))
    }

    @Test
    fun `bots crush him`() {
        assertTrue(VetionBotFight.WEAPONS.containsAll(listOf(GRANITE_MAUL, DRAGON_MACE, RUNE_WARHAMMER)))
        assertTrue(listOf(ABYSSAL_WHIP, DRAGON_SCIMITAR, UNCHARGED_CHAINMACE).none { it in VetionBotFight.WEAPONS })
    }

    @Test
    fun `bots have twelve places around him, and the first four are apart`() {
        val places = VetionBotFight.places(boss)
        assertEquals(12, places.toSet().size)
        assertTrue(places.all { boss.computeFootprintDistance(it, VetionTiles.SIZE, 1) == 1 })
        val first = places.take(4)
        assertTrue(first.all { tile -> first.none { it != tile && it.isWithinDistance(tile, 1) } })
        // Everybody in a party of four gets another one of them, and the thirteenth shares.
        assertEquals(first, (0..3).map { VetionBotFight.placeOf(it, places) })
        assertEquals(places[0], VetionBotFight.placeOf(12, places))
        assertEquals(null, VetionBotFight.placeOf(0, emptyList()))
    }

    @Test
    fun `a bot leaves lightning for a tile that it can go on fighting from`() {
        val from = Position(3295, 10204, 1)
        val warned = area(from)
        val refuge = refuge(from, warned)!!
        assertFalse(refuge in warned)
        assertEquals(1, boss.computeFootprintDistance(refuge, VetionTiles.SIZE, 1))
    }

    @Test
    fun `a bot gets out of every shield bash, also from below him`() {
        for (x in -1..3) for (y in -1..3) {
            val from = boss.translate(x, y)
            for (allRound in listOf(true, false)) {
                val warned = VetionTiles.bash(boss, from, allRound)
                val refuge = refuge(from, warned)
                assertTrue(refuge != null && refuge !in warned) { "$x, $y, $allRound" }
            }
        }
    }

    @Test
    fun `a bot does not walk into a strike, but goes on hitting from where it stands`() {
        assertTrue(VetionBotFight.mayApproach(distance = 1, reach = 1, strikes = true))
        assertFalse(VetionBotFight.mayApproach(distance = 2, reach = 1, strikes = true))
        // Below him it has to step out first.
        assertFalse(VetionBotFight.mayApproach(distance = 0, reach = 1, strikes = true))
        assertTrue(VetionBotFight.mayApproach(distance = 3, reach = 1, strikes = false))
    }
}

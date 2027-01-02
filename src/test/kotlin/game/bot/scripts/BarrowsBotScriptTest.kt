package game.bot.scripts

import api.bot.action.food.BotFood
import api.bot.boss.BossTripSupplies
import api.bot.script.InventoryProductionFixtures
import api.predef.*
import com.google.gson.JsonParser
import game.content.barrows.*
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.util.parser.impl.NpcCombatDefinitionFileParser
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.varp.PersistentVarp
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path

/**
 * Checks what a bot needs for a visit to the Barrows, and how it counts what it has.
 *
 * @author cbartram
 */
class BarrowsBotScriptTest {
    companion object {
        @JvmStatic @BeforeAll fun fixtures() {
            InventoryProductionFixtures.initializeCombat()
            // Other tests of the same process store some of these definitions too, and none may be stored twice.
            val parser = NpcCombatDefinitionFileParser()
            Files.newBufferedReader(Path.of("data/game/def/npcs/npc_combat.jsonc")).use { reader ->
                JsonParser.parseReader(reader).asJsonArray.map { parser.convert(it.asJsonObject) }
                    .filter { NpcCombatDefinition.ALL.get(it.id()).isEmpty }
                    .forEach { NpcCombatDefinition.ALL.storeDefinition(it) }
            }
        }

        const val SHARK = 385
        const val SWORDFISH = 373
        const val LOBSTER = 379
        const val TROUT = 333
        const val TUNA = 361
        const val JUG_OF_WINE = 1993
        const val STAFF_OF_FIRE = 1387
        const val AIR_RUNE = 556
        const val DEATH_RUNE = 560
        const val COINS = 995

        /** The outfit of the homelab's Barrows bots: a dragon scimitar and rune armour. */
        val OUTFIT = arrayOf(Item(4587), Item(1163), Item(1127), Item(1079), Item(4131))
    }

    private fun bot(combat: Int = 78, defence: Int = 75, prayer: Int = 60, points: Int = prayer): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.preferences.isSkiller).thenReturn(false)
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE, SKILL_HITPOINTS, SKILL_RANGED, SKILL_MAGIC,
            SKILL_PRAYER)) {
            val level = when (id) {
                SKILL_PRAYER -> prayer
                SKILL_DEFENCE -> defence
                SKILL_RANGED, SKILL_MAGIC -> 1
                else -> combat
            }
            val skill = bot.skill(id)
            `when`(skill.staticLevel).thenReturn(level)
            `when`(skill.level).thenReturn(if (id == SKILL_PRAYER) points else level)
            `when`(bot.skills.getSkill(id)).thenReturn(skill)
        }
        return bot
    }

    private fun bank(bot: Bot, vararg items: Item) = InventoryProductionFixtures.bank(bot, *items)

    @Test
    fun foodThatBotsCatchCountsByWhatItHeals() {
        val bot = bot()
        bank(bot, Item(SWORDFISH, 5), Item(LOBSTER, 3), Item(TROUT, 50), Item(JUG_OF_WINE, 50))
        assertEquals(5 * 14 + 3 * 12, BarrowsBotScript.healing(bot, false))
        assertEquals(0, BarrowsBotScript.healing(bot, true))
    }

    @Test
    fun ownedFoodCountsOnlyAsFarAsItFits() {
        val bot = bot()
        bank(bot, Item(SHARK, 500))
        assertEquals(20 * 20, BarrowsBotScript.healing(bot, false))
        // Weapons to switch to and their runes leave fewer slots.
        assertEquals(15 * 20, BarrowsBotScript.healing(bot, false, slots = 15))
        assertEquals(0, BarrowsBotScript.healing(bot, false, slots = -1))
    }

    @Test
    fun aVisitPacksTheFoodThatIsWantedOwnedAndFits() {
        fun packed(vararg food: Item): Int {
            val bot = bot()
            bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(2434, 4), *food)
            return checkNotNull(BarrowsBotScript.plan(bot)).food.requiredHealing
        }
        assertEquals(320, packed(Item(SHARK, 500)))
        assertEquals(20 * 12, packed(Item(LOBSTER, 500)))
        assertEquals(14 * 14, packed(Item(SWORDFISH, 14)))
    }

    @Test
    fun aBotStopsBuyingFoodOnceItsSlotsAreFull() {
        fun fed(slots: Int, vararg food: Item): Boolean = bot().let {
            bank(it, *food)
            BarrowsBotScript.fed(it, slots)
        }
        assertFalse(fed(20, Item(SHARK, 15)))
        assertTrue(fed(20, Item(SHARK, 16)))
        assertFalse(fed(20, Item(LOBSTER, 19), Item(TROUT, 50)))
        assertTrue(fed(20, Item(LOBSTER, 20)))
        assertTrue(fed(20, Item(LOBSTER, 12), Item(SWORDFISH, 8)))
        // Weak food that fills the few slots beside three outfits is too little for a visit, so better food is bought.
        assertTrue(fed(20, Item(TUNA, 500)))
        assertFalse(fed(15, Item(TUNA, 500)))
    }

    @Test
    fun everyBottleOfPrayerCountsByItsDoses() {
        val bot = bot()
        bank(bot, Item(2434, 2), Item(143, 3), Item(3026))
        assertEquals(2 * 4 + 3 + 3, BarrowsBotScript.prayerDoses(bot, false))
        assertEquals(0, BarrowsBotScript.prayerDoses(bot, true))
    }

    @Test
    fun aBrotherTakesThreeDosesOfPrayerOrFoodToDoWithout() {
        fun ready(points: Int, brother: BarrowsBrother, vararg carried: Item): Boolean {
            val bot = bot(points = points)
            InventoryProductionFixtures.inventory(bot, *carried)
            return BarrowsBotScript.readyFor(bot, brother)
        }
        for (brother in BarrowsBrother.entries) {
            assertFalse(ready(60, brother))
            assertTrue(ready(60, brother, Item(143)))
            // The smallest kit is enough even without a point left, so a bot never turns back at the mounds with it.
            assertTrue(ready(0, brother, Item(2434)))
            assertFalse(ready(0, brother, *Array(10) { Item(SHARK) }))
            assertEquals(brother in setOf(BarrowsBrother.KARIL, BarrowsBrother.GUTHAN, BarrowsBrother.TORAG),
                         ready(0, brother, *Array(11) { Item(SHARK) }), "$brother")
        }
    }

    /**
     * A bot in a run whose hidden tunnel is in the crypt of [tunnel], after it killed [killed].
     */
    private fun inRun(tunnel: BarrowsBrother, vararg killed: BarrowsBrother, points: Int = 60): Bot {
        val bot = bot(points = points)
        `when`(bot.varpManager.getValue(PersistentVarp.BARROWS))
            .thenReturn(BarrowsMaze.layout(tunnel.ordinal, BarrowsChamber.A, BarrowsDoor.A, BarrowsDoor.E))
        `when`(bot.varpManager.getValue(PersistentVarp.BARROWS_KILLS))
            .thenReturn(killed.fold(0) { value, brother -> brother.killed.write(value, 1) })
        return bot
    }

    private val all = BarrowsBrother.entries.toTypedArray()

    @Test
    fun foodAloneIsEnoughForTheBrothersThatArmourKeepsOff() {
        fun planned(bot: Bot, sharks: Int): Boolean {
            bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(SHARK, sharks))
            return BarrowsBotScript.plan(bot) != null
        }
        assertTrue(planned(inRun(BarrowsBrother.VERAC), 11))
        assertFalse(planned(inRun(BarrowsBrother.VERAC), 10))
        // Dharok or Ahrim is all that is left, one of them at the chest.
        assertFalse(planned(inRun(BarrowsBrother.DHAROK, *all.filter { it != BarrowsBrother.DHAROK }.toTypedArray()), 20))
        assertFalse(planned(inRun(BarrowsBrother.VERAC, *all.filter { it != BarrowsBrother.AHRIM }.toTypedArray()), 20))
    }

    @Test
    fun aBotShortOfPrayerTakesTheOtherBrothersFirst() {
        val sharks = Array(16) { Item(SHARK) }
        val praying = inRun(BarrowsBrother.VERAC, points = 0)
        InventoryProductionFixtures.inventory(praying, Item(2434), *sharks)
        assertEquals(BarrowsBrother.DHAROK, BarrowsBotScript.nextBrother(praying))

        val drained = inRun(BarrowsBrother.VERAC, points = 0)
        InventoryProductionFixtures.inventory(drained, *sharks)
        assertEquals(BarrowsBrother.KARIL, BarrowsBotScript.nextBrother(drained))
        assertEquals(BarrowsBrother.DHAROK, BarrowsBotScript.nextBrother(inRun(BarrowsBrother.VERAC, points = 0)))
    }

    @Test
    fun theTunnelComesLastAndStaysOpenOnceItsBrotherIsDead() {
        val others = all.filter { it != BarrowsBrother.KARIL }.toTypedArray()
        assertFalse(BarrowsBrother.KARIL in BarrowsBotScript.openCrypts(inRun(BarrowsBrother.KARIL)))
        assertEquals(listOf(BarrowsBrother.KARIL), BarrowsBotScript.openCrypts(inRun(BarrowsBrother.KARIL, *others)))
        val done = inRun(BarrowsBrother.KARIL, *all, points = 0)
        assertEquals(listOf(BarrowsBrother.KARIL), BarrowsBotScript.openCrypts(done))
        assertTrue(BarrowsBotScript.readyFor(done, BarrowsBrother.KARIL))
        assertEquals(all.toSet(), BarrowsBotScript.openCrypts(bot()).toSet())
    }

    @Test
    fun levelsThatAFightDrainedDoNotEndTheVisit() {
        val bot = bot()
        bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(SHARK, 16), Item(2434, 4))
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH, SKILL_DEFENCE)) `when`(bot.skill(id).level).thenReturn(30)
        assertNotNull(BarrowsBotScript.plan(bot))
    }

    @Test
    fun aVisitNeedsTheOutfitThenASpadeFoodAndPrayer() {
        fun planned(vararg supplies: Item, supplied: Boolean = true): Boolean {
            val bot = bot()
            bank(bot, *OUTFIT, *supplies)
            return BarrowsBotScript.plan(bot, supplied = supplied) != null
        }
        assertTrue(planned(Item(BarrowsBotScript.SPADE), Item(SWORDFISH, 12), Item(2434)))
        assertTrue(planned(Item(BarrowsBotScript.SPADE), Item(SHARK, 16), Item(2434, 4)))
        assertFalse(planned(Item(SWORDFISH, 12), Item(2434)))
        assertFalse(planned(Item(BarrowsBotScript.SPADE), Item(SWORDFISH, 11), Item(2434)))
        assertFalse(planned(Item(BarrowsBotScript.SPADE), Item(SWORDFISH, 12), Item(139)))
        assertTrue(planned(supplied = false))

        val unarmed = bot()
        bank(unarmed, Item(BarrowsBotScript.SPADE), Item(SHARK, 16), Item(2434, 4))
        assertNull(BarrowsBotScript.plan(unarmed, supplied = false))
    }

    @Test
    fun weakBotsStayAway() {
        assertTrue(BarrowsBotScript.strongEnough(bot()))
        assertFalse(BarrowsBotScript.strongEnough(bot(combat = 69)))
        assertFalse(BarrowsBotScript.strongEnough(bot(defence = 49)))
        assertFalse(BarrowsBotScript.strongEnough(bot(prayer = 42)))
    }

    @Test
    fun strongBotsKeepMoreFood() {
        fun keep(bot: Bot): Int {
            `when`(bot.personality.confidence).thenReturn(1.0)
            `when`(bot.personality.intelligence).thenReturn(0.0)
            return BotFood.keep(bot)
        }
        assertEquals(BotFood.BARROWS_TRIP, keep(bot()))
        assertEquals(BotFood.MONSTER_TRIP, keep(bot(combat = 69)))
    }

    private val layout = { tunnel: BarrowsBrother ->
        BarrowsMaze.layout(tunnel.ordinal, BarrowsChamber.A, BarrowsDoor.A, BarrowsDoor.E) }

    @Test
    fun aRunAsksForWhatTheBrothersThatLiveTake() {
        fun need(killed: Int): BarrowsBotScript.Companion.Need {
            if (killed == 0) return BarrowsBotScript.need(bot())
            return BarrowsBotScript.need(inRun(BarrowsBrother.VERAC, *all.take(killed).toTypedArray()))
        }
        assertEquals(BarrowsBotScript.Companion.Need(160, 4), need(0))
        assertEquals(BarrowsBotScript.Companion.Need(149, 4), need(1))
        assertEquals(BarrowsBotScript.Companion.Need(128, 3), need(3))
        assertEquals(BarrowsBotScript.Companion.Need(128, 3), need(5))
        assertEquals(BarrowsBotScript.Companion.Need(96, 0), need(6))
    }

    @Test
    fun aRunWithEveryBrotherDeadSetsOffWithFoodForTheWayOnly() {
        fun planned(sharks: Int): Boolean {
            val bot = inRun(BarrowsBrother.KARIL, *all, points = 0)
            bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(SHARK, sharks))
            return BarrowsBotScript.plan(bot) != null
        }
        assertTrue(planned(5))
        assertFalse(planned(4))
    }

    @Test
    fun whatLetsABotSetOffAlsoLetsItGoOn() {
        for (killed in 0..6) for (tunnel in BarrowsBrother.entries) for (doses in 0..4) for (sharks in listOf(5, 8, 12)) {
            val dead = all.take(killed).toTypedArray()
            val bot = if (killed == 0) bot(points = 0) else inRun(tunnel, *dead, points = 0)
            val kit = arrayOf(Item(BarrowsBotScript.SPADE), *Array(sharks) { Item(SHARK) }, *Array(doses) { Item(143) })
            InventoryProductionFixtures.inventory(bot, *OUTFIT, *kit)
            if (BarrowsBotScript.plan(bot) == null) continue
            assertTrue(BarrowsBotScript.readyFor(bot, BarrowsBotScript.nextBrother(bot)),
                       "killed=$killed tunnel=$tunnel doses=$doses sharks=$sharks")
        }
    }

    @Test
    fun prayerPointsLeftCountInARunThatHasBegun() {
        fun planned(points: Int): Boolean {
            val bot = inRun(BarrowsBrother.KARIL, BarrowsBrother.GUTHAN, points = points)
            bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(SHARK, 8), Item(143))
            return BarrowsBotScript.plan(bot) != null
        }
        assertTrue(planned(90))
        assertFalse(planned(30))
    }

    private fun mage(magic: Int = 75): Bot {
        val bot = bot()
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH)) `when`(bot.skill(id).staticLevel).thenReturn(1)
        `when`(bot.skill(SKILL_MAGIC).staticLevel).thenReturn(magic)
        `when`(bot.skill(SKILL_MAGIC).level).thenReturn(magic)
        `when`(bot.magic.staticLevel).thenReturn(magic)
        `when`(bot.spellbook).thenReturn(Spellbook.REGULAR)
        return bot
    }

    private fun magePlan(runes: Int, supplied: Boolean = true, bot: Bot = mage()) = bot.let {
        bank(it, Item(STAFF_OF_FIRE), Item(1035), Item(1033), Item(BarrowsBotScript.SPADE), Item(SHARK, 16),
            Item(2434, 4), Item(AIR_RUNE, runes * 4), Item(DEATH_RUNE, runes))
        BarrowsBotScript.plan(it, supplied = supplied)
    }

    @Test
    fun aMageNeedsTheCastsOfARunAndNoMore() {
        val plan = checkNotNull(magePlan(450))
        val casts = plan.runes.getValue(DEATH_RUNE)
        assertTrue(casts in 100..499, "casts=$casts")
        assertNotNull(magePlan(casts))
        assertNull(magePlan(casts - 1))
        // The runes that are missing can be bought, so the outfit does not depend on them.
        assertEquals(casts, checkNotNull(magePlan(1, supplied = false)).runes.getValue(DEATH_RUNE))
    }

    @Test
    fun fewerBrothersTakeFewerCasts() {
        fun casts(bot: Bot) = checkNotNull(magePlan(1, supplied = false, bot = bot)).runes.getValue(DEATH_RUNE)
        val done = mage()
        `when`(done.varpManager.getValue(PersistentVarp.BARROWS)).thenReturn(layout(BarrowsBrother.KARIL))
        `when`(done.varpManager.getValue(PersistentVarp.BARROWS_KILLS))
            .thenReturn(all.fold(0) { value, brother -> brother.killed.write(value, 1) })
        assertTrue(casts(done) < casts(mage()) / 3)
    }

    @Test
    fun aMageWithoutARuneStillHasAnOutfitToShopFor() {
        val bot = mage()
        bank(bot, Item(STAFF_OF_FIRE), Item(1035), Item(1033), Item(BarrowsBotScript.SPADE), Item(SHARK, 16),
             Item(2434, 4))
        assertNull(BarrowsBotScript.plan(bot))
        assertTrue(checkNotNull(BarrowsBotScript.plan(bot, supplied = false)).runes.isNotEmpty())
    }

    @Test
    fun runesForAWeakSpellOnlyDoNotLoseAMageItsOutfit() {
        val bot = mage()
        bank(bot, Item(STAFF_OF_FIRE), Item(1035), Item(1033), Item(BarrowsBotScript.SPADE), Item(SHARK, 16),
             Item(2434, 4), Item(AIR_RUNE, 100), Item(558, 100))
        assertNotNull(BarrowsBotScript.plan(bot, supplied = false))
    }

    @Test
    fun levelsWithoutTheGearForAnotherAttackLeaveAhrimToMagic() {
        fun casts(bot: Bot) = checkNotNull(magePlan(1, supplied = false, bot = bot)).runes.getValue(DEATH_RUNE)
        val fighter = mage()
        for (id in listOf(SKILL_ATTACK, SKILL_STRENGTH)) `when`(fighter.skill(id).staticLevel).thenReturn(78)
        assertEquals(casts(mage()), casts(fighter))
    }

    @Test
    fun theChestIsSearchedFirstOnceEveryBrotherIsDead() {
        fun ready(vararg killed: BarrowsBrother): Boolean {
            val bot = inRun(BarrowsBrother.KARIL, *killed)
            `when`(bot.position).thenReturn(BarrowsTunnels.Room.CHEST.centre)
            return BarrowsBotScript(bot).rewardReady()
        }
        assertTrue(ready(*all))
        // The chest is closed, and a brother whose crypt the bot has not seen to yet would be lost.
        assertFalse(ready(*all.filter { it != BarrowsBrother.DHAROK }.toTypedArray()))
    }

    @Test
    fun aVisitOnlyStartsWhenTheBotCanPayForWhatItLacks() {
        fun pays(coins: Int, healing: Int = 160, doses: Int = 4): Boolean {
            val bot = bot()
            val world = mock(World::class.java, RETURNS_DEEP_STUBS)
            `when`(world.economy.getPrice(anyInt())).thenReturn(200)
            `when`(bot.world).thenReturn(world)
            bank(bot, Item(COINS, coins))
            return BossTripSupplies.canPayBarrows(bot, 9, healing, doses, mapOf(BarrowsBotScript.SPADE to 1))
        }
        assertFalse(pays(72))
        assertTrue(pays(1_000_000))
        // A bot that lacks the spade only needs the price of one.
        assertTrue(pays(300, healing = 0, doses = 0))
        assertFalse(pays(200, healing = 0, doses = 0))
    }

    @Test
    fun anUnfinishedRunIsWorthGoingBackFor() {
        fun chance(state: Int, killed: Int): Double {
            val bot = bot()
            bank(bot, *OUTFIT, Item(BarrowsBotScript.SPADE), Item(SHARK, 16), Item(2434, 4))
            `when`(bot.varpManager.getValue(PersistentVarp.BARROWS)).thenReturn(state)
            `when`(bot.varpManager.getValue(PersistentVarp.BARROWS_KILLS)).thenReturn(killed)
            var asked = -1.0
            BarrowsBotScript.select(bot) { asked = it; false }
            return asked
        }
        val layout = BarrowsMaze.layout(0, BarrowsChamber.A, BarrowsDoor.A, BarrowsDoor.E)
        assertEquals(0.20, chance(0, 0))
        assertEquals(0.20, chance(layout, 0))
        assertEquals(0.60, chance(layout, BarrowsVarbit.DHAROK_KILLED.write(0, 1)))
        assertEquals(0.20, chance(layout or BarrowsRun.COLLAPSING_MASK, BarrowsVarbit.DHAROK_KILLED.write(0, 1)))
    }
}

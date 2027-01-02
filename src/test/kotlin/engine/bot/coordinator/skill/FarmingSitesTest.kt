package engine.bot.coordinator.skill

import api.bot.action.trading.BotMarketplace
import api.bot.script.InventoryProductionFixtures
import api.bot.zone.SubZone
import game.bot.scripts.skills.FarmingBotScript
import game.bot.scripts.skills.PrepareSaplingBotScript
import game.skill.farming.Farming
import game.skill.farming.allotment.AllotmentPatchLocation
import game.skill.farming.allotment.AllotmentSeed
import game.skill.farming.patch.PatchLocation
import game.skill.farming.seedling.TreeSeedling
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.memory.BotMemory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`

/**
 * Checks which farms bots visit: those in the newer areas are left to bots that are strong enough for the way.
 *
 * @author cbartram
 */
class FarmingSitesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun fixtures() = InventoryProductionFixtures.initializeCombat()
    }

    /**
     * A gardener in Falador with a spade, and with ripe potatoes at [farm] only.
     */
    private fun gardener(combatLevel: Int, farm: AllotmentPatchLocation): Bot {
        val bot = InventoryProductionFixtures.bot()
        val memory = BotMemory(bot)
        val farming = bot.skill(Skill.FARMING)
        `when`(farming.staticLevel).thenReturn(40)
        `when`(farming.level).thenReturn(40)
        `when`(bot.memory).thenReturn(memory)
        `when`(bot.isBot).thenReturn(true)
        `when`(bot.asPlr()).thenReturn(bot)
        `when`(bot.username).thenReturn("gardener")
        `when`(bot.combatLevel).thenReturn(combatLevel)
        `when`(bot.position).thenReturn(BotMarketplace.FALADOR_PARK.arrival)
        `when`(bot.preferences.canChooseActivity(any())).thenReturn(true)
        InventoryProductionFixtures.bank(bot, Item(Farming.SPADE, 1))
        val patch = Farming.patches(bot).getValue(farm)
        patch.reset(false)
        patch.plant(AllotmentSeed.POTATO, System.currentTimeMillis())
        patch.stage = AllotmentSeed.POTATO.stages
        patch.harvestLives = patch.startingLives()
        patch.lastUpdated = System.currentTimeMillis()
        return bot
    }

    private fun harvest(combatLevel: Int, farm: AllotmentPatchLocation): PatchLocation? =
        (FarmingScriptFactory.getProfitHarvestScript(gardener(combatLevel, farm)) as? FarmingBotScript)?.location

    @Test
    fun onlyStrongBotsTendThePatchesOfPrifddinas() {
        for (farm in listOf(AllotmentPatchLocation.PRIFDDINAS_NORTH, AllotmentPatchLocation.PRIFDDINAS_SOUTH)) {
            assertEquals(null, harvest(59, farm), farm.name)
            assertEquals(farm, harvest(60, farm), farm.name)
        }
    }

    @Test
    fun weakBotsTakeTheSoilForSaplingsSomewhereElse() {
        fun soil(combatLevel: Int): SubZone? {
            val bot = gardener(combatLevel, AllotmentPatchLocation.FALADOR_NW)
            InventoryProductionFixtures.bank(bot, Item(TreeSeedling.OAK.seed, 1))
            val patches = Farming.patches(bot)
            for ((location, zone) in FarmingBotScript.SITES) {
                if (zone == SubZone.PRIFDDINAS_FARM) break
                val patch = patches.getValue(location)
                patch.plant(patch.crops.first(), System.currentTimeMillis())
            }
            return PrepareSaplingBotScript.findSoilSite(bot, TreeSeedling.OAK)?.let(FarmingBotScript.SITES::getValue)
        }
        assertEquals(SubZone.PRIFDDINAS_FARM, soil(60))
        assertEquals(SubZone.YANILLE_HOPS, soil(59))
    }

    @Test
    fun aWeakBotStillTendsTheFarmThatSharesTheObjects() {
        assertEquals(AllotmentPatchLocation.CATHERBY_NORTH, harvest(3, AllotmentPatchLocation.CATHERBY_NORTH))
    }
}

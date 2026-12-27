package game.skill.farming

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import engine.bot.coordinator.skill.FarmingTrainingEconomics
import game.skill.farming.action.HarvestAction
import game.skill.farming.allotment.AllotmentPatchLocation
import game.skill.farming.allotment.AllotmentSeed
import game.skill.farming.flower.FlowerPatchLocation
import game.skill.farming.flower.FlowerSeed
import game.skill.farming.flower.pickFlower
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbSeed
import game.skill.farming.patch.Crop
import game.skill.farming.patch.FarmingPatch
import game.skill.farming.patch.PatchLocation
import game.skill.farming.patch.checkHealthOrPick
import game.skill.farming.patch.clearDead
import game.skill.farming.patch.plant
import game.skill.farming.special.SpecialPatchLocation
import game.skill.farming.special.SpecialSeed
import game.skill.farming.bush.BushPatchLocation
import game.skill.farming.bush.BushSeed
import game.skill.farming.fruitTree.FruitTreePatchLocation
import game.skill.farming.fruitTree.FruitTreeSapling
import game.skill.farming.tree.TreePatchLocation
import game.skill.farming.tree.TreeSapling
import game.skill.farming.tree.treeOption
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.`object`.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.anyDouble
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock

/**
 * Checks when a crop's planting experience is given, and that it is given once.
 *
 * @author cbartram
 */
class PlantingExperienceTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initialize()
            for (id in Farming.LOCATIONS.map { it.varpId }.toSet() + Farming.COMPOST_BIN_VARP) {
                if (VarpDefinition.ALL.get(id).isEmpty) VarpDefinition.ALL.storeDefinition(VarpDefinition(id, 0))
            }
        }
    }

    /**
     * A level 99 farmer, and the experience it has been given.
     */
    private class Farmer {
        val plr: Bot = InventoryProductionFixtures.bot()
        var experience = 0.0

        init {
            val skill = plr.skill(SKILL_FARMING)
            `when`(skill.level).thenReturn(99)
            doAnswer { experience += it.getArgument<Double>(0); null }.`when`(skill).addExperience(anyDouble())
            InventoryProductionFixtures.inventory(plr, Item(Farming.SEED_DIBBER), Item(Farming.SPADE))
        }

        fun patch(location: PatchLocation): FarmingPatch =
            Farming.findPatch(location.objectId, plr)!!.apply { reset(false) }

        /**
         * Plants through the player's interaction and returns the experience it gave.
         */
        fun plantNow(location: PatchLocation, crop: Crop): Double {
            val patch = patch(location)
            InventoryProductionFixtures.inventory(plr, Item(crop.seedId, patch.seedsRequired(crop)))
            return gained { plant(plr, location.objectId, crop) }
        }

        fun gained(block: () -> Unit): Double {
            val before = experience
            block()
            return experience - before
        }

        /**
         * Harvests the fully grown crop until the patch is empty and returns the experience beyond the harvests.
         */
        fun harvestAll(location: PatchLocation): Double {
            val patch = Farming.patches(plr).getValue(location)
            val crop = patch.crop!!
            patch.stage = crop.stages
            patch.harvestLives = 1
            val gameObject = mock(GameObject::class.java)
            `when`(gameObject.id).thenReturn(location.objectId)
            val action = HarvestAction(plr, gameObject)
            var harvests = 0
            val total = gained {
                action.onSubmit()
                do {
                    harvests++
                    val held = plr.inventory.computeAmountForId(crop.produce.id)
                    if (held > 0) plr.inventory.remove(Item(crop.produce.id, held))
                } while (!action.run())
            }
            return total - harvests * crop.harvestXp
        }
    }

    @Test
    fun aHerbAndAnAllotmentPayForPlantingWhenEmptied() {
        for ((location, crop) in listOf<Pair<PatchLocation, Crop>>(
            HerbPatchLocation.FALADOR to HerbSeed.RANARR,
            AllotmentPatchLocation.values().first() to AllotmentSeed.POTATO)) {
            val farmer = Farmer()
            assertEquals(0.0, farmer.plantNow(location, crop), 0.001)
            assertEquals(crop.plantXp, farmer.harvestAll(location), 0.001)
        }
    }

    @Test
    fun aMushroomPaysForPlantingAtOnceAndNotAgain() {
        val farmer = Farmer()
        val location = SpecialPatchLocation.MUSHROOM
        assertEquals(SpecialSeed.BITTERCAP.plantXp, farmer.plantNow(location, SpecialSeed.BITTERCAP), 0.001)
        assertEquals(0.0, farmer.harvestAll(location), 0.001)
    }

    @Test
    fun aMushroomThatWasSavedWithoutItsPlantingPaidPaysWhenEmptied() {
        val farmer = Farmer()
        val location = SpecialPatchLocation.MUSHROOM
        farmer.patch(location).plant(SpecialSeed.BITTERCAP, System.currentTimeMillis())
        assertEquals(SpecialSeed.BITTERCAP.plantXp, farmer.harvestAll(location), 0.001)
    }

    @Test
    fun aPaidPlantingIsStillPaidAfterLoading() {
        val farmer = Farmer()
        val location = SpecialPatchLocation.BELLADONNA
        farmer.plantNow(location, SpecialSeed.BELLADONNA)
        val loaded = location.createPatch()
        loaded.load(Farming.patches(farmer.plr).getValue(location).save())
        assertEquals(true, loaded.plantXpPaid)
    }

    @Test
    fun clearingADeadCropPaysForItsPlanting() {
        for ((location, crop, owed) in listOf<Triple<PatchLocation, Crop, Double>>(
            Triple(HerbPatchLocation.FALADOR, HerbSeed.RANARR, HerbSeed.RANARR.plantXp),
            Triple(SpecialPatchLocation.MUSHROOM, SpecialSeed.BITTERCAP, 0.0))) {
            val farmer = Farmer()
            farmer.plantNow(location, crop)
            val patch = Farming.patches(farmer.plr).getValue(location).apply { dead = true }
            assertEquals(owed, farmer.gained { clearDead(farmer.plr, patch) }, 0.001)
        }
    }

    @Test
    fun aFlowerPaysForPlantingWhenPicked() {
        val farmer = Farmer()
        val location = FlowerPatchLocation.values().first()
        assertEquals(0.0, farmer.plantNow(location, FlowerSeed.MARIGOLD), 0.001)
        Farming.patches(farmer.plr).getValue(location).stage = FlowerSeed.MARIGOLD.stages
        assertEquals(FlowerSeed.MARIGOLD.plantXp + FlowerSeed.MARIGOLD.harvestXp,
                     farmer.gained { pickFlower(farmer.plr, location.objectId) }, 0.001)
    }

    @Test
    fun treesAndBushesPayForPlantingWhenTheirHealthIsChecked() {
        for ((location, crop) in healthChecked()) {
            val farmer = Farmer()
            assertEquals(0.0, farmer.plantNow(location, crop), 0.001)
            val patch = Farming.patches(farmer.plr).getValue(location).apply { stage = crop.stages }
            val loaded = location.createPatch().apply { load(patch.save()) }
            assertEquals(false, loaded.plantXpPaid)
            assertEquals(crop.plantXp + crop.checkHealthXp, farmer.gained { checkHealth(farmer.plr, location) }, 0.001)
        }
    }

    @Test
    fun treesAndBushesSavedWithoutARecordWereAlreadyPaid() {
        for ((location, crop) in healthChecked()) {
            val farmer = Farmer()
            val patch = farmer.patch(location)
            patch.plant(crop, System.currentTimeMillis())
            val saved = patch.save().apply { remove("plant_xp_paid") }
            patch.load(saved)
            patch.stage = crop.stages
            assertEquals(crop.checkHealthXp, farmer.gained { checkHealth(farmer.plr, location) }, 0.001)
            patch.load(saved)
            patch.dead = true
            assertEquals(0.0, farmer.gained { clearDead(farmer.plr, patch) }, 0.001)
        }
    }

    @Test
    fun clearingADeadTreeOrBushPaysForItsPlanting() {
        for ((location, crop) in healthChecked()) {
            val farmer = Farmer()
            farmer.plantNow(location, crop)
            val patch = Farming.patches(farmer.plr).getValue(location).apply { dead = true }
            assertEquals(crop.plantXp, farmer.gained { clearDead(farmer.plr, patch) }, 0.001)
        }
    }

    private fun healthChecked() = listOf<Pair<PatchLocation, Crop>>(
        TreePatchLocation.LUMBRIDGE to TreeSapling.OAK,
        FruitTreePatchLocation.CATHERBY to FruitTreeSapling.APPLE,
        BushPatchLocation.values().first() to BushSeed.REDBERRY)

    private fun checkHealth(plr: Bot, location: PatchLocation) {
        if (location is BushPatchLocation) checkHealthOrPick(plr, location.objectId)
        else treeOption(plr, location.objectId)
    }

    @Test
    fun aCactusPaysForPlantingWhenItsHealthIsChecked() {
        val farmer = Farmer()
        val location = SpecialPatchLocation.CACTUS
        assertEquals(0.0, farmer.plantNow(location, SpecialSeed.CACTUS), 0.001)
        Farming.patches(farmer.plr).getValue(location).stage = SpecialSeed.CACTUS.stages
        assertEquals(SpecialSeed.CACTUS.plantXp + SpecialSeed.CACTUS.checkHealthXp,
                     farmer.gained { checkHealthOrPick(farmer.plr, location.objectId) }, 0.001)
    }

    @Test
    fun aBotCountsTheCactusPlantingWithItsHealthCheck() {
        val crop = SpecialSeed.CACTUS
        val patch = SpecialPatchLocation.CACTUS.createPatch()
        val survival = Math.pow(1.0 - crop.baseDiseaseChance / 128.0, (crop.stages - 1).toDouble())
        assertEquals((crop.plantXp + crop.harvestXp + crop.checkHealthXp) * survival,
                     FarmingTrainingEconomics.experience(patch, crop), 0.001)
    }
}

package game.skill.farming

import api.bot.script.InventoryProductionFixtures
import game.content.gardenOfTranquillity.Gardening
import game.skill.farming.Farming.farmingPatchData
import game.skill.farming.allotment.AllotmentPatchLocation
import game.skill.farming.allotment.AllotmentSeed
import game.skill.farming.flower.FlowerPatchLocation
import game.skill.farming.flower.FlowerSeed
import game.skill.farming.fruitTree.FruitTreePatch
import game.skill.farming.fruitTree.FruitTreePatchLocation
import game.skill.farming.fruitTree.FruitTreeSapling
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbSeed
import game.skill.farming.patch.PatchLocation
import game.skill.farming.tree.TreePatch
import game.skill.farming.tree.TreePatchLocation
import game.skill.farming.tree.TreeSapling
import io.luna.game.model.Position
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`

/**
 * Checks the patches that share their object with a patch elsewhere: which of the two a player is at, what it is shown,
 * and that their states stay apart.
 *
 * @author cbartram
 */
class AddedPatchesTest {

    companion object {

        @JvmStatic
        @BeforeAll
        fun setUp() {
            InventoryProductionFixtures.initialize()
            for (id in Farming.LOCATIONS.map { it.varpId }.toSet() + Farming.COMPOST_BIN_VARP) {
                if (VarpDefinition.ALL.get(id).isEmpty) VarpDefinition.ALL.storeDefinition(VarpDefinition(id, 0))
            }
        }

        private val PAIRS = listOf<Pair<PatchLocation, PatchLocation>>(
            TreePatchLocation.LUMBRIDGE to TreePatchLocation.GNOME_STRONGHOLD,
            FruitTreePatchLocation.BRIMHAVEN to FruitTreePatchLocation.LLETYA,
            HerbPatchLocation.PORT_PHATASMYS to HerbPatchLocation.TROLLHEIM,
            AllotmentPatchLocation.CATHERBY_NORTH to AllotmentPatchLocation.PRIFDDINAS_NORTH,
            AllotmentPatchLocation.CATHERBY_SOUTH to AllotmentPatchLocation.PRIFDDINAS_SOUTH,
            FlowerPatchLocation.CATHERBY to FlowerPatchLocation.PRIFDDINAS)
    }

    private fun at(position: Position): Bot = InventoryProductionFixtures.bot().also {
        `when`(it.position).thenReturn(position)
    }

    private fun standingAt(plr: Bot, location: PatchLocation) {
        val spot = location.position!!
        `when`(plr.position).thenReturn(Position(spot.x - 1, spot.y))
    }

    /**
     * The byte of [location]'s varp that was last sent to [plr].
     */
    private fun shown(plr: Bot, location: PatchLocation): Int {
        Farming.sendPatches(plr)
        val sent = Farming.sentValue(plr, location.varpId)!!
        return (sent ushr location.shifts) and 0xFF
    }

    @Test
    fun thePatchesThatShareAnObjectAreNeverInViewTogether() {
        for ((donor, added) in PAIRS) {
            assertEquals(donor.objectId, added.objectId)
            assertEquals(donor.varpId, added.varpId)
            assertEquals(donor.shifts, added.shifts)
            assertEquals(donor.createPatch().javaClass, added.createPatch().javaClass)
            assertTrue(donor.position!!.computeLongestDistance(added.position!!) > 208)
        }
        // The roof patch of the Troll Stronghold is on the map of its area, so nothing adds it
        assertEquals(PAIRS.map { it.second } - HerbPatchLocation.TROLLHEIM, AddedPatches.SITES.map { it.location })
    }

    @Test
    fun theObjectStandsForThePatchThatIsNear() {
        val plr = at(Position(3200, 3200))
        for ((donor, added) in PAIRS) {
            for (location in listOf(donor, added)) {
                standingAt(plr, location)
                assertEquals(location, Farming.locationFor(donor.objectId, plr))
                assertEquals(location, Farming.findPatch(donor.objectId, plr)!!.location)
            }
        }
    }

    @Test
    fun eachOfTheTwoKeepsItsOwnStateAndIsShownByItself() {
        val plr = at(Position(3200, 3200))
        for ((donor, added) in PAIRS) {
            val crop = when (donor) {
                is TreePatchLocation -> TreeSapling.OAK
                is HerbPatchLocation -> HerbSeed.GUAM
                is AllotmentPatchLocation -> AllotmentSeed.POTATO
                is FlowerPatchLocation -> FlowerSeed.MARIGOLD
                else -> FruitTreeSapling.APPLE
            }
            standingAt(plr, added)
            val planted = Farming.findPatch(added.objectId, plr)!!
            planted.reset(false)
            planted.plant(crop, System.currentTimeMillis())
            Farming.commit(plr)
            assertEquals(planted.encode(), shown(plr, added))

            standingAt(plr, donor)
            val other = Farming.findPatch(donor.objectId, plr)!!
            assertEquals(null, other.crop)
            assertEquals(other.encode(), shown(plr, donor))

            standingAt(plr, added)
            assertEquals(planted.encode(), shown(plr, added))
            assertTrue(plr.savedKeys().contains(added.key))
            assertTrue(donor.key !in plr.savedKeys())
        }
    }

    @Test
    fun theFlowersOfPrifddinasProtectTheAllotmentsBesideThem() {
        val plr = at(Position(3200, 3200))
        standingAt(plr, FlowerPatchLocation.PRIFDDINAS)
        val patches = Farming.patches(plr)
        val flowers = patches.getValue(FlowerPatchLocation.PRIFDDINAS)
        flowers.reset(false)
        flowers.plant(FlowerSeed.MARIGOLD, System.currentTimeMillis())
        flowers.stage = FlowerSeed.MARIGOLD.stages
        for (location in AllotmentPatchLocation.entries) {
            val allotment = patches.getValue(location)
            allotment.reset(false)
            allotment.plant(AllotmentSeed.POTATO, System.currentTimeMillis())
            assertEquals(location.flowerPatch == FlowerPatchLocation.PRIFDDINAS, allotment.isProtected(), location.name)
        }
    }

    @Test
    fun noFavourOfTheGardenOfTranquillityCountsAnAddedPatch() {
        val asked = Gardening.Favour.entries.flatMap { it.patches }
        assertEquals(emptyList<PatchLocation>(), PAIRS.map { it.second }.filter { it.objectId in asked })
    }

    private fun Bot.savedKeys(): Set<String> = farmingPatchData.keySet()

    @Test
    fun theRoofPatchOfTheTrollStrongholdIsNeverDiseased() {
        for (location in HerbPatchLocation.entries) {
            val patch = location.createPatch()
            patch.plant(HerbSeed.RANARR, System.currentTimeMillis())
            val canBeDiseased = (1..HerbSeed.RANARR.stages).any(patch::canBeDiseased)
            assertEquals(location != HerbPatchLocation.TROLLHEIM, canBeDiseased, location.name)
        }
    }

    @Test
    fun aSaveWithoutTheNewPatchesLoadsThemWeededOver() {
        val first = at(Position(3200, 3200))
        standingAt(first, TreePatchLocation.LUMBRIDGE)
        val donor = Farming.findPatch(TreePatchLocation.LUMBRIDGE.objectId, first) as TreePatch
        donor.reset(false)
        donor.plant(TreeSapling.OAK, System.currentTimeMillis())
        Farming.commit(first)
        val patches = Farming.patches(first)
        assertEquals(TreeSapling.OAK, patches.getValue(TreePatchLocation.LUMBRIDGE).crop)
        assertEquals(null, patches.getValue(TreePatchLocation.GNOME_STRONGHOLD).crop)
        assertTrue(patches.getValue(TreePatchLocation.GNOME_STRONGHOLD).needsRaking())
        assertTrue((patches.getValue(FruitTreePatchLocation.LLETYA) as FruitTreePatch).needsRaking())
    }
}

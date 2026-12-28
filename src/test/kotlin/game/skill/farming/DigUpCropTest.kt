package game.skill.farming

import api.bot.script.InventoryProductionFixtures
import api.predef.*
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbSeed
import game.skill.farming.patch.FarmingPatch
import game.skill.farming.patch.askDigUpCrop
import game.skill.farming.patch.canDigUpCrop
import game.skill.farming.patch.useSpade
import game.skill.farming.special.SpecialPatchLocation
import game.skill.farming.special.SpecialSeed
import io.luna.game.model.def.VarpDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.`when`
import java.util.function.Consumer

/**
 * Checks digging up a healthy growing crop with a spade.
 *
 * @author cbartram
 */
class DigUpCropTest {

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

    private val location = HerbPatchLocation.FALADOR

    private fun farmer(): Pair<Bot, DialogueQueueBuilder> {
        val plr = InventoryProductionFixtures.bot()
        val dialogue = mock(DialogueQueueBuilder::class.java, RETURNS_SELF)
        `when`(plr.newDialogue()).thenReturn(dialogue)
        InventoryProductionFixtures.inventory(plr, Item(Farming.SPADE))
        return plr to dialogue
    }

    private fun planted(plr: Player): FarmingPatch = Farming.findPatch(location.objectId, plr)!!.apply {
        reset(false)
        plant(HerbSeed.RANARR, System.currentTimeMillis())
    }

    private fun answerYes(dialogue: DialogueQueueBuilder, plr: Player) {
        val question = mockingDetails(dialogue).invocations.single { it.method.name == "options" }
        @Suppress("UNCHECKED_CAST")
        (question.arguments[1] as Consumer<Player>).accept(plr)
    }

    @Test
    fun aPlayerIsAskedAndThenDigsUpTheCrop() {
        val (plr, dialogue) = farmer()
        val patch = planted(plr)
        askDigUpCrop(plr, location.objectId, patch)
        assertTrue(patch.hasPlant())
        answerYes(dialogue, plr)
        assertFalse(patch.hasPlant())
    }

    @Test
    fun aSpadeOnAGrowingCropAsks() {
        val (plr, dialogue) = farmer()
        planted(plr)
        useSpade(plr, location.objectId)
        answerYes(dialogue, plr)
        assertFalse(Farming.findPatch(location.objectId, plr)!!.hasPlant())
    }

    @Test
    fun aCropThatBecameDiseasedBeforeTheAnswerStays() {
        val (plr, dialogue) = farmer()
        val patch = planted(plr)
        askDigUpCrop(plr, location.objectId, patch)
        patch.diseased = true
        answerYes(dialogue, plr)
        assertTrue(patch.hasPlant())
    }

    @Test
    fun aBotIsNotAsked() {
        val (plr, dialogue) = farmer()
        `when`(plr.isBot).thenReturn(true)
        val patch = planted(plr)
        askDigUpCrop(plr, location.objectId, patch)
        assertTrue(mockingDetails(dialogue).invocations.isEmpty())
        assertTrue(patch.hasPlant())
    }

    @Test
    fun onlyHealthyGrowingCropsOfPatchesWithSeveralPlantsCanBeDugUp() {
        val herb = location.createPatch()
        assertFalse(canDigUpCrop(herb))
        herb.plant(HerbSeed.RANARR, System.currentTimeMillis())
        assertTrue(canDigUpCrop(herb))
        herb.diseased = true
        assertFalse(canDigUpCrop(herb))
        herb.diseased = false
        herb.dead = true
        assertFalse(canDigUpCrop(herb))
        herb.dead = false
        herb.stage = HerbSeed.RANARR.stages
        assertFalse(canDigUpCrop(herb))

        val mushroom = SpecialPatchLocation.MUSHROOM.createPatch()
        mushroom.plant(SpecialSeed.BITTERCAP, System.currentTimeMillis())
        assertFalse(canDigUpCrop(mushroom))
    }
}

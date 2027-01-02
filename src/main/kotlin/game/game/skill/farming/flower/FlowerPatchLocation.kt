package game.skill.farming.flower

import game.skill.farming.*
import game.skill.farming.allotment.*
import game.skill.farming.patch.*
import io.luna.game.model.Position

/**
 * Data for flower patches. Every patch is drawn from one byte of [Farming.FLOWER_PATCH_VARP] (varbits 728 to 731), and
 * sits between the two allotments of its farming area, see [AllotmentPatchLocation.flowerPatch].
 *
 * @author hydrozoa
 */
enum class FlowerPatchLocation(override val objectId: Int,
                               override val shifts: Int,
                               override val position: Position? = null) : PatchLocation {
    FALADOR(7847, 0),
    CATHERBY(7848, 8, Position(2809, 3463)),
    ARDOUGNE(7849, 16),
    PORT_PHASMATYS(7850, 24),

    /**
     * Shares the object and the state bits of [CATHERBY]. Its object is placed by [AddedPatches].
     */
    PRIFDDINAS(7848, 8, Position(2268, 3347)),
    ;

    override val varpId = Farming.FLOWER_PATCH_VARP

    override val key = "flower_${name.lowercase()}"

    override fun createPatch() = FlowerPatch(this)
}

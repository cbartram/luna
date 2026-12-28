package game.skill.farming.herb

import game.skill.farming.*
import game.skill.farming.patch.*
import io.luna.game.model.Position

/**
 * Data for herb patches.
 * @author hydrozoa
 */
enum class HerbPatchLocation(override val objectId: Int,
                             override val shifts: Int,
                             override val position: Position? = null,
                             val diseaseFree: Boolean = false) : PatchLocation {
    FALADOR(8150, 0),
    CATHERBY(8151, 8),
    ARDOUGNE(8152, 16),
    PORT_PHATASMYS(8153, 24, Position(3605, 3529)),

    // The patch on the roof of the Troll Stronghold. All four bytes of the varp are taken, so it has the object and the
    // byte of the Port Phasmatys patch, which is never in view together with it.
    TROLLHEIM(8153, 24, Position(2826, 3694), diseaseFree = true),
    ;

    override val varpId = Farming.HERB_PATCH_VARP

    override val key = "herb_${name.lowercase()}"

    override fun createPatch() = HerbPatch(this)

    companion object {
        private val locations = HerbPatchLocation.values().associateBy(HerbPatchLocation::objectId)
        fun lookup(objectId: Int): HerbPatchLocation? = locations[objectId]
    }
}

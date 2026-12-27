package game.skill.farming.tree

import game.skill.farming.*
import game.skill.farming.patch.*
import io.luna.game.model.Position

/**
 * Data for tree patches. Every patch object is drawn from one byte of [Farming.TREE_PATCH_VARP] (varbits 700 to 703).
 *
 * @author hydrozoa
 */
enum class TreePatchLocation(override val objectId: Int,
                             override val shifts: Int,
                             override val position: Position? = null) : PatchLocation {
    TAVERLEY(8388, 0),
    FALADOR(8389, 8),
    VARROCK(8390, 16),
    LUMBRIDGE(8391, 24, Position(3192, 3230)),

    /**
     * Shares the object and the state bits of [LUMBRIDGE]. Its object is placed by [game.skill.farming.AddedPatches].
     */
    GNOME_STRONGHOLD(8391, 24, Position(2435, 3414)),
    ;

    override val varpId = Farming.TREE_PATCH_VARP

    override val key = "tree_${name.lowercase()}"

    override fun createPatch() = TreePatch(this)
}

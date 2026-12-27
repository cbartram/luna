package game.skill.farming.fruitTree

import game.skill.farming.*
import game.skill.farming.patch.*
import io.luna.game.model.Position

/**
 * Data for fruit tree patches. Every patch object is drawn from one byte of [Farming.FRUIT_TREE_PATCH_VARP] (varbits 704 to
 * 707).
 *
 * @author hydrozoa
 */
enum class FruitTreePatchLocation(override val objectId: Int,
                                  override val shifts: Int,
                                  override val position: Position? = null) : PatchLocation {
    GNOME_STRONGHOLD(7962, 0),
    GNOME_VILLAGE(7963, 8),
    BRIMHAVEN(7964, 16, Position(2764, 3212)),
    CATHERBY(7965, 24),

    /**
     * Shares the object and the state bits of [BRIMHAVEN]. Its object is placed by [game.skill.farming.AddedPatches].
     */
    LLETYA(7964, 16, Position(2346, 3161)),
    ;

    override val varpId = Farming.FRUIT_TREE_PATCH_VARP

    override val key = "fruit_tree_${name.lowercase()}"

    override fun createPatch() = FruitTreePatch(this)
}

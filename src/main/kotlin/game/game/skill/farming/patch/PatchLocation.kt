package game.skill.farming.patch

import io.luna.game.model.Position

import game.skill.farming.allotment.*
import game.skill.farming.herb.*

/**
 * The location of a farming patch, implemented by the location enums of each patch type such as
 * [AllotmentPatchLocation] and [HerbPatchLocation].
 *
 * @author hydrozoa
 */
interface PatchLocation {

    /**
     * The id of the patch object, a multiloc drawn from this patch's bits of [varpId].
     */
    val objectId: Int

    /**
     * Where this patch's object stands, set for both patches of an object id that two patches share. Each of them uses
     * the same bits of [varpId], so a player is shown and interacts with the one nearest to them. `null` if the object
     * id is this patch's own. See [Farming.locationFor].
     */
    val position: Position?
        get() = null

    /**
     * The id of the varp holding the state of this patch.
     */
    val varpId: Int

    /**
     * How far this patch's byte is shifted left within [varpId].
     */
    val shifts: Int

    /**
     * The unique key this patch is saved under.
     */
    val key: String

    /**
     * Creates a new, fully weeded patch at this location.
     */
    fun createPatch(): FarmingPatch
}

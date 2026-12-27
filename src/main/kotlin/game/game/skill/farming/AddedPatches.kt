package game.skill.farming

import api.predef.*
import api.predef.ext.*
import game.skill.farming.fruitTree.FruitTreePatchLocation
import game.skill.farming.patch.PatchLocation
import game.skill.farming.toolLeprechaun.CropNoting.TOOL_LEPRECHAUN_ID
import game.skill.farming.tree.TreePatchLocation
import io.luna.game.model.Position
import io.luna.game.model.World

/**
 * The patches that the map of the cache does not have. Each one uses the object of another patch of its kind, far enough
 * away that the two are never in view together, see [PatchLocation.position].
 *
 * The scenery standing where Old School has the patch and its leprechaun is removed first. A patch is left out if any of
 * that scenery is not there, because the map is then not the one these tiles were chosen on.
 *
 * @author cbartram
 */
object AddedPatches {

    /**
     * The id of the gardener at the added patches.
     */
    const val GARDENER_ID = 2328

    /**
     * An object of the map that a patch or its leprechaun stands on.
     */
    data class Scenery(val id: Int, val position: Position)

    /**
     * A patch to add.
     *
     * @property location The patch.
     * @property scenery The objects to remove.
     * @property gardener The tile of its gardener.
     * @property leprechaun The tile of its tool leprechaun.
     * @property canopy The object of the tree's crown on the plane above, for patches that have one.
     */
    data class Site(val location: PatchLocation,
                    val scenery: List<Scenery>,
                    val gardener: Position,
                    val leprechaun: Position,
                    val canopy: Int? = null)

    /**
     * Every added patch. The positions of the patches and leprechauns are those of the wiki.
     */
    val SITES = listOf(
        Site(location = TreePatchLocation.GNOME_STRONGHOLD,
             scenery = listOf(Scenery(1281, Position(2435, 3414))), // Oak
             gardener = Position(2436, 3413),
             leprechaun = Position(2439, 3414),
             canopy = 8387),
        Site(location = FruitTreePatchLocation.LLETYA,
             scenery = listOf(Scenery(3896, Position(2346, 3161)), // Plants
                              Scenery(3895, Position(2347, 3160)),
                              Scenery(3886, Position(2346, 3164))), // Tree
             gardener = Position(2345, 3162),
             leprechaun = Position(2346, 3164))
    )

    /**
     * Places every patch of [SITES] in [world], with its gardener and leprechaun.
     */
    fun place(world: World) {
        for (site in SITES) {
            val found = site.scenery.map { scenery ->
                world.objects.findAll(scenery.position).filter { it.id == scenery.id }.findFirst().orElse(null)
            }
            if (found.any { it == null }) {
                logger.warn("The farming patch {} is left out, the map does not have the expected objects there.",
                            site.location.key)
                continue
            }
            found.forEach { world.removeObject(it!!) }

            val position = checkNotNull(site.location.position)
            world.addObject(site.location.objectId, position)
            site.canopy?.let { world.addObject(it, Position(position.x - 2, position.y - 2, position.z + 1)) }
            world.addNpc(GARDENER_ID, site.gardener.x, site.gardener.y, site.gardener.z)
            world.addNpc(TOOL_LEPRECHAUN_ID, site.leprechaun.x, site.leprechaun.y, site.leprechaun.z)
        }
    }
}

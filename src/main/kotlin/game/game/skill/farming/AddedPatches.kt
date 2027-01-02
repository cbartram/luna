package game.skill.farming

import api.predef.*
import api.predef.ext.*
import game.skill.farming.allotment.AllotmentPatchLocation
import game.skill.farming.flower.FlowerPatchLocation
import game.skill.farming.fruitTree.FruitTreePatchLocation
import game.skill.farming.patch.PatchLocation
import game.skill.farming.toolLeprechaun.CropNoting.TOOL_LEPRECHAUN_ID
import game.skill.farming.tree.TreePatchLocation
import io.luna.game.model.Position
import io.luna.game.model.World

/**
 * The patches that the map of the cache does not have, or only has as scenery without a state. Each one uses the object
 * of another patch of its kind, far enough away that the two are never in view together, see [PatchLocation.position].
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
     * @property gardener The tile of its gardener, or `null` if nobody has to be added for it.
     * @property leprechaun The tile of its tool leprechaun, or `null` if nobody has to be added for it.
     * @property canopy The object of the tree's crown on the plane above, for patches that have one.
     * @property drawnByScenery Whether the scenery is the patch itself, drawn without a state. The object of the patch
     *   then takes the tile and direction of every piece of it, instead of standing on [PatchLocation.position] only.
     */
    data class Site(val location: PatchLocation,
                    val scenery: List<Scenery>,
                    val gardener: Position? = null,
                    val leprechaun: Position? = null,
                    val canopy: Int? = null,
                    val drawnByScenery: Boolean = false)

    /**
     * The object that the map of Prifddinas draws every tile of an allotment with.
     */
    private const val PRIFDDINAS_ALLOTMENT = 8576

    /**
     * The object that the map of Prifddinas draws the flower patch with.
     */
    private const val PRIFDDINAS_FLOWER_PATCH = 15899

    /**
     * The tiles of an allotment of Prifddinas: a strip of six by two tiles, and a block of two by two tiles beside its
     * western end.
     */
    private fun allotment(stripY: Int, blockY: Int): List<Scenery> {
        val strip = (2264..2269).flatMap { x -> listOf(Position(x, stripY), Position(x, stripY + 1)) }
        val block = (2264..2265).flatMap { x -> listOf(Position(x, blockY), Position(x, blockY + 1)) }
        return (strip + block).map { Scenery(PRIFDDINAS_ALLOTMENT, it) }
    }

    /**
     * Every added patch. The positions of the patches and leprechauns are those of the wiki. Prifddinas has its patches
     * where the map draws them, and its gardener Oswallt and its leprechaun are among the NPC spawns.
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
             leprechaun = Position(2346, 3164)),
        Site(location = AllotmentPatchLocation.PRIFDDINAS_NORTH,
             scenery = allotment(stripY = 3351, blockY = 3349),
             drawnByScenery = true),
        Site(location = AllotmentPatchLocation.PRIFDDINAS_SOUTH,
             scenery = allotment(stripY = 3343, blockY = 3345),
             drawnByScenery = true),
        Site(location = FlowerPatchLocation.PRIFDDINAS,
             scenery = listOf(Scenery(PRIFDDINAS_FLOWER_PATCH, Position(2268, 3347))),
             drawnByScenery = true)
    )

    /**
     * Places every patch of [SITES] in [world], with its gardener and leprechaun.
     */
    fun place(world: World) {
        for (site in SITES) {
            val found = site.scenery.mapNotNull { scenery ->
                world.objects.findAll(scenery.position).filter { it.id == scenery.id }.findFirst().orElse(null)
            }
            if (found.size != site.scenery.size) {
                logger.warn("The farming patch {} is left out, the map does not have the expected objects there.",
                            site.location.key)
                continue
            }
            found.forEach { world.removeObject(it) }

            val position = checkNotNull(site.location.position)
            if (site.drawnByScenery) {
                found.forEach { world.addObject(site.location.objectId, it.position, direction = it.direction) }
            } else {
                world.addObject(site.location.objectId, position)
            }
            site.canopy?.let { world.addObject(it, Position(position.x - 2, position.y - 2, position.z + 1)) }
            site.gardener?.let { world.addNpc(GARDENER_ID, it.x, it.y, it.z) }
            site.leprechaun?.let { world.addNpc(TOOL_LEPRECHAUN_ID, it.x, it.y, it.z) }
        }
    }
}

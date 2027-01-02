package game.content.obor

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.killcount.CountedBoss
import game.content.giantLairs.GiantLair
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The lair of Obor behind the gate in the western wall of the hill giants of Edgeville.
 *
 * Players arrive on a ledge where he leaves them alone, and climb down the rocks to fight him.
 *
 * @author cbartram
 */
object OborLair : GiantLair() {

    const val GIANT_KEY = 8219
    const val CLUB = 8220

    /**
     * How often a hill giant gives the key, elsewhere and in the Wilderness.
     */
    const val KEY_RATE = 1.0 / 128
    const val WILDERNESS_KEY_RATE = 1.0 / 64

    /**
     * The rows of the real lair at the top and at the bottom of the rocks.
     */
    const val TOP = 9807
    const val BOTTOM = 9804

    override val southWest = Position(3080, 9792)
    override val northEast = Position(3103, 9823)
    override val arrival = Position(3091, 9815)
    override val outside = Position(3095, 9832)

    override val boss = CountedBoss.OBOR
    override val npc get() = ImportedNpcs.npc(7416)
    override val spawn = Position(3092, 9799)
    override val key = GIANT_KEY
    override val openChest get() = ImportedObjects.number(56381)
    override val chestMessage = "You hear heavy footsteps..."

    override var Player.gateUnlocked by Attr.boolean().persist("obor_gate_unlocked")

    override fun isSafe(real: Position): Boolean = real.y > BOTTOM
}

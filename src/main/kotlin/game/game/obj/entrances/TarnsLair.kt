package game.obj.entrances

import game.obj.crossings.CrossingMove
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.game.model.`object`.GameObject

/**
 * The parts of Tarn's Lair that [Entrance] does not hold: the jumps between its pillars and ledges, the door of Tarn's
 * own room and the roving banker. The floor and wall traps of the lair are scenery.
 *
 * @author cbartram
 */
object TarnsLair {

    /**
     * The passage into Tarn's own room, which is not open yet.
     */
    const val TARN_DOOR = 16129

    /**
     * The banker Odovacar.
     */
    const val BANKER = 8133

    /**
     * What Odovacar takes each time he opens a bank.
     */
    const val FEE = 100

    /**
     * The skeleton that casts spells.
     */
    const val SKELETON_MAGE = 6441

    /**
     * The stairs of the lair, which lead where [Entrance] says.
     */
    val STAIRS = listOf(17098, 18973)

    /**
     * How near a pillar or ledge a player has to be to jump to it.
     */
    val POLICY = InteractionPolicy(InteractionType.DISTANCE, 2)

    /**
     * One jump, onto the object numbered [id] on [to].
     */
    class Jump(val id: Int, val from: Position, val to: Position)

    /**
     * Every jump, by the Old School number of the pillar or ledge that is clicked.
     */
    val JUMPS = listOf(
        Jump(20561, Position(3148, 4595, 1), Position(3150, 4595, 1)),
        Jump(20557, Position(3144, 4576, 2), Position(3144, 4574, 2)),
        Jump(20568, Position(3144, 4574, 2), Position(3144, 4572, 2)),
        Jump(20557, Position(3144, 4572, 2), Position(3144, 4574, 2)),
        Jump(20569, Position(3144, 4574, 2), Position(3144, 4576, 2)),
        Jump(20541, Position(3184, 4564, 1), Position(3184, 4562, 1)),
        Jump(20540, Position(3184, 4562, 1), Position(3184, 4560, 1)),
        Jump(20558, Position(3184, 4560, 1), Position(3184, 4558, 1)),
        Jump(20540, Position(3184, 4558, 1), Position(3184, 4560, 1)),
        Jump(20541, Position(3184, 4560, 1), Position(3184, 4562, 1)),
        Jump(20559, Position(3184, 4562, 1), Position(3184, 4564, 1)),
        Jump(20542, Position(3150, 4597, 1), Position(3148, 4597, 1)),
        Jump(20560, Position(3148, 4597, 1), Position(3150, 4597, 1)),
        Jump(20543, Position(3148, 4597, 1), Position(3148, 4595, 1)),
        Jump(20542, Position(3148, 4595, 1), Position(3148, 4597, 1)),
        Jump(20544, Position(3148, 4595, 1), Position(3146, 4595, 1)),
        Jump(20543, Position(3146, 4595, 1), Position(3148, 4595, 1)),
        Jump(20545, Position(3146, 4595, 1), Position(3144, 4595, 1)),
        Jump(20544, Position(3144, 4595, 1), Position(3146, 4595, 1)),
        Jump(20546, Position(3144, 4595, 1), Position(3142, 4595, 1)),
        Jump(20545, Position(3142, 4595, 1), Position(3144, 4595, 1)),
        Jump(20562, Position(3142, 4595, 1), Position(3140, 4595, 1)),
        Jump(20546, Position(3140, 4595, 1), Position(3142, 4595, 1)),
        Jump(20547, Position(3144, 4595, 1), Position(3144, 4597, 1)),
        Jump(20548, Position(3144, 4597, 1), Position(3144, 4599, 1)),
        Jump(20563, Position(3144, 4599, 1), Position(3144, 4601, 1)),
        Jump(20548, Position(3144, 4601, 1), Position(3144, 4599, 1)),
        Jump(20547, Position(3144, 4599, 1), Position(3144, 4597, 1)),
        Jump(20545, Position(3144, 4597, 1), Position(3144, 4595, 1)),
        Jump(20549, Position(3180, 4596, 1), Position(3182, 4596, 1)),
        Jump(20564, Position(3182, 4596, 1), Position(3180, 4596, 1)),
        Jump(20550, Position(3180, 4600, 1), Position(3182, 4600, 1)),
        Jump(20565, Position(3182, 4600, 1), Position(3180, 4600, 1)),
        Jump(20550, Position(3184, 4600, 1), Position(3182, 4600, 1)),
        Jump(20551, Position(3182, 4600, 1), Position(3184, 4600, 1)),
        Jump(20552, Position(3184, 4600, 1), Position(3184, 4598, 1)),
        Jump(20551, Position(3184, 4598, 1), Position(3184, 4600, 1)),
        Jump(20553, Position(3184, 4598, 1), Position(3186, 4598, 1)),
        Jump(20552, Position(3186, 4598, 1), Position(3184, 4598, 1)),
        Jump(20554, Position(3186, 4598, 1), Position(3186, 4596, 1)),
        Jump(20553, Position(3186, 4596, 1), Position(3186, 4598, 1)),
        Jump(20555, Position(3186, 4596, 1), Position(3188, 4596, 1)),
        Jump(20554, Position(3188, 4596, 1), Position(3186, 4596, 1)),
        Jump(20566, Position(3188, 4596, 1), Position(3190, 4596, 1)),
        Jump(20555, Position(3190, 4596, 1), Position(3188, 4596, 1)),
        Jump(20556, Position(3190, 4600, 1), Position(3188, 4600, 1)),
        Jump(20567, Position(3188, 4600, 1), Position(3190, 4600, 1)))

    /**
     * Jumps [plr] onto [target], if they stand where a jump to it starts.
     */
    fun jump(plr: Player, target: GameObject) {
        val jump = JUMPS.firstOrNull {
            it.from == plr.position && it.to == target.position && ImportedObjects.number(it.id) == target.id
        }
        if (jump == null) {
            plr.sendMessage("You can't jump there from here.")
            return
        }
        plr.submitAction(CrossingMove.JUMP.start(plr, jump.from, jump.to))
    }
}

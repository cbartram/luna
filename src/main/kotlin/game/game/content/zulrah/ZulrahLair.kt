package game.content.zulrah

import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.zulrah.ZulrahFight
import game.combat.npcHooks.zulrah.ZulrahRotation
import game.content.privateLair.LairController
import game.content.privateLair.LairCopy
import game.content.privateLair.PrivateLair
import game.obj.crossings.ImportedObjects
import game.obj.entrances.SacrificialBoat
import io.luna.game.model.Position
import io.luna.game.model.mob.Player

/**
 * Zulrah's shrine, of which every player gets a copy. She rises as soon as the player goes on from the words that greet
 * them. There is no door: players leave by killing her and reading the scroll that she leaves, by a teleport, by logging
 * out, or dead.
 *
 * @author cbartram
 */
object ZulrahLair : PrivateLair() {

    /**
     * The scroll that lies on the shrine after she died.
     */
    val SCROLL: Int by lazy { ImportedObjects.number(11701) }

    // The water around the shrine reaches as far as anybody sees.
    override val southWest = Position(2216, 3016)
    override val northEast = Position(2319, 3119)
    override val planes = 0..1
    override val arrival = SacrificialBoat.SHRINE
    override val outside = SacrificialBoat.PIER

    private val fights = HashMap<LairCopy, ZulrahFight>()

    /**
     * The rotations that staff chose for their next fight.
     */
    private val nextRotation = HashMap<Player, ZulrahRotation>()

    /**
     * Returns the fight that [player] is in, or `null` if they are not on a shrine of their own.
     */
    fun fightOf(player: Player): ZulrahFight? = LairCopy.of(player)?.let { fights[it] }

    /**
     * Takes [player] to the shrine, where Zulrah starts with [rotation].
     */
    fun open(player: Player, rotation: ZulrahRotation): LairCopy {
        nextRotation[player] = rotation
        return open(player)
    }

    override fun controller(player: Player, copy: LairCopy): LairController = ZulrahController(player, copy)

    override fun entered(copy: LairCopy, player: Player) {
        val fight = ZulrahFight(player, copy::inside, firstRotation = nextRotation.remove(player)) { leaveScroll(copy, player) }
        fights[copy] = fight
        player.newDialogue()
            .text("The priestess rows you to Zulrah's shrine,", "then hurriedly paddles away.")
            .open()
        world.schedule(1) { task ->
            when {
                copy.isClosed -> task.cancel()
                !player.overlays.hasWindow() -> {
                    task.cancel()
                    fight.start()
                }
            }
        }
    }

    override fun closed(copy: LairCopy) {
        fights.remove(copy)?.abandon()
    }

    /**
     * Leaves the scroll that leads back to Zul-Andra on the shrine, where [player] killed her.
     */
    private fun leaveScroll(copy: LairCopy, player: Player) {
        if (copy.isClosed) return
        val tile = listOf(arrival, arrival.translate(1, 0)).map(copy::inside).first { it != player.position }
        world.addObject(SCROLL, tile)
    }
}

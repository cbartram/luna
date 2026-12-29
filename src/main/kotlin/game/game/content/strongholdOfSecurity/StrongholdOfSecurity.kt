package game.content.strongholdOfSecurity

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.predef.*
import api.predef.ext.*
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueQueueBuilder
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.game.model.`object`.GameObject

/**
 * The doors, portals and rewards of the Stronghold of Security. Each character claims the reward of a floor once.
 *
 * @author cbartram
 */
object StrongholdOfSecurity {

    /** The boots that the Cradle of Life gives, as often as they are asked for. */
    const val FANCY_BOOTS = 8002
    const val FIGHTING_BOOTS = 8003

    private const val COINS = 995

    /** The doors of all floors. The two doors between two rooms mirror each other, so they can differ. */
    private val doorIds by lazy { StrongholdFloor.entries.flatMap { it.doors }.map { ImportedObjects.number(it) }.toSet() }

    /** How far apart the two doors between two rooms can be. */
    private val PARTNER = 2..4

    /** The longest line that a head can say. */
    private const val LINE = 55

    private var Player.vaultClaimed by Attr.boolean().persist("stronghold_vault_of_war")
    private var Player.catacombClaimed by Attr.boolean().persist("stronghold_catacomb_of_famine")
    private var Player.pitClaimed by Attr.boolean().persist("stronghold_pit_of_pestilence")
    private var Player.sepulchreClaimed by Attr.boolean().persist("stronghold_sepulchre_of_death")

    fun claimed(plr: Player, floor: StrongholdFloor) = when (floor) {
        StrongholdFloor.VAULT_OF_WAR -> plr.vaultClaimed
        StrongholdFloor.CATACOMB_OF_FAMINE -> plr.catacombClaimed
        StrongholdFloor.PIT_OF_PESTILENCE -> plr.pitClaimed
        StrongholdFloor.SEPULCHRE_OF_DEATH -> plr.sepulchreClaimed
    }

    private fun claim(plr: Player, floor: StrongholdFloor) = when (floor) {
        StrongholdFloor.VAULT_OF_WAR -> plr.vaultClaimed = true
        StrongholdFloor.CATACOMB_OF_FAMINE -> plr.catacombClaimed = true
        StrongholdFloor.PIT_OF_PESTILENCE -> plr.pitClaimed = true
        StrongholdFloor.SEPULCHRE_OF_DEATH -> plr.sepulchreClaimed = true
    }

    /**
     * The other side of [door] from [from], and whether [from] is between the two doors that part two rooms.
     * [objectsOn] gives the objects of a tile.
     */
    fun passage(door: GameObject, from: Position,
                objectsOn: (Position) -> List<GameObject> = ::objects): Pair<Position, Boolean> {
        val rotation = door.direction.id
        val alongY = rotation % 2 == 1
        val position = door.position
        // The door stands on the line between the tiles at edge - 1 and edge.
        val edge = if (alongY) position.y + (if (rotation == 1) 1 else 0) else position.x + (if (rotation == 2) 1 else 0)
        val high = (if (alongY) from.y else from.x) >= edge
        val target = if (high) edge - 1 else edge
        val to = if (alongY) Position(position.x, target, position.z) else Position(target, position.y, position.z)
        val partnerHigh = PARTNER.firstNotNullOfOrNull {
            when {
                hasDoor(door, alongY, edge + it, objectsOn) -> true
                hasDoor(door, alongY, edge - it, objectsOn) -> false
                else -> null
            }
        }
        return to to (partnerHigh == high)
    }

    private fun objects(tile: Position): List<GameObject> = world.objects.findAll(tile).toList()

    /** Whether a door like [door] stands on the line at [edge], level with it. */
    private fun hasDoor(door: GameObject, alongY: Boolean, edge: Int,
                        objectsOn: (Position) -> List<GameObject>): Boolean {
        val position = door.position
        // It belongs to the tile on one side of the line or the other.
        return listOf(edge - 1 to (if (alongY) 1 else 2), edge to (if (alongY) 3 else 0)).any { (line, rotation) ->
            val tile = if (alongY) Position(position.x, line, position.z) else Position(line, position.y, position.z)
            objectsOn(tile).any { it.id in doorIds && it.direction.id == rotation }
        }
    }

    /**
     * Takes [plr] through [door]. On the way into a room, the door may ask a question first.
     */
    fun open(plr: Player, floor: StrongholdFloor, door: GameObject) {
        val from = plr.position
        val (to, between) = passage(door, from)
        if (between && plr !is Bot && !claimed(plr, floor) && rand().nextBoolean()) {
            ask(plr, floor, from, to)
        } else {
            plr.move(to)
        }
    }

    private fun ask(plr: Player, floor: StrongholdFloor, from: Position, to: Position) {
        val question = SecurityQuestions.ALL[rand().nextInt(SecurityQuestions.ALL.size)]
        val answers = question.answers.toList().shuffled()
        val dialogue = plr.newDialogue().say(floor, question.text)
        fun choose(answer: SecurityQuestions.Answer): (Player) -> Unit = { reply(it, floor, answer, from, to) }
        if (answers.size == 2) {
            dialogue.options(answers[0].text, choose(answers[0]), answers[1].text, choose(answers[1]))
        } else {
            dialogue.options(answers[0].text, choose(answers[0]), answers[1].text, choose(answers[1]),
                             answers[2].text, choose(answers[2]))
        }
        dialogue.open()
    }

    private fun reply(plr: Player, floor: StrongholdFloor, answer: SecurityQuestions.Answer, from: Position,
                      to: Position) {
        plr.newDialogue().say(floor, answer.reply).then {
            if (it.position != from) {
                return@then
            }
            if (answer.correct) it.move(to) else ask(it, floor, from, to)
        }.open()
    }

    /** Lets the face of the doors say [text], on as many pages as it needs. */
    private fun DialogueQueueBuilder.say(floor: StrongholdFloor, text: String): DialogueQueueBuilder {
        val lines = ArrayList<String>()
        var line = ""
        for (word in text.split(" ")) {
            if (line.isNotEmpty() && line.length + word.length >= LINE) {
                lines += line
                line = word
            } else {
                line = if (line.isEmpty()) word else "$line $word"
            }
        }
        lines += line
        lines.chunked(4).forEach { npc(ImportedNpcs.npc(floor.doorNpc), *it.toTypedArray()) }
        return this
    }

    /**
     * Sends [plr] to the reward of [floor], if they have claimed it before or are strong enough.
     */
    fun usePortal(plr: Player, floor: StrongholdFloor) {
        val level = floor.portalLevel
        if (claimed(plr, floor) || level != null && plr.combatLevel >= level) {
            plr.move(floor.treasureRoom)
            plr.sendMessage("You enter the portal to be whisked through to the treasure room.")
        } else {
            plr.sendMessage("You are not of sufficient experience to take this shortcut.")
        }
    }

    /**
     * Opens the chest of [floor].
     */
    fun openChest(plr: Player, floor: StrongholdFloor) {
        if (floor == StrongholdFloor.SEPULCHRE_OF_DEATH) {
            openCradle(plr)
            return
        }
        if (claimed(plr, floor)) {
            plr.newDialogue().text("You have already claimed your reward from this level.").open()
            return
        }
        val coins = Item(COINS, floor.coins)
        if (!plr.inventory.hasSpaceFor(coins)) {
            plr.newDialogue().text("You need a free inventory slot for your reward.").open()
            return
        }
        claim(plr, floor)
        plr.inventory.add(coins)
        if (floor == StrongholdFloor.PIT_OF_PESTILENCE) {
            plr.skills.resetAll()
        } else {
            restore(plr)
        }
        plr.newDialogue().text("You find ${"%,d".format(java.util.Locale.US, floor.coins)} coins, and you feel refreshed.",
                               "The portal of this level is now open to you.").open()
    }

    private fun openCradle(plr: Player) {
        plr.newDialogue()
            .text("Congratulations adventurer, you have reached the end.",
                  "Choose the pair of boots that you would like.")
            .options("Fancy boots", { giveBoots(it, FANCY_BOOTS) }, "Fighting boots", { giveBoots(it, FIGHTING_BOOTS) })
            .open()
    }

    private fun giveBoots(plr: Player, boots: Int) {
        if (!plr.inventory.hasSpaceFor(Item(boots))) {
            plr.newDialogue().text("You need a free inventory slot for the boots.").open()
            return
        }
        if (!claimed(plr, StrongholdFloor.SEPULCHRE_OF_DEATH)) {
            claim(plr, StrongholdFloor.SEPULCHRE_OF_DEATH)
            restore(plr)
        }
        plr.inventory.add(Item(boots))
        plr.newDialogue().text("You take the boots from the cradle.").open()
    }

    private fun restore(plr: Player) {
        for (skill in listOf(plr.hitpoints, plr.prayer)) {
            if (skill.level < skill.staticLevel) {
                skill.level = skill.staticLevel
            }
        }
    }
}

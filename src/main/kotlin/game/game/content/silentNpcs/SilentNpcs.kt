package game.content.silentNpcs

import api.event.Matcher
import api.predef.*
import game.content.clockTower.ClockTower
import game.content.doricsQuest.DoricsQuest
import game.content.gertrudesCat.GertrudesCat
import game.content.grandTree.GrandTree
import game.content.knightsSword.KnightsSword
import game.content.restlessGhost.RestlessGhost
import game.content.treasureTrails.TrailClues
import game.content.treasureTrails.TrailNavigation
import game.content.treeGnomeVillage.TreeGnomeVillage
import game.skill.crafting.hideTanning.TanInterface
import io.luna.game.event.impl.NpcClickEvent.NpcFirstClickEvent
import io.luna.game.event.impl.NpcClickEvent.NpcSecondClickEvent
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.dialogue.Expression

/**
 * Gives an NPC that has a talk option, but no dialogue of its own, one short polite line.
 *
 * An NPC has a dialogue of its own when a script registers a click on its id, when it is a tanner or when a treasure
 * trail talks to it. The line is chosen by the NPC id, so the same NPC always says the same thing.
 *
 * @author cbartram
 */
object SilentNpcs {

    /** The menu options that this covers. The client sends them as the first and second NPC click. */
    val OPTIONS = listOf(0, 2)

    /** NPCs that the treasure trail click handler gives their dialogue. */
    private val TRAIL_DIALOGUES = setOf(TreeGnomeVillage.BOLREN, ClockTower.KOJO, DoricsQuest.DORIC,
        KnightsSword.SQUIRE, GrandTree.HAZELMERE_NPC, GertrudesCat.WILOUGH)

    /** Stand animations of the human skeleton, whose chat heads take the human talking animation. */
    private val HUMAN_STANDS = setOf(808, 813)

    private val LINES = listOf("Hello there.", "Good day to you.", "I'm afraid I can't stop to talk right now.",
        "Sorry, I'm rather busy at the moment.", "Nice to see a friendly face around here.")
    private val GUARD_LINES = listOf("Move along, please.", "Stay out of trouble.",
        "I can't chat while I'm on duty.")
    private val UNDEAD_LINES = listOf("Uuuurgh...", "Grrrraargh...")
    private const val UNNAMED_LINE = "It doesn't seem to want to talk."
    private const val GHOST_MOAN = "Woooo... woooooo..."
    private const val GHOST_LINE = "Leave me be, traveller. I have nothing to tell you."
    private val ANIMAL_LINES = mapOf("camel" to "Hrrrmph.", "cat" to "Meow.", "cow" to "Moo.", "dog" to "Woof!",
        "frog" to "Ribbit.", "monkey" to "Ook ook!", "sheep" to "Baa!")

    /**
     * The NPC that speaks for [definition] when its menu [option] is a talk option, or `null` when it is not. A
     * definition that only shows other NPCs is spoken for by the first of them that can be talked to.
     */
    fun speaker(definition: NpcDefinition, option: Int): NpcDefinition? {
        val action = action(definition, option)
        if (action != null) return definition.takeIf { isTalk(action) }
        val shown = definition.varpDef?.childIdList.orEmpty()
            .mapNotNull { if (it < 0) null else NpcDefinition.ALL.get(it).orElse(null) }
        if (shown.any { child -> action(child, option)?.let { !isTalk(it) } == true }) return null
        return shown.firstOrNull { child -> action(child, option) != null }
    }

    private fun action(definition: NpcDefinition, option: Int): String? =
        definition.actions.getOrNull(option)?.takeUnless { it == "null" }

    private fun isTalk(action: String) = action.startsWith("talk", ignoreCase = true)

    /** Whether something other than a script click handler gives this NPC id its dialogue. */
    private fun answeredElsewhere(id: Int, option: Int) =
        id in TanInterface.TANNER_IDS || option == 0 && id in TRAIL_DIALOGUES

    /** Whether clicking menu [option] of [npc] would otherwise leave [player] without an answer. */
    fun isSilent(player: Player, npc: Npc, option: Int): Boolean {
        if (speaker(npc.def(), option) == null || answeredElsewhere(npc.id, option)) return false
        if (option == 0) {
            if (Matcher.get<NpcFirstClickEvent, Int>().has(NpcFirstClickEvent(player, npc))) return false
            // A held clue, or a part of the navigation lessons, is what the NPC talks about instead.
            if (TrailClues.all.any { it.npcId == npc.id && player.inventory.contains(it.id) }) return false
            return !TrailNavigation.answers(player, npc.id)
        }
        return !Matcher.get<NpcSecondClickEvent, Int>().has(NpcSecondClickEvent(player, npc))
    }

    /** The line that the NPC of [definition] says. [ghostSpeech] is whether the listener understands ghosts. */
    fun line(definition: NpcDefinition, ghostSpeech: Boolean): String {
        val words = definition.name.lowercase().split(' ')
        val animal = ANIMAL_LINES[words.last()]
        return when {
            animal != null -> animal
            "ghost" in words -> if (ghostSpeech) GHOST_LINE else GHOST_MOAN
            "zombie" in words || "skeleton" in words -> pick(UNDEAD_LINES, definition.id())
            "guard" in words || "soldier" in words -> pick(GUARD_LINES, definition.id())
            else -> pick(LINES, definition.id())
        }
    }

    private fun pick(lines: List<String>, id: Int) = lines[id % lines.size]

    /**
     * The chat head animation of [definition]. Only people move their mouth, as the human animation bends every other
     * head out of shape.
     */
    fun animation(definition: NpcDefinition): Int {
        val words = definition.name.lowercase().split(' ')
        return if (definition.standAnimationId in HUMAN_STANDS && "ghost" !in words)
            Expression.DEFAULT.ids[0] else -1
    }

    /** Says the line of [npc] to [player] and turns the NPC to them, unless it is busy fighting. */
    fun talk(player: Player, npc: Npc, option: Int) {
        val speaker = speaker(npc.def(), option) ?: return
        if (!npc.combat.inCombat()) npc.interact(player)
        val dialogue = player.newDialogue()
        // A definition without a name would head the chat box with "null".
        if (speaker.name == "null") {
            dialogue.text(UNNAMED_LINE).open()
        } else {
            val ghostSpeech = player.equipment.contains(RestlessGhost.AMULET)
            dialogue.npc(speaker.id(), animation(speaker), line(speaker, ghostSpeech)).open()
        }
    }

    /**
     * The NPC types on the map that have a talk option and no dialogue, with their number of spawns, most met first.
     */
    fun silentSpawns(npcs: Iterable<Npc>): List<Pair<NpcDefinition, Int>> {
        val handled = listOf(Matcher.get<NpcFirstClickEvent, Int>().keys(), Matcher.get<NpcSecondClickEvent, Int>().keys())
        return npcs.groupBy { it.id }.values.mapNotNull { spawns ->
            val definition = spawns.first().def()
            val speaker = OPTIONS.indices.firstNotNullOfOrNull { index ->
                val option = OPTIONS[index]
                speaker(definition, option)?.takeIf {
                    definition.id() !in handled[index] && !answeredElsewhere(definition.id(), option)
                }
            }
            speaker?.let { it to spawns.size }
        }.sortedWith(compareByDescending<Pair<NpcDefinition, Int>> { it.second }.thenBy { it.first.name })
    }
}

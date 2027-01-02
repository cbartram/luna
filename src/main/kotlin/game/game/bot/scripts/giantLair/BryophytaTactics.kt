package game.bot.scripts.giantLair

import api.bot.boss.BossTarget
import api.bot.zone.SubZone
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.giantLair.GiantLairTactics.KeyCamp
import game.combat.npcHooks.bryophyta.BryophytaAttack
import game.combat.npcHooks.bryophyta.BryophytaFight
import game.combat.npcHooks.bryophyta.GrowthlingCut
import game.content.bryophyta.BryophytaLair
import game.obj.crossings.ImportedObjects
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot

/**
 * How bots fight Bryophyta. They cut her growthlings down first, and those with a bow or a spell stay out of reach of her
 * arms, because she never takes a step.
 *
 * @author cbartram
 */
object BryophytaTactics : GiantLairTactics {

    private const val MOSS_GIANT = "Moss giant"

    private val LOG_PILE = ImportedObjects.number(32536)

    override val target = BossTarget.BRYOPHYTA
    override val lair = BryophytaLair
    override val gates = setOf(ImportedObjects.number(32534))
    override val exits = setOf(ImportedObjects.number(32535))
    override val chests = setOf(ImportedObjects.number(56378))
    override val tools = GrowthlingCut.TOOLS

    override val camps = listOf(
        KeyCamp(SubZone.VARROCK_SEWERS, MOSS_GIANT, 50, 1.0 / 150),
        KeyCamp(SubZone.MOSS_GIANT_ISLAND, MOSS_GIANT, 50, 1.0 / 150),
        KeyCamp(SubZone.BRIMHAVEN_MOSS_GIANTS_WEST, MOSS_GIANT, 65, 1.0 / 150),
        KeyCamp(SubZone.WILDERNESS_MOSS_GIANTS, MOSS_GIANT, 65, 1.0 / 100))

    /**
     * Takes the axe out of the log pile, unless the bot has brought one.
     */
    override suspend fun arrive(script: GiantLairBotScript): Boolean {
        if (GrowthlingCut.hasTool(script.bot)) return true
        script.click(1, setOf(LOG_PILE)) { GrowthlingCut.hasTool(script.bot) }
        return GrowthlingCut.hasTool(script.bot)
    }

    override suspend fun react(script: GiantLairBotScript, giant: Npc): Boolean {
        val bot = script.bot
        val growthling = BryophytaFight.of(giant).growthlings()
            .minByOrNull { it.position.computeLongestDistance(bot.position) }
        if (growthling != null) {
            cut(script, growthling)
            return true
        }
        if (script.purpose != BotGearPurpose.MELEE && BryophytaAttack.isInReach(giant, bot)) {
            // With a wall behind it, the bot fights on where it stands.
            return script.stepAwayFrom(giant) || !bot.walking.isEmpty
        }
        return false
    }

    override fun useLoot(bot: Bot) = InfuseStaffBotScript.plan(bot)

    /**
     * Kills [growthling] with the axe in the hand, or with the one in the inventory.
     */
    private suspend fun cut(script: GiantLairBotScript, growthling: Npc) {
        if (GrowthlingCut.wieldsTool(script.bot)) {
            script.attack(growthling)
            return
        }
        val tool = GrowthlingCut.TOOLS.firstOrNull { script.bot.inventory.contains(it) }
        if (tool == null) arrive(script) else script.use(tool, growthling)
    }
}

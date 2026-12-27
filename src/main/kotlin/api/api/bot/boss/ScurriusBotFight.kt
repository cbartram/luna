package api.bot.boss

import api.bot.Suspendable.waitFor
import api.bot.action.CombatLoadout
import api.bot.zone.SubZone
import api.predef.*
import game.combat.npcHooks.scurrius.FoodPileMeal
import game.combat.npcHooks.scurrius.Scurrius
import game.obj.entrances.ScurriusLair
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot fights Scurrius: it steps out of the shadows of falling bricks, eats from the piles of food while it can, and
 * kills the rats that bite it before it goes on with him. The prayer follows what he throws, see
 * [api.bot.action.prayer.MonsterStyles.watch].
 *
 * @property bot The bot in the fight.
 * @property group Whether other bots share the fight, which lowers what each of them needs.
 * @author cbartram
 */
internal class ScurriusBotFight(private val bot: Bot, private val group: Boolean) : BossFight {

    companion object {

        /**
         * The share of its hitpoints below which a bot goes to a pile of food.
         */
        const val PILE_HEALTH = 0.6

        /**
         * How near a rat has to be that a bot turns to, in tiles.
         */
        const val RAT_REACH = 2

        /**
         * How far a bot steps to get out of a shadow, in tiles.
         */
        private const val STEP = 2

        /**
         * How far away a bot sees a pile of food, in tiles, which is anywhere in the lair.
         */
        private const val PILE_DISTANCE = 20

        /**
         * How often the most and the least dexterous bots do not see a shadow in time.
         */
        private val OVERLOOKS = 0.05..0.25

        /**
         * Returns the tile next to [from] that is out of the [shadows]. Among those it is one that the bot can go on
         * fighting [boss] from, which a tile at one of his corners is not.
         */
        fun refuge(from: Position, shadows: Set<Position>, boss: Position?): Position? {
            fun away(tile: Position) = boss?.computeFootprintDistance(tile, 3, 1) ?: 0
            fun atCorner(tile: Position) = boss != null && tile.x !in boss.x..boss.x + 2 && tile.y !in boss.y..boss.y + 2
            return Scurrius.FLOOR.filter {
                it !in shadows && it.computeLongestDistance(from) in 1..STEP && (boss == null || away(it) > 0)
            }.minWithOrNull(compareBy({ it.computeLongestDistance(from) }, { atCorner(it) }, { away(it) }))
        }
    }

    /**
     * Where the bot stands under a shadow that it has not seen.
     */
    private var overlooked: Position? = null

    override fun canHelp(loadout: CombatLoadout): Boolean = canContinue()

    override fun canContinue(): Boolean = BossFood.carriedHealing(bot, BossTarget.SCURRIUS, group) > 0

    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = npc.id == Scurrius.ID

    override suspend fun react(allowed: () -> Boolean): Boolean {
        if (!ScurriusLair.AREA.contains(bot.position)) return false
        return dodge(allowed) || eatFromPile(allowed) || killRat(allowed)
    }

    private fun endangered(): Boolean = bot.position in Scurrius.shadows() && bot.position != overlooked

    private suspend fun dodge(allowed: () -> Boolean): Boolean {
        val shadows = Scurrius.shadows()
        if (bot.position !in shadows) {
            overlooked = null
            return false
        }
        if (bot.position == overlooked) return false
        val clumsiness = 1.0 - bot.personality.dexterity.coerceIn(0.0, 1.0)
        if (rand(OVERLOOKS.start + clumsiness * (OVERLOOKS.endInclusive - OVERLOOKS.start))) {
            overlooked = bot.position
            return false
        }
        val boss = bot.combat.target as? Npc
        val refuge = refuge(bot.position, shadows, boss?.position) ?: return false
        bot.combat.target = null
        bot.navigator.navigate(refuge, true)
        waitFor(3.seconds) { bot.position !in shadows || !allowed() }
        return true
    }

    private suspend fun eatFromPile(allowed: () -> Boolean): Boolean {
        if (bot.health >= bot.totalHealth * PILE_HEALTH || !FoodPileMeal.ready(bot)) return false
        val piles = ScurriusLair.foodPiles()
        val pile = world.locator.findObjects(bot.position, PILE_DISTANCE) { it.id in piles }
            .minByOrNull { it.position.computeLongestDistance(bot.position) } ?: return false
        bot.combat.target = null
        return bot.actionHandler.interactions.interact(1, pile, FoodPileMeal.REACH) { allowed() && !endangered() }
    }

    private suspend fun killRat(allowed: () -> Boolean): Boolean {
        val rat = world.locator.findNpcs(bot.position, RAT_REACH, true) {
            it.id == Scurrius.RAT && it.isAlive && it.combat.target === bot
        }.minByOrNull { it.position.computeLongestDistance(bot.position) } ?: return false
        val policy = bot.combat.getDefaultAttack(rat).interactionPolicy
        if (!bot.actionHandler.interactions.interact(3, rat, policy) { allowed() && !endangered() }) return false
        waitFor(3.seconds) { !rat.isAlive || endangered() || !allowed() }
        return true
    }
}

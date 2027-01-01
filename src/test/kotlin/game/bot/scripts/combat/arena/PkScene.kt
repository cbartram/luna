package game.bot.scripts.combat.arena

import api.predef.*
import api.predef.ext.*
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles
import io.luna.game.model.mob.bot.brain.BotPkSkill
import org.junit.jupiter.api.AfterEach

/**
 * A stage for tests of single fights, with fighters that leave when the test ends.
 *
 * @author cbartram
 */
internal abstract class PkScene {

    private val fighters = ArrayList<Bot>()

    /**
     * Where the first fighter stands.
     */
    protected val stage by lazy { PkArena.rings[1] }

    protected val rune = PkBracket.HIGH.kit.gear
    protected val hide = mapOf(Equipment.WEAPON to Item(861), Equipment.CHEST to Item(2503), Equipment.LEGS to Item(2497),
        Equipment.HANDS to Item(2491), Equipment.AMMUNITION to Item(892, 100))
    protected val mage = arrayOf(Item(1387), Item(556, 1000), Item(560, 300), Item(4091), Item(4093))

    @AfterEach
    fun leave() {
        PkArena.leave(*fighters.toTypedArray())
        fighters.clear()
        PkArena.tick(3)
    }

    protected fun fighter(kit: PkArena.Kit, offset: Int = 0, skill: Double = MASTER): Bot =
        fighter(kit, offset, BotPkSkill.uniform(skill))

    protected fun fighter(kit: PkArena.Kit, offset: Int, skill: BotPkSkill): Bot =
        PkArena.bot(kit, skill, stage.translate(offset, 0)).also { fighters += it }

    protected fun kit(styles: Styles, gear: Map<Int, Item>, vararg supplies: Item, magic: Int = 1): PkArena.Kit =
        PkArena.Kit(BotPkPreference(Purpose.VALUE, styles, Build.RUNE_HYBRID),
            PkBracket.HIGH.kit.levels + (Skill.MAGIC to magic), gear, supplies.toList())

    /**
     * Lets ticks pass until [done], and returns how many, or fails after [most].
     */
    protected fun until(most: Int, what: String, done: () -> Boolean): Int {
        for (tick in 1..most) {
            PkArena.tick()
            if (done()) return tick
        }
        error("$what did not happen in $most ticks: " + fighters.joinToString { bot ->
            "${bot.username} ${bot.health}hp w${bot.equipment.weapon?.id} ${bot.prayerIcon} " +
                bot.logManager.recentEntries().takeLast(4).map { it.text }
        })
    }

    protected companion object {
        const val LACKLUSTER = 0.15
        const val MASTER = 0.925
    }
}

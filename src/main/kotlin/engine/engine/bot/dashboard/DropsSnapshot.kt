package engine.bot.dashboard

import java.time.Instant

/**
 * What every monster drops and how often. Immutable, so any thread may read it.
 *
 * As JSON, where a property that is `null` is left out:
 * ```
 * {"time": 1797612479645, "multiplier": 5.0,
 *  "items": {"536": {"name": "Dragon bones"}, "1516": {"name": "Yew logs", "noteOf": 1515}},
 *  "shared": [{"name": "Rare drop table", "drops": [{"item": 561, "min": 67, "max": 67, "chance": 0.0234, "roll": 0}]}],
 *  "monsters": [{"name": "King black dragon", "boss": true,
 *                "forms": [{"npcs": [50], "levels": [276], "uniques": [1149], "listed": true, "multiplier": 5.0,
 *                           "drops": [{"item": 1149, "min": 1, "max": 1, "chance": 0.0391, "roll": 2, "normal": 0.00781}],
 *                           "shared": [{"table": 0, "chance": 0.0625}]}]}]}
 * ```
 *
 * @property multiplier How many times as often as normal the unique drops come of every monster without a multiplier of its
 * own.
 * @property items Every item that is in any table, by its id.
 * @property shared The tables that many monsters have in common.
 * @property monsters Every monster with a drop table, by name.
 * @author cbartram
 */
data class DropsSnapshot(val time: Instant,
                         val multiplier: Double,
                         val items: Map<Int, DropItemSnapshot>,
                         val shared: List<SharedDropsSnapshot>,
                         val monsters: List<MonsterDropsSnapshot>)

/**
 * An item in a drop table.
 *
 * @property noteOf The id of the item that this is the bank note of, or `null` if it is no note.
 * @author cbartram
 */
data class DropItemSnapshot(val name: String, val noteOf: Int?)

/**
 * A drop table that many monsters have in common.
 *
 * @property drops What a roll on the table gives, for a player without a Ring of Wealth.
 * @author cbartram
 */
data class SharedDropsSnapshot(val name: String, val drops: List<DropSnapshot>)

/**
 * Every NPC of one name.
 *
 * @property forms Its NPCs by what they drop, from the lowest level up.
 * @author cbartram
 */
data class MonsterDropsSnapshot(val name: String, val boss: Boolean, val forms: List<MonsterFormSnapshot>)

/**
 * The NPCs of one name that drop the same.
 *
 * @property npcs Their ids.
 * @property levels Their combat levels, without those that have none.
 * @property uniques The items that set the monster apart, by their ids in [drops] and [chest].
 * @property listed Whether somebody chose those items. Otherwise they are the ones that no other monster drops.
 * @property multiplier How many times as often as normal those items are set to come. The chances of [drops] are the ones
 * that result. They can fall short of it, because no roll gives more than one item.
 * @property fighters What each player gets who shares the kill without owning its loot, or empty if that is nothing.
 * @property chest What the chest gives that a key opens after a kill, or empty if there is no such chest.
 * @author cbartram
 */
data class MonsterFormSnapshot(val npcs: List<Int>,
                               val levels: List<Int>,
                               val uniques: List<Int>,
                               val listed: Boolean,
                               val multiplier: Double,
                               val drops: List<DropSnapshot>,
                               val shared: List<SharedRollSnapshot>,
                               val fighters: List<DropSnapshot> = emptyList(),
                               val chest: List<DropSnapshot> = emptyList())

/**
 * One item in one amount.
 *
 * @property chance How likely a kill gives it now, from 0 to 1. It is 0 for what is in the table but turned off.
 * @property roll Tells the rolls of a kill apart. A kill gives at most one of the items of a roll that do not always drop.
 * Only the zombies of the random event give several of them at once.
 * @property normal The chance without any multiplier, or `null` if it is the same. Items that are not unique have it where
 * they make room for those that are.
 * @author cbartram
 */
data class DropSnapshot(val item: Int, val min: Int, val max: Int, val chance: Double, val roll: Int,
                        val normal: Double? = null)

/**
 * A roll on a table that many monsters have in common.
 *
 * @property table The place of the table in [DropsSnapshot.shared].
 * @property chance How likely a kill rolls on it, from 0 to 1.
 * @author cbartram
 */
data class SharedRollSnapshot(val table: Int, val chance: Double)

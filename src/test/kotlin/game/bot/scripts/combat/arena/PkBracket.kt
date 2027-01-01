package game.bot.scripts.combat.arena

import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles

/**
 * A usual player killer of each combat bracket, with levels and gear that bots of that bracket have.
 *
 * @author cbartram
 */
internal enum class PkBracket(val label: String, val kit: PkArena.Kit) {

    LOW("3 to 49", PkArena.Kit(
        pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.RUNE_DUELIST),
        levels = levels(attack = 40, strength = 50, defence = 1, hitpoints = 50, ranged = 40, prayer = 31, magic = 1),
        gear = worn(weapon = 1333, head = 1167, chest = 1129, legs = 1095, amulet = 1725, ammunition = Item(888, 100)),
        supplies = listOf(Item(853), Item(1099), Item(1065), Item(113), Item(379, 18)))),

    MIDDLE("50 to 69", PkArena.Kit(
        pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.DRAGON_PURE),
        levels = levels(attack = 60, strength = 70, defence = 1, hitpoints = 68, ranged = 60, prayer = 43, magic = 1),
        gear = worn(weapon = 4587, head = 1167, chest = 1129, legs = 1095, amulet = 1725, ammunition = Item(892, 100)),
        supplies = listOf(Item(5698), Item(861), Item(2495), Item(2489), Item(2440), Item(2434), Item(3144, 2), Item(373, 16)))),

    HIGH("70 to 89", PkArena.Kit(
        pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.RUNE_HYBRID),
        levels = levels(attack = 60, strength = 80, defence = 40, hitpoints = 80, ranged = 70, prayer = 52, magic = 1),
        gear = worn(weapon = 4587, head = 1163, chest = 1127, legs = 1079, amulet = 1704, shield = 1201,
            ammunition = Item(892, 100)),
        supplies = listOf(Item(5698), Item(861), Item(2497), Item(2491), Item(2503), Item(2440), Item(2436),
            Item(2434, 2), Item(3144, 2), Item(385, 15)))),

    TOP("90 and up", PkArena.Kit(
        pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.MAIN),
        levels = levels(attack = 80, strength = 90, defence = 75, hitpoints = 90, ranged = 80, prayer = 70, magic = 1),
        gear = worn(weapon = 4151, head = 1163, chest = 1127, legs = 1079, amulet = 1704, shield = 1201,
            ammunition = Item(892, 100)),
        supplies = listOf(Item(5698), Item(861), Item(2497), Item(2491), Item(2503), Item(2440), Item(2436),
            Item(2434, 2), Item(3144, 2), Item(385, 15))))
}

private fun levels(attack: Int, strength: Int, defence: Int, hitpoints: Int, ranged: Int, prayer: Int, magic: Int) =
    mapOf(Skill.ATTACK to attack, Skill.STRENGTH to strength, Skill.DEFENCE to defence, Skill.HITPOINTS to hitpoints,
        Skill.RANGED to ranged, Skill.PRAYER to prayer, Skill.MAGIC to magic)

private fun worn(weapon: Int, head: Int, chest: Int, legs: Int, amulet: Int, shield: Int? = null, ammunition: Item) =
    listOfNotNull(Equipment.WEAPON to Item(weapon), Equipment.HEAD to Item(head), Equipment.CHEST to Item(chest),
        Equipment.LEGS to Item(legs), Equipment.AMULET to Item(amulet), shield?.let { Equipment.SHIELD to Item(it) },
        Equipment.AMMUNITION to ammunition).toMap()

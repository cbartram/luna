package game.bot.scripts.combat.arena

import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.Spellbook
import io.luna.game.model.mob.bot.brain.BotPkPreference
import io.luna.game.model.mob.bot.brain.BotPkPreference.Build
import io.luna.game.model.mob.bot.brain.BotPkPreference.Purpose
import io.luna.game.model.mob.bot.brain.BotPkPreference.Styles

/**
 * Two usual player killers of each combat bracket, with levels and gear that bots of that bracket have: one in light gear
 * and one in armour or with magic. From level 50 on they bring weapons for special attacks.
 *
 * @author cbartram
 */
internal enum class PkBracket(val label: String, val kits: List<PkArena.Kit>) {

    LOW("3 to 49", listOf(
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.RUNE_DUELIST),
            levels = levels(attack = 40, strength = 50, defence = 1, hitpoints = 50, ranged = 40, prayer = 31, magic = 1),
            gear = worn(weapon = 1333, head = 1167, chest = 1129, legs = 1095, amulet = 1725, ammunition = Item(888, 100)),
            supplies = listOf(Item(853), Item(1099), Item(1065), Item(113), Item(379, 18))),
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_MAGIC, Build.RUNE_HYBRID),
            levels = levels(attack = 40, strength = 40, defence = 30, hitpoints = 44, ranged = 1, prayer = 25, magic = 40),
            gear = worn(weapon = 1333, head = 1161, chest = 1123, legs = 1073, amulet = 1725, shield = 1199),
            supplies = listOf(Item(1387), Item(4091), Item(4093), Item(556, 500), Item(562, 150), Item(555, 60), Item(557, 60),
                Item(561, 40), Item(113), Item(379, 16))))),

    MIDDLE("50 to 69", listOf(
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.DRAGON_PURE),
            levels = levels(attack = 60, strength = 70, defence = 1, hitpoints = 68, ranged = 60, prayer = 43, magic = 1),
            gear = worn(weapon = 4587, head = 1167, chest = 1129, legs = 1095, amulet = 1725, ammunition = Item(892, 100)),
            supplies = listOf(Item(5698), Item(861), Item(2495), Item(2489), Item(2440), Item(2434), Item(3144, 2), Item(373, 16))),
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.TRIBRID, Build.RUNE_HYBRID),
            levels = levels(attack = 50, strength = 55, defence = 40, hitpoints = 55, ranged = 50, prayer = 43, magic = 55),
            gear = worn(weapon = 1333, head = 1163, chest = 1127, legs = 1079, amulet = 1725, shield = 1201,
                ammunition = Item(892, 100)),
            supplies = listOf(Item(4153), Item(861), Item(2499), Item(2493), Item(2487), Item(1385), Item(4091), Item(4093),
                Item(556, 500), Item(560, 150), Item(555, 60), Item(561, 45), Item(113), Item(2434), Item(3144, 2), Item(373, 11))))),

    HIGH("70 to 89", listOf(
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.RUNE_HYBRID),
            levels = levels(attack = 60, strength = 80, defence = 40, hitpoints = 80, ranged = 70, prayer = 52, magic = 1),
            gear = worn(weapon = 4587, head = 1163, chest = 1127, legs = 1079, amulet = 1704, shield = 1201,
                ammunition = Item(892, 100)),
            supplies = listOf(Item(4153), Item(861), Item(2497), Item(2491), Item(2503), Item(2440), Item(2436),
                Item(2434, 2), Item(3144, 2), Item(385, 15))),
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.RANGED_MAGIC, Build.RANGED_TANK),
            levels = levels(attack = 40, strength = 40, defence = 60, hitpoints = 82, ranged = 85, prayer = 52, magic = 80),
            gear = mapOf(Equipment.WEAPON to Item(861), Equipment.CHEST to Item(2503), Equipment.LEGS to Item(2497),
                Equipment.HANDS to Item(2491), Equipment.AMULET to Item(1704), Equipment.AMMUNITION to Item(892, 150)),
            supplies = listOf(Item(1387), Item(4091), Item(4093), Item(556, 900), Item(565, 150), Item(555, 100), Item(557, 100),
                Item(561, 80), Item(2444), Item(2434, 2), Item(3144, 2), Item(385, 13))))),

    TOP("90 and up", listOf(
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_RANGED, Build.MAIN),
            levels = levels(attack = 80, strength = 90, defence = 75, hitpoints = 90, ranged = 80, prayer = 70, magic = 1),
            gear = worn(weapon = 4151, head = 1163, chest = 1127, legs = 1079, amulet = 1704, shield = 1201,
                ammunition = Item(892, 100)),
            supplies = listOf(Item(5698), Item(4153), Item(861), Item(2497), Item(2491), Item(2503), Item(2440), Item(2436),
                Item(2434, 2), Item(3144, 2), Item(385, 14))),
        PkArena.Kit(
            pk = BotPkPreference(Purpose.VALUE, Styles.MELEE_MAGIC, Build.MAIN),
            levels = levels(attack = 75, strength = 85, defence = 70, hitpoints = 88, ranged = 1, prayer = 70, magic = 94),
            gear = worn(weapon = 4151, head = 1163, chest = 1127, legs = 1079, amulet = 1704, shield = 1201),
            supplies = listOf(Item(5698), Item(4675), Item(4091), Item(4093), Item(555, 900), Item(560, 600), Item(565, 300),
                Item(2440), Item(2436), Item(2434, 2), Item(3144, 2), Item(385, 14)),
            spellbook = Spellbook.ANCIENT)));

    /**
     * The one in light gear, for tests that need only one.
     */
    val kit: PkArena.Kit get() = kits.first()
}

private fun levels(attack: Int, strength: Int, defence: Int, hitpoints: Int, ranged: Int, prayer: Int, magic: Int) =
    mapOf(Skill.ATTACK to attack, Skill.STRENGTH to strength, Skill.DEFENCE to defence, Skill.HITPOINTS to hitpoints,
        Skill.RANGED to ranged, Skill.PRAYER to prayer, Skill.MAGIC to magic)

private fun worn(weapon: Int, head: Int, chest: Int, legs: Int, amulet: Int, shield: Int? = null, ammunition: Item? = null) =
    listOfNotNull(Equipment.WEAPON to Item(weapon), Equipment.HEAD to Item(head), Equipment.CHEST to Item(chest),
        Equipment.LEGS to Item(legs), Equipment.AMULET to Item(amulet), shield?.let { Equipment.SHIELD to Item(it) },
        ammunition?.let { Equipment.AMMUNITION to it }).toMap()

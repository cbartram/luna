package engine.bot.coordinator

import api.bot.action.CombatLoadout
import api.bot.action.food.BotFood
import api.bot.action.trading.BotExchangeBook
import api.bot.combat.CampValue
import api.bot.combat.KillValue
import api.bot.script.AlchemyWorth
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotCombatGearScore
import engine.bot.gear.BotGearPurpose
import engine.controllers.WildernessLocatableController
import game.bot.scripts.combat.npc.CampRules
import game.player.item.consume.food.Food
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.CombatStance
import kotlin.math.abs
import kotlin.math.max

/**
 * Puts the numbers of a bot and of a combat camp into [CampValue]. What every bot shares, the monsters of a place,
 * how many fight there and what a kill is worth, is read at most once in a while.
 *
 * @author cbartram
 */
internal object CampChoice {

    private const val COINS = 995
    private const val NATURE_RUNE = 561
    private const val LOBSTER = 379
    private const val ALCHEMY_LEVEL = 55
    private const val HOUR_MILLIS = 3_600_000L
    private const val SPAWNS_MILLIS = 10 * 60_000L
    private const val CROWD_MILLIS = 30_000L
    private const val LOOT_MILLIS = 10 * 60_000L

    /** Coins a death costs outside the Wilderness, where the grave keeps the items: the time to get back. */
    private const val DEATH_COST = 20_000L

    private class Kept<T>(val until: Long, val value: T)

    private val spawns = HashMap<SubZone, Kept<Map<String, Map<Int, Int>>>>()
    private val crowds = HashMap<SubZone, Kept<Int>>()
    private val loot = HashMap<Triple<Int, Boolean, Boolean>, Kept<Double>>()

    /** The numbers of the NPCs of each name at [zone], with how many of each number stand there. */
    private fun spawns(bot: Bot, zone: SubZone, now: Long): Map<String, Map<Int, Int>> =
        spawns[zone]?.takeIf { now < it.until }?.value
            ?: bot.world.npcs.filter { zone.area.contains(it.position) && CampRules.isSpawn(zone, it) }
                .groupBy { it.def().name }
                .mapValues { (_, npcs) -> npcs.groupingBy { it.id }.eachCount() }
                .also { spawns[zone] = Kept(now + SPAWNS_MILLIS, it) }

    /** How many others are at the zone, counted at most once in a while. */
    fun others(bot: Bot, zone: SubZone, now: Long): Int {
        val crowd = crowds[zone]?.takeIf { now < it.until }?.value
            ?: world.players.count { zone.area.contains(it.position) }
                .also { crowds[zone] = Kept(now + CROWD_MILLIS, it) }
        return if (zone.area.contains(bot.position)) crowd - 1 else crowd
    }

    /**
     * What a bot can get for one of an item: what somebody pays for it ([AlchemyWorth]), or what High Alchemy gives for
     * it when that is more.
     */
    internal fun price(bot: Bot, id: Int, alchemy: Boolean): Long {
        val definition = ItemDefinition.ALL.get(id).orElse(null) ?: return 0L
        if (!definition.isTradeable) return 0L
        val unsold = AlchemyWorth.covers(bot, id)
        val sale = if (unsold) AlchemyWorth.otherwise(bot, id) else bot.world.economy.peekPrice(id)
        // A bot below High Alchemy can still sell to one that casts it.
        if (!alchemy) return if (unsold) max(sale, AlchemyWorth.alcherPrice(bot, id)?.toLong() ?: 0L) else sale
        return max(sale, (definition.value * 0.6).toLong() - bot.world.economy.peekPrice(NATURE_RUNE))
    }

    private fun loot(bot: Bot, npc: Int, alchemy: Boolean, now: Long): Double {
        // A bot that may not use the exchange takes guide prices, which the others must not be given.
        val key = Triple(npc, alchemy, BotExchangeBook.open(bot))
        loot[key]?.takeIf { now < it.until }?.let { return it.value }
        val value = KillValue.value(npc) { price(bot, it, alchemy) }
        loot[key] = Kept(now + LOOT_MILLIS, value)
        return value
    }

    /** What the bot does in a fight, from the gear it is about to wear. */
    private class Attack(val roll: Double, val maximumHit: Int, val speed: Int, val bonus: EquipmentBonus)

    private fun attack(bot: Bot, purpose: BotGearPurpose, loadout: CombatLoadout,
                       worn: List<EquipmentDefinition>): Attack? {
        fun total(type: EquipmentBonus) = worn.sumOf { it.getBonus(type.index) }
        if (purpose == BotGearPurpose.MAGIC) {
            val spell = loadout.spell ?: return null
            return Attack(CampValue.roll(bot.skill(SKILL_MAGIC).staticLevel, total(EquipmentBonus.MAGIC_ATTACK)),
                spell.maxHit, 5, EquipmentBonus.MAGIC_DEFENCE)
        }
        val ranged = purpose == BotGearPurpose.RANGED
        val weapon = loadout.gear[Equipment.WEAPON] ?: return null
        val ammo = loadout.gear[Equipment.AMMUNITION]
        val style = BotCombatGearScore.bestStyle(bot, weapon, purpose, ammo) ?: return null
        val accuracy = total(if (ranged) EquipmentBonus.RANGED_ATTACK else style.bonus)
        val strength = if (ranged) BotCombatGearScore.rangedStrength(bot, weapon, ammo) ?: return null
            else total(EquipmentBonus.STRENGTH)
        val accurate = if (style.stance == CombatStance.ACCURATE) 3 else 0
        val controlled = if (style.stance == CombatStance.CONTROLLED) 1 else 0
        val level = bot.skill(if (ranged) SKILL_RANGED else SKILL_ATTACK).staticLevel + accurate + controlled
        val power = bot.skill(if (ranged) SKILL_RANGED else SKILL_STRENGTH).staticLevel + controlled +
            if (ranged) accurate else if (style.stance == CombatStance.AGGRESSIVE) 3 else 0
        val defence = when (if (ranged) EquipmentBonus.RANGED_ATTACK else style.bonus) {
            EquipmentBonus.STAB_ATTACK -> EquipmentBonus.STAB_DEFENCE
            EquipmentBonus.SLASH_ATTACK -> EquipmentBonus.SLASH_DEFENCE
            EquipmentBonus.CRUSH_ATTACK -> EquipmentBonus.CRUSH_DEFENCE
            else -> EquipmentBonus.RANGED_DEFENCE
        }
        return Attack(CampValue.roll(level, accuracy), CampValue.maximumHit(power, strength), style.speed, defence)
    }

    private fun defenceOf(npc: NpcCombatDefinition, bonus: EquipmentBonus) = when (bonus) {
        EquipmentBonus.STAB_DEFENCE -> npc.stabDefenceBonus
        EquipmentBonus.SLASH_DEFENCE -> npc.slashDefenceBonus
        EquipmentBonus.CRUSH_DEFENCE -> npc.crushDefenceBonus
        EquipmentBonus.MAGIC_DEFENCE -> npc.magicDefenceBonus
        else -> npc.rangedDefenceBonus
    }

    /**
     * The monsters of [names] at [zone] as the bot meets them in [loadout], with what [loot] makes of one kill. It is
     * empty if none of them is in the world or the loadout has no attack.
     */
    fun foes(bot: Bot, purpose: BotGearPurpose, loadout: CombatLoadout, zone: SubZone, names: Set<String>,
             loot: (Int) -> Double): List<CampValue.Foe> {
        val worn = loadout.gear.filterNotNull().mapNotNull { EquipmentDefinition.ALL.get(it).orElse(null) }
        val attack = attack(bot, purpose, loadout, worn) ?: return emptyList()
        return foes(bot, attack, worn, zone, names, System.currentTimeMillis(),
            bot.skill(SKILL_HITPOINTS).staticLevel, loot)
    }

    private fun foes(bot: Bot, attack: Attack, worn: List<EquipmentDefinition>, zone: SubZone, names: Set<String>,
                     now: Long, hitpoints: Int, loot: (Int) -> Double): List<CampValue.Foe> {
        val defence = bot.skill(SKILL_DEFENCE).staticLevel
        val armour = listOf(EquipmentBonus.STAB_DEFENCE, EquipmentBonus.SLASH_DEFENCE, EquipmentBonus.CRUSH_DEFENCE)
            .minOf { type -> worn.sumOf { it.getBonus(type.index) } }
        val present = spawns(bot, zone, now)
        return names.flatMap { present[it].orEmpty().entries }.mapNotNull { (id, count) ->
            val npc = NpcCombatDefinition.ALL.get(id).orElse(null) ?: return@mapNotNull null
            // Magic is resisted with the Magic level, everything else with the Defence level.
            val level = if (attack.bonus == EquipmentBonus.MAGIC_DEFENCE) npc.magicLevel else npc.defenceLevel
            val dealt = CampValue.damagePerTick(attack.roll, CampValue.roll(level + 1,
                defenceOf(npc, attack.bonus)), attack.maximumHit, attack.speed, npc.hitpoints)
            val taken = CampValue.damagePerTick(CampValue.roll(npc.attackLevel + 1, npc.attackBonus),
                CampValue.roll(defence, armour), npc.maximumHit, npc.attackSpeed, hitpoints)
            CampValue.Foe(npc.hitpoints, dealt, taken, npc.respawnTime, count, loot(id))
        }
    }

    /**
     * The worth of each of [camps] to the bot, by its place. A camp whose monsters are not in the world is left out.
     *
     * @param camps The places with the names of the monsters fought there.
     */
    fun worth(bot: Bot, purpose: BotGearPurpose, loadout: CombatLoadout,
              camps: Collection<Pair<SubZone, Set<String>>>): Map<SubZone, CampValue.Worth> {
        val judge = judge(bot, purpose, loadout) ?: return emptyMap()
        val result = HashMap<SubZone, CampValue.Worth>()
        for ((zone, names) in camps) result[zone] = judge(zone, names) ?: continue
        return result
    }

    /**
     * The food a fight is judged with: the best the bot owns, and lobsters at the least. A bot buys food before it
     * fights, so a few weak leftovers do not say what it would fight with.
     *
     * @return The id of the food and what one piece heals.
     */
    internal fun fightFood(bot: Bot): Pair<Int, Int> =
        bot.bank.asSequence().plus(bot.inventory.asSequence()).filterNotNull()
            .mapNotNull { item -> Food.ID_TO_FOOD[item.id]?.let { item.id to it.heal } }.maxByOrNull { it.second }
            ?.takeIf { it.second >= Food.LOBSTER.heal } ?: (LOBSTER to Food.LOBSTER.heal)

    /**
     * Works out what the bot brings to a fight once, for asking about many camps.
     *
     * @param alone Whether to leave out the way there and the others at the place, for a judgement that does not
     * change as the bot and others move about.
     * @return The worth of the monsters of some names at a place, `null` if none of them is in the world. `null`
     * instead of the function if the loadout can't attack.
     */
    fun judge(bot: Bot, purpose: BotGearPurpose, loadout: CombatLoadout,
              alone: Boolean = false): ((SubZone, Set<String>) -> CampValue.Worth?)? {
        val now = System.currentTimeMillis()
        val worn = loadout.gear.filterNotNull().mapNotNull { EquipmentDefinition.ALL.get(it).orElse(null) }
        val attack = attack(bot, purpose, loadout, worn) ?: return null
        val alchemy = bot.skill(SKILL_MAGIC).staticLevel >= ALCHEMY_LEVEL
        val (food, heal) = fightFood(bot)
        val supplies = CampValue.Supplies(bot.skill(SKILL_HITPOINTS).staticLevel, BotFood.monsterTrip(bot),
            heal, bot.world.economy.peekPrice(food),
            loadout.runes.entries.sumOf { (rune, count) -> bot.world.economy.peekPrice(rune) * count }.toDouble() /
                attack.speed)
        val kit = loadout.gear.filterNotNull().sumOf { bot.world.economy.peekPrice(it) }
        return camp@{ zone, names ->
            val foes = foes(bot, attack, worn, zone, names, now, supplies.hitpoints) { loot(bot, it, alchemy, now) }
            if (foes.isEmpty()) return@camp null
            // Dungeons lie 6,400 squares south of the ground above them, which is no way to walk.
            val way = abs(bot.position.x - zone.inside.x) + abs(bot.position.y % 6400 - zone.inside.y % 6400)
            val wilderness = WildernessLocatableController.levelAt(zone.inside) > 0
            CampValue.worth(supplies, foes, if (alone) 0 else others(bot, zone, now), if (alone) 0 else way / 2,
                if (wilderness) kit + DEATH_COST else DEATH_COST)
        }
    }
}

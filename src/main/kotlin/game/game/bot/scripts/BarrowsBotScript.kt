package game.bot.scripts

import api.bot.bank.BankFetch
import api.bot.bank.BankFood
import api.bot.boss.BossTripSupplies
import api.bot.zone.SubZone

import api.bot.Suspendable.delay
import api.bot.action.trading.BotExchangeBasket
import engine.bot.coordinator.BarrowsOrders
import api.bot.Suspendable.waitFor
import api.bot.action.BotCombatActionHandler
import api.bot.action.CombatLoadout
import api.bot.action.PvmTactics
import api.bot.combat.CampValue
import api.bot.script.BotScript
import api.bot.script.BotScriptData
import api.bot.webwalk.plan.BankAccess
import api.predef.*
import com.google.gson.JsonObject
import engine.bot.event.BotEventParticipant
import engine.bot.gear.BotGearLocator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.obj.StairDestination
import game.content.barrows.*
import game.player.item.consume.potion.Potion
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.def.CombatSpellDefinition
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.NpcCombatDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.item.GroundItem
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.dialogue.DialogueInterface
import io.luna.game.model.mob.varp.PersistentVarp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Completes one native Barrows run using owned combat equipment, food, prayer doses and a spade.
 * Prepared single-style accounts may attend; compatible weapon and torso switches counter Ahrim when available.
 * Native varps own brother defeats, maze locks and chest rewards. Digging, coffins, doors, puzzle answers,
 * attacks and rewards use ordinary player interactions. Internal walks disable recovery teleports and bank detours.
 * Saved visits retain their absolute budget and return intent, then re-read native progress and physical supplies.
 *
 * @property deadline Absolute end of this visit, retained when its script is saved.
 * @property failures Consecutive failed interactions before returning to the bank.
 * @property returning Whether only retreat and banking remain for this visit.
 * @property runStarted Distinguishes this visit's rewarded run from an earlier collapsing run.
 * @property previousRetaliate Setting to restore after this script relinquishes combat control.
 * @author lare96
 */
class BarrowsBotScript(bot: Bot, private var attempted: Boolean = false,
                       private val deadline: Long = System.currentTimeMillis() + VISIT_TIME,
                       private var failures: Int = 0, private var returning: Boolean = false,
                       private var runStarted: Boolean = false, private var previousRetaliate: Int? = null) : BotScript(bot) {
    companion object {
        const val SPADE = 952
        private const val COINS = 995
        private const val CHEST = 10284
        private const val EMPTY_VIAL = 229

        /**
         * How long a visit may take in all, in milliseconds. The way there takes seven minutes from Varrock, and most
         * bots have to go back for more food once.
         */
        const val VISIT_TIME = 4_500_000L

        /** How often a bot that is ready goes while Barrows pieces have buy offers that it can take on. */
        private const val WANTED_CHANCE = 0.60

        /**
         * How far from the bank an altar may be for the bot to pray there before it sets off, in tiles.
         */
        private const val ALTAR_DISTANCE = 80

        /**
         * The least a bite has to heal to be worth a slot on this trip, which leaves in what bots fish and buy.
         */
        private const val LEAST_HEAL = 9

        /**
         * The hitpoints of food that a visit packs if the bot owns that much: sixteen sharks.
         */
        private const val FOOD_WANTED = 320

        /**
         * The hitpoints of food without which a new run is not worth the walk.
         */
        private const val FOOD_NEEDED = 160

        /**
         * The hitpoints of food that the tunnels and the chest take once every brother is dead, the reserve included.
         */
        private const val FOOD_WAY = 96

        /**
         * The least hitpoints of food for a run with a brother left to fight: the reserve and one fight.
         */
        private const val FOOD_FIGHT = 128

        /**
         * The casts of a run are these many times what its fights take on average.
         */
        private const val CAST_MARGIN = 1.5

        /**
         * The hitpoints of the monsters that a run fights in the tunnels, and their Defence level.
         */
        private const val TUNNEL_HITPOINTS = 150
        private const val TUNNEL_DEFENCE = 72

        /**
         * The hitpoints of food that are left for the way back.
         */
        private const val FOOD_RESERVE = 64

        /**
         * The prayer potion doses without which a bot does not set off to a brother that it has to pray against, such as
         * Dharok, who comes first. With the points it sets off with, they last for about two brothers.
         */
        private const val DOSES_NEEDED = 4

        /**
         * The hitpoints of food that a brother takes from a bot without the prayer to protect itself.
         */
        private const val FOOD_FOR_BROTHER = 140

        /**
         * The brothers that a bot leaves alone without prayer. Dharok's hits can kill at half health. Ahrim's magic goes
         * through the armour that keeps the others off, and Verac often outlasts all the food a bot carries.
         */
        private val PRAYER_ONLY = setOf(BarrowsBrother.DHAROK, BarrowsBrother.AHRIM, BarrowsBrother.VERAC)

        /**
         * The doses' worth of prayer that a bot wants before it wakes the next brother. It has to be less than
         * [DOSES_NEEDED], or a bot could walk between the bank and the mounds without ever digging.
         */
        private const val DOSES_FOR_BROTHER = 3

        /**
         * A bot that carries more doses than this has some to spare for the prayers that boost its attacks.
         */
        private const val DOSES_TO_SPARE = 8

        /**
         * The prayer potion doses that a visit packs if the bot owns that many: four bottles.
         */
        private const val DOSES_WANTED = 16

        /**
         * The free slots that take every kind of item a chest can hold: one roll, and one more for each brother.
         */
        private const val REWARD_SLOTS = 7
        private const val MAX_FAILURES = 5

        /**
         * The time to walk to the next door and through it, in milliseconds. The outer corridors are 35 tiles long.
         */
        private const val CROSSING_TIME = 45_000L

        /**
         * The most doors between any two rooms of the tunnels, with a few to spare for doors that have to be tried twice.
         */
        private const val WAY_OUT_DOORS = 24

        /**
         * The time to reach a mound or a bank, in milliseconds. The closest bank is in Port Phasmatys, about four minutes
         * away on foot. From Lumbridge it takes over ten minutes once the bot can't run any more.
         */
        private const val TRAVEL_TIME = 900_000L

        /**
         * How often the way to a mound is planned again from where the bot stands. Every potion and bite ends a walk.
         */
        private const val TRAVEL_ATTEMPTS = 10
        private val STYLES = listOf(BotGearPurpose.MAGIC, BotGearPurpose.RANGED, BotGearPurpose.MELEE)

        /**
         * The doses in each bottle of prayer potion and super restore, fullest first.
         */
        private val PRAYER_DOSES = linkedMapOf(2434 to 4, 3024 to 4, 139 to 3, 3026 to 3, 141 to 2, 3028 to 2,
            143 to 1, 3030 to 1)

        /**
         * Native mound landings from KnownStairs, inside the corresponding SpadeDigSpot footprints.
         */
        internal val mounds = linkedMapOf(
            BarrowsBrother.DHAROK to Position(3575, 3298), BarrowsBrother.AHRIM to Position(3566, 3289),
            BarrowsBrother.KARIL to Position(3566, 3275), BarrowsBrother.GUTHAN to Position(3577, 3283),
            BarrowsBrother.TORAG to Position(3553, 3283), BarrowsBrother.VERAC to Position(3557, 3298))

        /**
         * Available styles remain account-compatible; a single supplied discipline is a legitimate fallback.
         */
        internal fun preferredPurpose(brother: BarrowsBrother?, available: Set<BotGearPurpose>): BotGearPurpose? {
            val order = if (brother == BarrowsBrother.AHRIM)
                listOf(BotGearPurpose.RANGED, BotGearPurpose.MELEE, BotGearPurpose.MAGIC)
            else listOf(BotGearPurpose.MAGIC, BotGearPurpose.MELEE, BotGearPurpose.RANGED)
            return order.firstOrNull { it in available }
        }

        /**
         * One worn outfit and compatible weapon switches. Counts are admission reserves, never item grants.
         *
         * @property base Shared armour and the initially equipped weapon and ammunition.
         * @property styles Attacks supported by the shared armour and each compact torso switch.
         * @property requirements Inventory supplies to withdraw after equipping the shared outfit.
         * @property foodSlots The inventory slots that they leave for food.
         * @property food The food to withdraw into those, as much as is wanted, owned and fits.
         * @author lare96
         */
        internal data class Plan(val base: Array<Int?>, val styles: Map<BotGearPurpose, CombatLoadout>,
                                 val requirements: Map<Int, Int>, val foodSlots: Int, val food: BankFood.Budget,
                                 val runes: Map<Int, Int> = emptyMap())

        /**
         * The food and the prayer potion doses that a run asks for before a bot sets off.
         */
        internal data class Need(val healing: Int, val doses: Int)

        /**
         * What a chest is worth on average at guide prices once all six brothers are dead, without the monsters of the
         * tunnels, which add to it.
         */
        internal fun chestWorth(bot: Bot): Double {
            fun guide(id: Int) = if (id == COINS) 1.0 else bot.world.economy.getPrice(id).coerceAtLeast(0L).toDouble()
            var kills = 0
            var score = 0
            for (brother in BarrowsBrother.entries) {
                kills = brother.killed.write(kills, 1)
                score += brother.combatLevel
            }
            val chest = BarrowsRewardData.parameters(BarrowsVarbit.MONSTER_SCORE.write(kills, score))
            val common = BarrowsRewardData.commonBands.sumOf { band ->
                val rolls = (minOf(band.rolls.last, chest.potential) - band.rolls.first + 1).coerceAtLeast(0)
                if (rolls == 0) return@sumOf 0.0
                val quantity = BarrowsRewards.quantityRange(band, chest.potential)
                rolls.toDouble() / (chest.potential + 1) * (quantity.first + quantity.last) / 2.0 *
                    band.itemIds.sumOf(::guide) / band.itemIds.size
            }
            val piece = chest.uniquePool.sumOf(::guide) / chest.uniquePool.size
            return chest.rolls * (piece / chest.uniqueDenominator + common * (1.0 - 1.0 / chest.uniqueDenominator))
        }

        /**
         * Whether the runes of a run are worth buying: the bot owns them already, or those that its fights take on
         * average cost no more than a chest brings.
         */
        internal fun runesWorthIt(bot: Bot, runes: Map<Int, Int>): Boolean =
            runes.all { (id, amount) -> count(bot, id, false) >= amount } || runes.entries.sumOf { (id, amount) ->
                bot.world.economy.getPrice(id).coerceAtLeast(0L) * (amount / CAST_MARGIN)
            } <= chestWorth(bot)

        /**
         * The brothers that the run of the bot still has to kill.
         */
        internal fun livingBrothers(bot: Bot): List<BarrowsBrother> =
            if (newRun(bot)) mounds.keys.toList() else mounds.keys.filterNot { BarrowsProgress.isKilled(bot, it) }

        /**
         * What the rest of the run takes. It is never less than what [readyFor] asks for, so that a bot that sets off
         * with it doesn't turn straight back.
         */
        internal fun need(bot: Bot): Need {
            val living = livingBrothers(bot).size
            if (living == 0) return Need(FOOD_WAY, 0)
            val all = mounds.size
            return Need(maxOf(FOOD_FIGHT, FOOD_WAY + living * (FOOD_NEEDED - FOOD_WAY) / all),
                        maxOf(DOSES_FOR_BROTHER, (living * DOSES_NEEDED + all - 1) / all))
        }

        /**
         * The casts of [loadout] that the rest of the run takes, from the health of what magic is used on and the
         * bot's chance to hit it.
         *
         * @param others Whether the bot has another attack, which it uses against Ahrim.
         */
        internal fun casts(bot: Bot, loadout: CombatLoadout, others: Boolean): Int {
            val bonus = loadout.gear.filterNotNull()
                .sumOf { equipDef(it).getBonus(EquipmentBonus.MAGIC_ATTACK.index) }
            val attack = CampValue.roll(bot.magic.staticLevel, bonus)
            val maximum = loadout.spell?.maxHit ?: 0
            fun casts(hitpoints: Int, level: Int, defence: Int): Double = hitpoints /
                CampValue.damagePerTick(attack, CampValue.roll(level + 1, defence), maximum, 1, hitpoints)
                    .coerceAtLeast(0.1)
            var total = casts(TUNNEL_HITPOINTS, TUNNEL_DEFENCE, 0)
            for (brother in livingBrothers(bot)) {
                if (others && brother == BarrowsBrother.AHRIM) continue
                val npc = NpcCombatDefinition.ALL.get(brother.npcId).orElse(null)
                total += casts(npc?.hitpoints ?: 100, npc?.magicLevel ?: 100, npc?.magicDefenceBonus ?: 100)
            }
            return ceil(total * CAST_MARGIN).toInt()
        }

        /**
         * Requires permanent health, Defence and protection-prayer access. Levels that a fight has drained come back on
         * the way, so only the permanent ones count. Each attack style has its own admission check rather than an additional overall combat-level floor.
         */
        internal fun levelsReady(bot: Bot): Boolean = !bot.preferences.isSkiller &&
            bot.hitpoints.staticLevel >= 60 && bot.defence.staticLevel >= 50 &&
            bot.prayer.staticLevel >= 43 &&
            BotCombatActionHandler.mayGainExperience(bot, Skill.HITPOINTS)

        /**
         * Whether the levels allow one of the attack styles, before any gear for it.
         */
        private fun styleReady(bot: Bot, purpose: BotGearPurpose): Boolean = when (purpose) {
            BotGearPurpose.MAGIC -> bot.magic.staticLevel >= 60
            BotGearPurpose.RANGED -> bot.ranged.staticLevel >= 70
            else -> minOf(bot.attack.staticLevel, bot.strength.staticLevel) >= 70
        }

        /**
         * Whether the bot's levels alone would let it go, whatever it owns.
         */
        fun strongEnough(bot: Bot): Boolean = levelsReady(bot) && STYLES.any { styleReady(bot, it) }

        /**
         * Rune-tier melee weapons and moderate physical armour suffice for a protected Barrows visit.
         * Check the final shared outfit as well as the standalone selection, since switches may lose a shield
         * or retain another style's legs. Queen-specific weapon and armour requirements do not apply here.
         */
        internal fun meleeGearReady(gear: Array<Int?>): Boolean {
            val weapon = gear[Equipment.WEAPON]?.let(::equipDef) ?: return false
            if ((0..2).maxOf { weapon.getBonus(it) } < 40 ||
                weapon.getBonus(EquipmentBonus.STRENGTH.index) < 40) return false
            if (gear[Equipment.CHEST] == null || gear[Equipment.LEGS] == null) return false
            return (5..7).minOf { bonus -> gear.filterNotNull().sumOf { equipDef(it).getBonus(bonus) } } >= 100
        }

        /**
         * Counts physical unnoted stock, including smaller remaining prayer doses after an earlier visit.
         */
        private fun count(bot: Bot, id: Int, carriedOnly: Boolean): Int = if (carriedOnly)
            CombatLoadout.carried(bot, id) else bot.itemTracker.count(id)

        /**
         * Whether the bot can take on [brother] with what it carries: with the prayer points it has and can drink, or
         * without them on food alone, unless he is one of [PRAYER_ONLY]. One that is dead already takes nothing.
         */
        internal fun readyFor(bot: Bot, brother: BarrowsBrother): Boolean {
            val dose = Potion.prayerRestore(bot.prayer.staticLevel)
            return !newRun(bot) && BarrowsProgress.isKilled(bot, brother) ||
                bot.prayer.level + prayerDoses(bot, true) * dose >= DOSES_FOR_BROTHER * dose ||
                foodIsEnough(brother, healing(bot, true))
        }

        private fun foodIsEnough(brother: BarrowsBrother, healing: Int): Boolean =
            brother !in PRAYER_ONLY && healing >= FOOD_FOR_BROTHER + FOOD_RESERVE

        /**
         * Whether the next dig starts a new run, whatever the last one's kills were.
         */
        private fun newRun(bot: Bot): Boolean =
            BarrowsRun.state(bot).let { it == 0 || it and BarrowsRun.COLLAPSING_MASK != 0 }

        /**
         * The brothers whose crypts the bot can go to now: those of the five without the tunnel that still live, and only
         * after them the one with it.
         */
        internal fun openCrypts(bot: Bot): Collection<BarrowsBrother> {
            if (newRun(bot)) return mounds.keys
            val tunnel = BarrowsRun.tunnelBrother(bot)
            return mounds.keys.filter { it != tunnel && !BarrowsProgress.isKilled(bot, it) }
                .ifEmpty { listOf(tunnel ?: BarrowsBrother.DHAROK) }
        }

        /**
         * The first of the [openCrypts] that the bot is ready for, or the first of all if it is ready for none.
         */
        internal fun nextBrother(bot: Bot): BarrowsBrother = openCrypts(bot).let { crypts ->
            crypts.firstOrNull { readyFor(bot, it) } ?: crypts.first()
        }

        internal fun prayerDoses(bot: Bot, carriedOnly: Boolean): Int = PRAYER_DOSES.entries.sumOf { (id, doses) ->
            count(bot, id, carriedOnly).coerceAtMost(1000) * doses
        }

        /**
         * The hitpoints that the bot's food heals, counting owned food only as far as it fits into [slots].
         */
        internal fun healing(bot: Bot, carriedOnly: Boolean, slots: Int = BankFood.HEALING_SLOTS): Int =
            BankFood.Budget(LEAST_HEAL, 0).let {
                if (carriedOnly) BankFood.carriedHealing(bot, it)
                else BankFood.availableHealing(BankFood.stock(bot.inventory, bot.bank), it, slots)
            }

        /**
         * Whether the bot owns the food for a visit: all that is wanted, or at least what is needed if it is weaker food
         * that takes up all of [slots] already.
         */
        internal fun fed(bot: Bot, slots: Int): Boolean {
            val healing = healing(bot, false, slots)
            val pieces = BankFood.stock(bot.inventory, bot.bank).entries.sumOf { (id, amount) ->
                if (BankFood.portion(id)!!.biteHealing >= LEAST_HEAL) minOf(amount, slots) else 0
            }
            return healing >= FOOD_WANTED || healing >= need(bot).healing && pieces >= slots
        }

        /**
         * Carried armour is not worn protection. Recheck the complete shared outfit after pauses and equipment loss.
         */
        internal fun armourMatches(bot: Bot, plan: Plan): Boolean = plan.base.withIndex()
            .filter { it.index !in setOf(Equipment.WEAPON, Equipment.AMMUNITION) }
            .all { (slot, id) -> if (slot == Equipment.CHEST)
                bot.equipment[slot]?.id in plan.styles.values.map { it.gear[slot] }
                else CombatLoadout.passesFor(bot.equipment[slot]?.id, id) }

        /**
         * Generic gear tags include tribrid dragonhide. Prefer actual owned magic bonuses for the robe outfit,
         * leaving detrimental spare slots empty rather than trusting a higher armour tier's purpose tag.
         */
        private fun magicArmour(bot: Bot, selected: CombatLoadout, carriedOnly: Boolean): CombatLoadout {
            val owned = (bot.inventory.filterNotNull() + bot.equipment.filterNotNull() +
                if (carriedOnly) emptyList() else bot.bank.filterNotNull()).map { it.id }.distinct()
            val gear = selected.gear.copyOf()
            for (slot in gear.indices.filter { it !in setOf(Equipment.WEAPON, Equipment.AMMUNITION) }) {
                val positive = owned.mapNotNull { EquipmentDefinition.ALL[it].orElse(null) }
                    .filter { it.index == slot && it.meetsAllRequirements(bot) && it.getBonus(EquipmentBonus.MAGIC_ATTACK.index) > 0 }
                    .maxByOrNull { it.getBonus(EquipmentBonus.MAGIC_ATTACK.index) }
                if (positive != null) gear[slot] = positive.id()
                else if (gear[slot]?.let { equipDef(it).getBonus(EquipmentBonus.MAGIC_ATTACK.index) < 0 } == true) gear[slot] = null
            }
            return selected.copy(gear = gear)
        }

        /**
         * Selects only stock already owned. Mixed outfits must still support the actual switched attack roll.
         * Partial doses are reused, within four potion slots, rather than requiring fresh four-dose bottles forever.
         *
         * @param supplied Whether the bot must also have the spade and the food, and not only the outfit.
         */
        internal fun plan(bot: Bot, carriedOnly: Boolean = false, supplied: Boolean = true): Plan? {
            if (!levelsReady(bot)) return null
            val choices = linkedMapOf<BotGearPurpose, CombatLoadout>()
            var casts = 0
            for (purpose in STYLES) {
                if (!styleReady(bot, purpose)) continue
                // A mage without the runes for a single cast still has an outfit, and buys them.
                // A spell too weak for the brothers, from a few runes left over, doesn't count for an outfit to shop for.
                var selected = CombatLoadout.find(bot, purpose, carriedOnly = carriedOnly)
                    ?.takeUnless { !supplied && purpose == BotGearPurpose.MAGIC && (it.spell?.maxHit ?: 0) < 15 }
                    ?: (if (supplied || purpose != BotGearPurpose.MAGIC) null
                    else CombatLoadout.find(bot, purpose, requireRunes = false)) ?: continue
                if (purpose == BotGearPurpose.MAGIC) selected = magicArmour(bot, selected, carriedOnly)
                else if (choices.isNotEmpty()) {
                    // Compact switches reuse the primary legs instead of carrying another complete outfit.
                    val shared = choices.values.first().gear
                    selected = selected.copy(gear = selected.gear.copyOf().also { gear ->
                        for (slot in listOf(Equipment.CHEST, Equipment.LEGS))
                            if (gear[slot] == null) gear[slot] = shared[slot]
                    })
                }
                if (selected.gear[Equipment.CHEST] == null || selected.gear[Equipment.LEGS] == null) continue
                val weapon = selected.gear[Equipment.WEAPON] ?: continue
                if (purpose == BotGearPurpose.MAGIC && (selected.spell?.maxHit ?: 0) < 15) continue
                if (purpose == BotGearPurpose.MELEE && !meleeGearReady(selected.gear)) continue
                // At least this many, if another attack takes Ahrim on.
                if (purpose == BotGearPurpose.MAGIC) casts = casts(bot, selected, others = true)
                // Runes that the bot lacks can be bought, so they don't count against an outfit that it may shop for.
                val attacks = if (carriedOnly) minOf(20, casts) else casts
                if (supplied && selected.runes.any { (id, amount) -> count(bot, id, carriedOnly) < amount * attacks })
                    continue
                if (purpose == BotGearPurpose.RANGED && count(bot, selected.gear[Equipment.AMMUNITION] ?: weapon,
                        carriedOnly) < if (carriedOnly) 50 else 1000) continue
                choices[purpose] = selected
            }
            val base = choices.values.firstOrNull()?.gear?.copyOf() ?: return null
            if (base[Equipment.CHEST] == null || base[Equipment.LEGS] == null) return null
            // A two-handed switch must never displace a shield that the shared outfit depends on.
            if (choices.values.any { equipDef(it.gear[Equipment.WEAPON]!!).isTwoHanded }) base[Equipment.SHIELD] = null
            choices[BotGearPurpose.RANGED]?.gear?.get(Equipment.AMMUNITION)?.let { base[Equipment.AMMUNITION] = it }
            choices.entries.removeIf { (purpose, outfit) ->
                val mixed = base.copyOf().also {
                    it[Equipment.WEAPON] = outfit.gear[Equipment.WEAPON]
                    it[Equipment.CHEST] = outfit.gear[Equipment.CHEST]
                }
                fun bonus(index: Int) = mixed.filterNotNull().sumOf { equipDef(it).getBonus(index) }
                when (purpose) {
                    BotGearPurpose.MAGIC -> bonus(EquipmentBonus.MAGIC_ATTACK.index) < 0
                    BotGearPurpose.RANGED -> bonus(EquipmentBonus.RANGED_ATTACK.index) < 20
                    else -> !meleeGearReady(mixed)
                }
            }
            if (choices.isEmpty() || supplied && count(bot, SPADE, carriedOnly) == 0) return null
            val magic = choices[BotGearPurpose.MAGIC]
            if (magic != null && choices.size == 1) {
                // Magic alone has to take Ahrim on as well.
                casts = casts(bot, magic, others = false)
                val attacks = if (carriedOnly) minOf(20, casts) else casts
                if (supplied && magic.runes.any { (id, amount) -> count(bot, id, carriedOnly) < amount * attacks })
                    return null
            }
            base[Equipment.WEAPON] = choices.values.first().gear[Equipment.WEAPON]
            val required = linkedMapOf(SPADE to 1)
            val runes = choices[BotGearPurpose.MAGIC]?.runes.orEmpty().mapValues { it.value * casts }
            choices.values.forEach { outfit ->
                val weapon = outfit.gear[Equipment.WEAPON]!!
                if (weapon != base[Equipment.WEAPON]) required[weapon] = 1
                outfit.gear[Equipment.CHEST]?.takeIf { it != base[Equipment.CHEST] }?.let { required[it] = 1 }
                outfit.runes.forEach { (id, amount) -> required[id] = maxOf(required[id] ?: 0, amount * casts) }
            }
            choices[BotGearPurpose.RANGED]?.let { ranged ->
                required[ranged.gear[Equipment.AMMUNITION] ?: ranged.gear[Equipment.WEAPON]!!] = 1000
            }
            var foodSlots = BankFood.HEALING_SLOTS
            var healing = healing(bot, true)
            if (carriedOnly) {
                if (healing < FOOD_RESERVE) return null
            } else {
                var slots = 4
                var doses = 0
                for ((id, size) in PRAYER_DOSES) {
                    val amount = minOf(slots, count(bot, id, false))
                    if (amount > 0) { required[id] = amount; slots -= amount; doses += amount * size }
                }
                val packed = required.entries.sumOf { (id, amount) -> if (itemDef(id).isStackable) 1 else amount }
                foodSlots = (bot.inventory.capacity() - packed).coerceIn(0, BankFood.HEALING_SLOTS)
                healing = healing(bot, false, foodSlots)
                val need = need(bot)
                // In a run that has begun, the prayer points that are left count like doses.
                val points = if (!BarrowsRun.unfinished(bot)) 0
                    else bot.prayer.level / Potion.prayerRestore(bot.prayer.staticLevel)
                if (supplied && (healing < need.healing ||
                        doses + points < need.doses && openCrypts(bot).none { foodIsEnough(it, healing) })) return null
            }
            return Plan(base, choices, required, foodSlots, BankFood.Budget(LEAST_HEAL, minOf(healing, FOOD_WANTED)),
                        runes)
        }

        /**
         * Whether the bot owns everything for a visit.
         */
        fun eligible(bot: Bot): Boolean = ActionSafety.NON_COMBAT.allows(bot) && plan(bot) != null

        /**
         * Whether the bot has the outfit for a visit and may go shopping for the rest.
         */
        private fun canStock(bot: Bot): Boolean {
            if (!ActionSafety.NON_COMBAT.allows(bot) || !BossTripSupplies.mayStartBarrows(bot)) return false
            val outfit = plan(bot, supplied = false) ?: return false
            val need = need(bot)
            val items = hashMapOf<Int, Int>()
            if (count(bot, SPADE, false) == 0) items[SPADE] = 1
            // A bot with another attack can go without the runes for its spells.
            if (outfit.styles.keys.singleOrNull() == BotGearPurpose.MAGIC) {
                if (!runesWorthIt(bot, outfit.runes)) return false
                for ((id, amount) in outfit.runes) {
                    val missing = amount - count(bot, id, false)
                    if (missing > 0) items[id] = missing
                }
            }
            // Food that does for a brother, or the points left in a run, go without doses, as in plan.
            val healing = healing(bot, false, outfit.foodSlots)
            val points = if (!BarrowsRun.unfinished(bot)) 0
                else bot.prayer.level / Potion.prayerRestore(bot.prayer.staticLevel)
            val doses = if (openCrypts(bot).any { foodIsEnough(it, healing) }) 0
                else need.doses - points - prayerDoses(bot, false)
            return BossTripSupplies.canPayBarrows(bot, LEAST_HEAL, need.healing - healing, doses, items)
        }

        /**
         * Both minigame and profit selection offer a visit this way. A bot that has killed some of the brothers but not
         * emptied the chest yet is keener on going back, since its run is saved. While the exchange has buy offers for
         * pieces, a bot goes more often, buys its supplies as for any visit, and holds its share of them.
         *
         * @return The visit, or `null` if the bot can't make one or doesn't feel like it.
         */
        fun select(bot: Bot, roll: (Double) -> Boolean = { rand(it) }): BarrowsBotScript? {
            if (!strongEnough(bot)) return null
            val usual = if (BarrowsRun.unfinished(bot)) 0.60 else 0.20
            val wanted = BarrowsOrders.wanted(bot)
            if (!roll(if (wanted.isEmpty()) usual else maxOf(usual, WANTED_CHANCE))) return null
            return if (eligible(bot) || canStock(bot)) visit(bot, wanted) else null
        }

        /** A visit that holds the share of the bot in the offers for [wanted]. */
        internal fun visit(bot: Bot, wanted: List<Int> = BarrowsOrders.wanted(bot)): BarrowsBotScript =
            BarrowsBotScript(bot).apply { if (wanted.isNotEmpty()) basket = BarrowsOrders.take(bot, wanted) }

        internal fun forEvent(bot: Bot, participant: BotEventParticipant): BarrowsBotScript =
            BarrowsBotScript(bot).apply { event = participant }
    }

    /**
     * Run progress remains in the native saved varps; no NPC, interface or trusted equipment reference is persisted.
     *
     * @author lare96
     */
    class BarrowsData : BotScriptData() {
        var attempted = false
        var deadline = 0L
        var failures = 0
        var returning = false
        var runStarted = false
        var previousRetaliate: Int? = null
        var basket: JsonObject? = null
        override fun load(data: JsonObject) {
            basket = data.getAsJsonObject("basket")
            attempted = data.get("attempted").asBoolean
            deadline = data.get("deadline").asLong
            failures = data.get("failures").asInt
            returning = data.get("returning").asBoolean
            runStarted = data.get("runStarted").asBoolean
            previousRetaliate = data.get("previousRetaliate")?.takeUnless { it.isJsonNull }?.asInt
        }
        override fun save(data: JsonObject) {
            data.addProperty("attempted", attempted); data.addProperty("deadline", deadline)
            data.addProperty("failures", failures); data.addProperty("returning", returning)
            data.addProperty("runStarted", runStarted)
            previousRetaliate?.let { data.addProperty("previousRetaliate", it) }
            basket?.let { data.add("basket", it) }
        }
    }

    constructor(bot: Bot, data: BarrowsData) : this(bot, data.attempted, data.deadline, data.failures,
        data.returning, data.runStarted, data.previousRetaliate) {
        basket = data.basket?.let(BotExchangeBasket::load)
    }

    /** The share of the bot in the buy offers for Barrows pieces, if it holds one for this visit. */
    internal var basket: BotExchangeBasket? = null

    private var selected: Plan? = null
    internal var supplies: BossTripSupplies? = null

    /** The coins that the shopping of this visit leaves, from its first shopping on. */
    private var purseFloor: Long? = null
    private val tactics = PvmTactics(bot) { prayerDoses(bot, true) > DOSES_TO_SPARE }
    private var lastProgress = System.currentTimeMillis()
    private var observed: Pair<Npc, Int>? = null
    private var event: BotEventParticipant? = null
    override val actionSafety = ActionSafety.COMBAT
    override val allowsCombatResponse = false
    override fun allowsLoot(item: GroundItem): Boolean = false

    override suspend fun init(resumed: Boolean): Boolean {
        basket?.keep(bot)
        if (System.currentTimeMillis() >= deadline || !levelsReady(bot)) {
            returning = BarrowsAreaListener.inside(bot.position)
            return !returning
        }
        if (previousRetaliate == null) previousRetaliate = bot.varpManager.getValue(PersistentVarp.AUTO_RETALIATE)
        bot.sendVarp(PersistentVarp.AUTO_RETALIATE, 1)
        if (event != null) {
            selected = plan(bot, carriedOnly = true)
            return selected?.let { !armourMatches(bot, it) } ?: true
        }
        if (BarrowsAreaListener.inside(bot.position)) {
            runStarted = true
            selected = plan(bot, carriedOnly = true)
            if (selected?.let { armourMatches(bot, it) } == true) return false
        }
        if (returning) return false
        attempted = true
        return !prepare()
    }

    /**
     * Banking may happen between brothers; native defeat and maze flags survive that ordinary departure.
     */
    private suspend fun prepare(): Boolean {
        if (event != null) return false
        if (BarrowsAreaListener.inside(bot.position) && !leaveUnderground()) return false
        if (withTimeoutOrNull(30_000) {
                if (bot.combat.inCombat()) handler.combat.fleeCombat()
                awaitActionSafety(ActionSafety.NON_COMBAT)
            } != true) return false
        stock()
        if (plan(bot) == null) return false
        // The way there can use up a charge of the amulet, so the outfit is chosen at the bank.
        if (withTimeoutOrNull(TRAVEL_TIME) { handler.banking.travelToBankOpen() } != true) return false
        val planned = plan(bot) ?: return false
        val success = withTimeoutOrNull(180_000) {
            if (!BotGearLocator(bot, planned.base, clearUnselected = true).locateAndEquip()) return@withTimeoutOrNull false
            // What the bot wears counts; the inventory is filled up to the rest.
            val items = planned.requirements.mapNotNull { (id, amount) ->
                val worn = CombatLoadout.carried(bot, id) - bot.inventory.computeAmountForId(id)
                (amount - worn).takeIf { it > 0 }?.let { Item(id, it) }
            }
            if (!BankFetch.fetch(bot, BankFetch.Route.OrHome) {
                take(items)
                healing(planned.food)
                bankRest()
            }.fetched) return@withTimeoutOrNull false
            planned.requirements.all { (id, amount) -> CombatLoadout.carried(bot, id) >= amount } &&
                healing(bot, true) >= need(bot).healing
        } == true
        if (!success) return false
        selected = plan(bot, carriedOnly = true) ?: return false
        if (!armourMatches(bot, selected!!)) return false
        handler.prayerRestoration.recharge(ALTAR_DISTANCE)
        lastProgress = System.currentTimeMillis()
        return true
    }

    /**
     * Shops for what the bot is short of. A bot with too little for a visit still ends it after this, but wants the rest
     * from then on.
     */
    internal suspend fun stock() {
        val outfit = plan(bot, supplied = false)
        // Runes that cost more than a chest brings are not bought: a bot with another attack goes without them.
        val runes = outfit?.runes?.takeIf { runesWorthIt(bot, it) }.orEmpty()
        if (outfit != null && !stocked(outfit, runes)) {
            // A run that has begun only goes on shopping if the bot lacks something that it can't do without.
            if (supplies == null && runStarted && plan(bot) != null) return
            val shopping = supplies ?: BossTripSupplies(bot, purseFloor).also { supplies = it }
            shopping.prepareBarrows(BankFood.Budget(LEAST_HEAL, FOOD_WANTED), need(bot).healing, DOSES_WANTED,
                runes, { fed(bot, outfit.foodSlots) }) {
                !isPaused() && !isTerminated()
            }
            // A purchase from a player pauses this script. It comes back here from init, and goes on shopping.
            currentCoroutineContext().ensureActive()
        }
        // Shopping that a pause interrupted is over too if the bot has everything when it goes on.
        val done = supplies ?: return
        purseFloor = done.floor
        supplies = null
        if (plan(bot) != null) BossTripSupplies.barrowsSupplied(bot)
    }

    private fun stocked(outfit: Plan, runes: Map<Int, Int>): Boolean = bot.itemTracker.contains(SPADE) && fed(bot, outfit.foodSlots) &&
        prayerDoses(bot, false) >= DOSES_WANTED &&
        runes.all { (id, amount) -> count(bot, id, false) >= amount }

    /**
     * Looks after prayer and food while a web-walker operation suspends. Only surface arrival permits the ordinary
     * travel fallback; crypt and maze interactions must use the native doors and stairs.
     */
    private suspend fun walk(destination: Position, radius: Int = 1, timeout: Long = 30_000,
                             fallback: Boolean = false, attempts: Int = 1): Boolean = attend(timeout) {
        handler.webWalkTo(destination, radius = radius, attempts = attempts, bank = BankAccess.NONE, fallback = fallback)
    }

    /**
     * Maintains supplies during suspended walks and interaction approaches, cancelling when the trip must retreat.
     */
    private suspend fun attend(timeout: Long, leaving: Boolean = false,
                               action: suspend () -> Boolean): Boolean = withTimeoutOrNull(timeout) {
        coroutineScope {
            val journey = async(start = CoroutineStart.UNDISPATCHED) { action() }
            try {
                while (!journey.isCompleted && isActive && bot.state == EntityState.ACTIVE) {
                    maintain()
                    if (!bot.isAlive || !leaving && (returning || healing(bot, true) < FOOD_RESERVE))
                        return@coroutineScope false
                    delay(1.seconds)
                }
                journey.await()
            } finally { journey.cancelAndJoin() }
        }
    } == true

    private suspend fun maintain() {
        if (!isActionSafe()) return
        tactics.check()
        if (bot.health <= maxOf(45, bot.totalHealth - 25)) handler.inventory.eatAnyFood(LEAST_HEAL)
        // The crypts and tunnels drain prayer all the time, so it is only kept up against the brothers.
        handler.potions.drink(fighting = bot.combat.inCombat(), dragons = false,
            prayerBelow = if (bot.combat.target is BarrowsBrotherNpc) 25 else 5)
    }

    private fun clearMagic() {
        bot.combat.magic.selectedSpell = CombatSpellDefinition.NONE
        bot.combat.magic.autocastSpell = CombatSpellDefinition.NONE
        bot.combat.magic.isAutocasting = false
    }

    /**
     * Uses the supplied compact switch only when its physical weapon and ammunition or runes are still carried.
     */
    internal suspend fun configure(npc: Npc, plan: Plan): Boolean {
        val brother = (npc as? BarrowsBrotherNpc)?.brother
        val purpose = preferredPurpose(brother, plan.styles.keys) ?: return false
        var outfit = plan.styles.getValue(purpose)
        if (purpose == BotGearPurpose.MAGIC) {
            val live = CombatLoadout.find(bot, purpose, carriedOnly = true) ?: return false
            if (live.gear[Equipment.WEAPON] != outfit.gear[Equipment.WEAPON]) return false
            outfit = outfit.copy(spell = live.spell)
        }
        val weapon = outfit.gear[Equipment.WEAPON] ?: return false
        if (CombatLoadout.carried(bot, weapon) == 0) return false
        if (bot.equipment.weapon?.id != weapon && !handler.equipment.equip(weapon)) return false
        val torso = outfit.gear[Equipment.CHEST] ?: return false
        if (bot.equipment[Equipment.CHEST]?.id != torso && !handler.equipment.equip(torso)) return false
        if (purpose == BotGearPurpose.MAGIC) {
            if (outfit.runes.any { (id, amount) -> bot.inventory.computeAmountForId(id) < amount }) return false
            val spell = outfit.spell ?: return false
            return if (bot.combat.magic.isAutocasting && bot.combat.magic.autocastSpell == spell) true
                else handler.combat.setAutocastSpell(spell)
        }
        clearMagic()
        if (purpose == BotGearPurpose.RANGED) {
            val ammo = outfit.gear[Equipment.AMMUNITION]
            if (ammo != null && bot.equipment.computeAmountForId(ammo) == 0 && !handler.equipment.equip(ammo)) return false
        }
        val style = BotCombatActionHandler.allowedStyles(bot, bot.combat.weapon.typeDef.styles).firstOrNull() ?: return false
        if (bot.combat.weapon.styleDef != style) bot.combat.weapon.changeStyle(style.button)
        return true
    }

    override suspend fun run(): Boolean {
        if (!bot.isAlive || bot.state != EntityState.ACTIVE) return true
        if (!runStarted && event?.canStart?.invoke() == false) return true
        maintain()
        val underground = BarrowsAreaListener.inside(bot.position)
        if (runStarted && looted()) returning = true
        if (failures >= MAX_FAILURES || System.currentTimeMillis() >= deadline - 30_000 ||
            System.currentTimeMillis() - lastProgress > 240_000) returning = true
        if (returning) {
            if (underground && !leaveUnderground()) return ++failures >= MAX_FAILURES
            if (event != null) return true
            withTimeoutOrNull(30_000) {
                if (bot.combat.inCombat()) handler.combat.fleeCombat()
                if (awaitActionSafety(ActionSafety.NON_COMBAT)) BankFetch.depositAll(bot)
            }
            return true
        }
        // With the last brother dead the reward is one click away, so neither a monster nor an empty pack comes first.
        if (rewardReady() && chest(leaving = true)) {
            failures = 0
            lastProgress = System.currentTimeMillis()
            return false
        }
        val enemies = world.locator.findNpcs(bot, Position.VIEWING_DISTANCE) {
            it.state == EntityState.ACTIVE && ((it is BarrowsBrotherNpc && it.owner === bot) ||
                (it is BarrowsTunnelNpc && it.combat.target === bot))
        }
        if (enemies.any { it is BarrowsBrotherNpc && !it.isAlive }) { delay(1.seconds); return false }
        val enemy = enemies.filter { it.isAlive }.minByOrNull { if (it is BarrowsBrotherNpc) 0 else 1 }
        if (enemy != null) {
            val current = selected
            if (current == null || !armourMatches(bot, current) || healing(bot, true) < FOOD_RESERVE ||
                !configure(enemy, current)) {
                if (!prepare()) returning = true
                return false
            }
            val status = enemy to enemy.health
            if (status != observed) { observed = status; lastProgress = System.currentTimeMillis() }
            if (bot.combat.target !== enemy) {
                if (!handler.interactions.interact(3, enemy) { isActionSafe() && enemy.isAlive && !returning }) failures++
            }
            delay(1.seconds)
            return false
        }
        bot.combat.target = null
        if (healing(bot, true) < FOOD_RESERVE || selected == null) {
            if (!prepare()) returning = true
            return false
        }
        if (!underground && event == null && !readyFor(bot, nextBrother(bot))) {
            if (!prepare() || !readyFor(bot, nextBrother(bot))) returning = true
            return false
        }
        val progressed = when {
            underground && bot.position.z == 0 -> tunnels()
            underground && bot.position.z == 3 -> crypt()
            !underground -> dig()
            else -> false
        }
        if (progressed) { failures = 0; lastProgress = System.currentTimeMillis() } else failures++
        delay(1.seconds)
        return false
    }

    private suspend fun dig(): Boolean {
        val destination = mounds.getValue(nextBrother(bot))
        if (!walk(destination, radius = 0, timeout = TRAVEL_TIME, fallback = true, attempts = TRAVEL_ATTEMPTS))
            return false
        lastProgress = System.currentTimeMillis()
        if (!runStarted && event?.canStart?.invoke() == false) return false
        if (!isActionSafe(ActionSafety.NON_COMBAT) || !handler.inventory.clickItem(1, SPADE)) return false
        val entered = waitFor(5.seconds) { BarrowsAreaListener.inside(bot.position) && bot.position.z == 3 }
        if (entered) runStarted = true
        return entered
    }

    private suspend fun crypt(): Boolean {
        val brother = BarrowsBrother.entries.minBy { it.digSpot.landing.computeLongestDistance(bot.position) }
        if (brother !in openCrypts(bot)) {
            val stairs = world.locator.findObjects(bot, 16) {
                it.def().name in StairDestination.NAMES && it.def().actions.any { action -> action.equals("Climb-up", true) }
            }.sortedBy { it.position.computeLongestDistance(bot.position) }
            return stairs.firstOrNull()?.let { stair ->
                handler.interactions.interact(1, stair) && waitFor(5.seconds) { !BarrowsAreaListener.inside(bot.position) }
            } == true
        }
        if (handler.widgets.clickDialogueOption("Yeah I'm fearless!"))
            return waitFor(5.seconds) { bot.position.z == 0 }
        if (bot.dialogues != null) {
            val before = bot.overlays.getOverlay(DialogueInterface::class.java)
            output.sendContinueDialogue()
            return waitFor(3.seconds) {
                bot.dialogues == null || bot.overlays.getOverlay(DialogueInterface::class.java) !== before
            }
        }
        val coffin = world.locator.findObjects(bot, 18) { it.id == brother.sarcophagusId }.firstOrNull() ?: return false
        if (!handler.interactions.interact(1, coffin)) return false
        return waitFor(5.seconds) {
            bot.dialogues != null || world.locator.findNpcs(bot, 16) {
                it is BarrowsBrotherNpc && it.owner === bot && it.state == EntityState.ACTIVE
            }.isNotEmpty()
        }
    }

    /**
     * Walks from room to room to the chest, and searches it.
     */
    private suspend fun tunnels(): Boolean = when {
        bot.overlays.has(BarrowsPuzzleInterface::class.java) -> answerPuzzle()
        inRoom(BarrowsTunnels.Room.CHEST) -> chest()
        else -> openDoor(BarrowsTunnels.Room.CHEST)
    }

    private fun inRoom(room: BarrowsTunnels.Room): Boolean =
        BarrowsTunnels.place(bot.position) == BarrowsTunnels.Place.InRoom(room)

    /**
     * Unlocks the doors around the chest, whose puzzle is open.
     */
    private suspend fun answerPuzzle(): Boolean {
        val answer = BarrowsVarbit.PUZZLE.read(BarrowsRun.state(bot))
        if (answer !in 0..2) return false
        // The active answer slot is supplied to the client in varbit485; the ordinary button handler validates it.
        if (!handler.widgets.clickButton(4543, 4550 + answer)) return false
        return waitFor(3.seconds) { !bot.overlays.has(BarrowsPuzzleInterface::class.java) }
    }

    private fun chestOpen(): Boolean =
        BarrowsVarbit.CHEST_OPEN.read(bot.varpManager.getValue(PersistentVarp.BARROWS_KILLS)) != 0

    private fun looted(): Boolean = BarrowsRun.state(bot) and BarrowsRun.COLLAPSING_MASK != 0

    /**
     * Whether the bot stands in the chest's room and only has to take the reward.
     */
    internal fun rewardReady(): Boolean = inRoom(BarrowsTunnels.Room.CHEST) && !looted() &&
        BarrowsRun.tunnelBrother(bot)?.let { BarrowsProgress.isKilled(bot, it) } == true &&
        (chestOpen() || livingBrothers(bot).isEmpty())

    /**
     * Searches the chest from anywhere in its room. The first search lets the last brother out; once he is dealt with,
     * the second one takes the reward, for which the bot makes room out of its empty vials and weakest food.
     *
     * @param leaving Whether the bot goes on however little food it has left.
     */
    private suspend fun chest(leaving: Boolean = false): Boolean {
        val open = chestOpen()
        while (open && event == null && bot.inventory.computeRemainingSize() < REWARD_SLOTS) {
            val expendable = bot.inventory.filterNotNull().firstOrNull { it.id == EMPTY_VIAL }
                ?: bot.inventory.filterNotNull().filter { BankFood.portion(it.id) != null }
                    .minByOrNull { BankFood.portion(it.id)!!.healing }
                ?: return false
            if (!handler.inventory.dropItem(expendable.id)) return false
        }
        val chest = world.locator.findObjectsOnTile(BarrowsChest.position) { it.id == CHEST }.firstOrNull() ?: return false
        return attend(CROSSING_TIME, leaving) {
            handler.interactions.interact(1, chest) { isActionSafe() && (leaving || !returning) } &&
                waitFor(3.seconds) { if (open) looted() else chestOpen() }
        }
    }

    /**
     * Opens the next door on the shortest way to [goal], from the room or corridor that the bot is in.
     *
     * @param leaving Whether the bot is on its way out, and so goes on however little food it has left.
     * @return Whether the bot is through the door, or has its puzzle in front of it.
     */
    private suspend fun openDoor(goal: BarrowsTunnels.Room, leaving: Boolean = false): Boolean {
        val step = BarrowsTunnels.next(BarrowsRun.state(bot), bot.position, goal) ?: return false
        val leaf = world.locator.findObjects(step.room.centre, 16) {
            (it.id == step.door.leftId || it.id == step.door.rightId) && it.position.z == bot.position.z &&
                BarrowsTunnels.opensInto(it.position, step.room)
        }.minByOrNull { it.position.computeLongestDistance(bot.position) } ?: return false
        return attend(CROSSING_TIME, leaving) {
            if (!handler.interactions.approach(leaf, timeout = CROSSING_TIME.milliseconds,
                    canContinue = { isActionSafe() && (leaving || !returning) })) return@attend false
            val from = bot.position
            handler.interactions.interact(1, leaf)
            waitFor(3.seconds) { bot.position != from || bot.overlays.has(BarrowsPuzzleInterface::class.java) }
        }
    }

    /**
     * Leaves by a teleport or, without one, on foot. The web knows the stairs of the crypts but not the tunnels, whose
     * ladder leads into the crypt that the run came through.
     */
    private suspend fun leaveUnderground(): Boolean {
        bot.combat.target = null
        clearMagic()
        val participant = event
        if (participant != null) {
            withTimeoutOrNull(15_000) {
                handler.webWalkTo(participant.spawn, radius = 3, bank = BankAccess.NONE, fallback = false)
            }
            // An event run that cannot route out still exits through the area's ordinary position cleanup.
            if (BarrowsAreaListener.inside(bot.position)) bot.move(participant.spawn)
            return true
        }
        return walkToBank() || climbOut() && walkToBank()
    }

    private suspend fun walkToBank(): Boolean {
        val arrived = handler.webWalkToNearestBank(fallback = false) != null
        return !BarrowsAreaListener.inside(bot.position) ||
            arrived && waitFor(8.seconds) { !BarrowsAreaListener.inside(bot.position) }
    }

    /**
     * Goes back through the tunnels to the ladder that this run came down.
     */
    private suspend fun climbOut(): Boolean {
        if (bot.position.z != 0) return false
        val chamber = BarrowsRun.chamber(bot) ?: return false
        val room = BarrowsTunnels.room(chamber)
        var doors = 0
        while (!inRoom(room)) {
            if (!bot.isAlive || ++doors > WAY_OUT_DOORS) return false
            // The shortest way can lead through the chest's room, whose doors may still have their puzzle.
            val passed = if (bot.overlays.has(BarrowsPuzzleInterface::class.java)) answerPuzzle()
                else openDoor(room, leaving = true)
            if (!passed) delay(1.seconds)
        }
        val ladder = world.locator.findObjects(room.centre, 16) { it.id == chamber.ladderId }.firstOrNull() ?: return false
        return attend(CROSSING_TIME, leaving = true) {
            handler.interactions.interactUntil(1, ladder) { bot.position.z == 3 }
        }
    }

    override fun paused() {
        bot.navigator.cancel(); bot.walking.clear()
    }

    override suspend fun finish() {
        tactics.stopAttending()
        if (!isPaused()) {
            bot.combat.target = null
            clearMagic()
            bot.combat.prayers.deactivateAll()
            previousRetaliate?.let { bot.sendVarp(PersistentVarp.AUTO_RETALIATE, it) }
        }
    }

    /** A piece that the bot would wear stays with it. */
    override suspend fun completed() {
        basket?.sell(bot, forThem = false)
    }

    override fun abandoned() {
        basket?.sell(bot, staying = false)
    }

    override fun dropped() {
        basket?.sell(bot, staying = false)
    }

    override fun snapshot() = BarrowsData().also {
        it.attempted = attempted; it.deadline = deadline; it.failures = failures
        it.returning = returning; it.runStarted = runStarted; it.previousRetaliate = previousRetaliate
        it.basket = basket?.save()
    }
}

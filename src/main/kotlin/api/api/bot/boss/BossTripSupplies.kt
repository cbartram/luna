package api.bot.boss

import api.attr.Attr
import api.bot.action.BotCombatActionHandler
import api.bot.action.BotSupplyPurchase
import api.bot.action.BotSupplySources
import api.bot.action.CombatLoadout
import api.bot.action.trading.BotPotionDemand
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradePurpose
import api.bot.bank.BankFetch
import api.bot.bank.BankFood
import api.bot.isRealBot
import api.predef.firemaking
import api.predef.ext.totalItemAmount
import engine.bot.gear.BotEquipmentPreferences
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotGearSelector
import game.bot.scripts.BarrowsBotScript
import game.bot.scripts.food.BuyFoodNearbyScript
import game.content.dragonSlayer.DragonSlayer
import game.player.item.consume.food.Food
import game.player.item.consume.potion.Potion
import game.player.item.consume.potion.PotionFamily
import game.skill.firemaking.Firemaking
import game.skill.firemaking.lightSource.LightSource
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.combat.Weapon
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * Sources the missing physical provisions for one Mole, KBD or Barrows outing through ordinary purchases.
 * The combat script rechecks admission after shopping and keeps the same preparation across a trade pause.
 *
 * @author lare96
 */
internal class BossTripSupplies(private val bot: Bot) {
    companion object {
        const val CANDLE_LANTERN = 4531
        private val RETRY = 20.minutes
        private val SHOPPING_TIME = 8.minutes
        private val meals = listOf(Food.PLAIN_PIZZA, Food.APPLE_PIE, Food.MEAT_PIZZA, Food.PINEAPPLE_PIZZA,
            Food.BASS, Food.TUNA, Food.LOBSTER, Food.SWORDFISH, Food.CHOCOLATE_BOMB, Food.MONKFISH, Food.KARAMBWAN,
            Food.SHARK, Food.SEA_TURTLE, Food.MANTA_RAY, Food.TUNA_POTATO).map { it.id }

        /**
         * The least defence of each piece to buy. Together they reach [BossReadiness.armourFloor].
         */
        private val MELEE_ARMOUR = mapOf(Equipment.CHEST to 55, Equipment.LEGS to 29, Equipment.HEAD to 16)
        private val RANGED_ARMOUR = mapOf(Equipment.CHEST to 30, Equipment.LEGS to 15)
        private val retryAt = Attr.map<BossTarget, Long>()
        private val barrowsRetryAt = Attr.long()
        private val prayerPotions by lazy {
            listOf(Potion.PRAYER_POTION, Potion.SUPER_RESTORE).map(PotionFamily::forPotion)
        }

        fun supports(target: BossTarget): Boolean =
            target == BossTarget.MOLE || target == BossTarget.KBD || target == BossTarget.SCURRIUS ||
                target in WildernessBossTrip.TARGETS

        fun mayStart(bot: Bot, target: BossTarget): Boolean = supports(target) && bot.isRealBot() && !bot.isTemporary &&
            System.currentTimeMillis() >= (bot.attributes()[retryAt.attr][target] ?: 0L) &&
            BotSupplyPurchase(bot, bot.actionHandler).safe()

        /**
         * Whether the bot may go shopping for a visit to the Barrows, which it does at most once per [RETRY].
         */
        fun mayStartBarrows(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary &&
            System.currentTimeMillis() >= bot.attributes()[barrowsRetryAt.attr] &&
            BotSupplyPurchase(bot, bot.actionHandler).safe()

        /**
         * Quotes the missing Mole travel tools within the normal boss shopping allowance.
         */
        fun canBuyMoleTools(bot: Bot): Boolean {
            if (!mayStart(bot, BossTarget.MOLE)) return false
            val coins = BotSupplyPurchase(bot, bot.actionHandler).coins()
            return MoleTravelSupplies.canPrepare(bot, shoppingAllowance(bot, coins))
        }

        private fun shoppingAllowance(bot: Bot, coins: Long): Long =
            (coins * BotTradeIntentions.budgetFraction(bot, BotTradePurpose.BUY)).toLong()
    }

    private val purchase = BotSupplyPurchase(bot, bot.actionHandler)
    private var deadline = 0L
    private var purseFloor = 0L
    private val attempts = mutableMapOf<Pair<Int, Boolean>, Int>()

    suspend fun prepare(target: BossTarget, group: Boolean, purpose: BotGearPurpose, allowed: () -> Boolean) {
        if (target in WildernessBossTrip.TARGETS && !WildernessBossTrip.hasPotions(bot)) {
            WildernessBossTrip.wantPotions(bot)
            return
        }
        if (deadline == 0L) {
            if (!mayStart(bot, target)) return
            open()
            bot.attributes()[retryAt.attr][target] = System.currentTimeMillis() + RETRY.inWholeMilliseconds
        }
        fun shopping() = allowed() && purchase.safe() && System.currentTimeMillis() < deadline

        if (!shopping()) return
        val supplyIds = when (target) {
            BossTarget.MOLE -> listOf(GiantMoleTrip.SPADE, Firemaking.TINDERBOX) +
                LightSource.entries.flatMap { listOf(it.lit, it.unlit) }
            BossTarget.KBD -> listOf(DragonSlayer.ANTI_DRAGON_SHIELD) + BossReadiness.poisonCures
            else -> emptyList()
        }
        bankNotes(notes(meals + supplyIds))
        if (target == BossTarget.MOLE) {
            prepareMoleTools(::shopping)
        } else if (target == BossTarget.KBD) {
            buyOne(listOf(DragonSlayer.ANTI_DRAGON_SHIELD), ::shopping)
            if (!bot.status.isAntiPoison() && BossReadiness.poisonCures.none { bot.totalItemAmount(it) > 0 }) {
                buyOne(BossReadiness.poisonCures, ::shopping)
            }
        }
        if (!shopping()) return
        buyFood(BossFood.policy(target, group), allowed = ::shopping)
        if (shopping() && BossReadiness.loadout(bot, target, group, purpose) == null) {
            buyGear(target, group, purpose, ::shopping)
        }
        if (BossReadiness.ready(bot, target, group, purpose)) bot.attributes()[retryAt.attr].remove(target)
    }

    /**
     * Starts the clock and sets aside the coins that this outing's shopping must leave.
     */
    private fun open() {
        deadline = System.currentTimeMillis() + SHOPPING_TIME.inWholeMilliseconds
        val coins = purchase.coins()
        purseFloor = coins - shoppingAllowance(bot, coins)
    }

    /**
     * Buys what a visit to the Barrows lacks: food for [food] from other players or else at a shop that is not too far
     * off, [doses] of prayer potions as far as other players sell them, since no shop does, and a spade. What stays
     * short is wanted from then on, so that the bot buys or makes it when it comes by.
     *
     * Buying from a player hands over to a trade, which pauses the script that shops. It calls this again on the same
     * object when it goes on, until [allowed] still holds at the end.
     *
     * @param fed Whether the bot owns enough food, and needs none to be bought.
     */
    suspend fun prepareBarrows(food: BankFood.Budget, doses: Int, fed: () -> Boolean, allowed: () -> Boolean) {
        if (deadline == 0L) {
            if (!mayStartBarrows(bot)) return
            open()
            bot.attributes()[barrowsRetryAt.attr] = System.currentTimeMillis() + RETRY.inWholeMilliseconds
        }
        bankNotes(notes(meals + prayerPotions.flatMap { it.ids } + BarrowsBotScript.SPADE))
        if (!allowed()) return
        fun shopping() = allowed() && purchase.safe() && System.currentTimeMillis() < deadline
        if (!fed()) buyFood(food, sellers = true, allowed = ::shopping)
        for (bulk in listOf(false, true)) {
            if (!fed() && shopping()) {
                BuyFoodNearbyScript.buy(bot, bot.actionHandler, BankFood.HEALING_SLOTS, ::shopping, bulk,
                    BankFood.ids(food.minimumBiteHealing).filterTo(HashSet()) { BankFood.portion(it) != null })
            }
        }
        buyPrayer(doses, ::shopping)
        buyOne(listOf(BarrowsBotScript.SPADE), ::shopping)
        if (!allowed()) return
        if (bot.totalItemAmount(BarrowsBotScript.SPADE) == 0) {
            BotTradeIntentions.recordStockTarget(bot, BarrowsBotScript.SPADE, 1)
        }
        if (prayerDoses() < doses) BotPotionDemand.request(bot, Potion.PRAYER_POTION)
    }

    private fun prayerDoses(): Int = prayerPotions.sumOf { family ->
        family.ids.sumOf { bot.totalItemAmount(it) * family.doses(it) }
    }

    /**
     * Buys the bottles that cost least for each dose until the bot owns [doses].
     */
    private suspend fun buyPrayer(doses: Int, allowed: () -> Boolean) {
        repeat(4) {
            val missing = doses - prayerDoses()
            if (missing <= 0 || !allowed()) return
            val quote = prayerPotions.asSequence().flatMap { family ->
                family.ids.asSequence().flatMap { id ->
                    val each = family.doses(id)
                    largestQuotes(id, (missing + each - 1) / each).asSequence().map { it to it.item.amount * each }
                }
            }.minByOrNull { (quote, bought) -> quote.coins.toDouble() / bought }?.first ?: return
            buy(quote, allowed)
        }
    }

    private suspend fun prepareMoleTools(allowed: () -> Boolean) {
        if (GiantMoleTrip.suppliesOwned(bot) || !allowed()) return
        val remaining = deadline - System.currentTimeMillis()
        if (withTimeoutOrNull(remaining) {
                MoleTravelSupplies.buyMissing(bot, purchase.coins() - purseFloor, allowed)
            } == true) return

        buyOne(listOf(GiantMoleTrip.SPADE), allowed)
        if (GiantMoleTrip.lightOwned(bot)) return
        val canLightOwned = LightSource.entries.any {
            !it.naked && it.brightness > 0 && bot.firemaking.level >= it.level && bot.totalItemAmount(it.unlit) > 0
        }
        if (canLightOwned) buyOne(listOf(Firemaking.TINDERBOX), allowed)
        if (!GiantMoleTrip.lightOwned(bot)) {
            buyOne(listOf(CANDLE_LANTERN) + LightSource.entries.filter { !it.naked && it.brightness > 0 }
                .map { it.lit }.filter { it != CANDLE_LANTERN }, allowed)
        }
    }

    private suspend fun buyOne(ids: List<Int>, allowed: () -> Boolean) {
        repeat(3) {
            if (!allowed() || ids.any { bot.totalItemAmount(it) > 0 }) return
            val quote = ids.asSequence().flatMap { quotes(it, 1).asSequence() }.minByOrNull { it.coins } ?: return
            buy(quote, allowed)
        }
    }

    /**
     * Buys food until the bot owns the healing of [policy]. The bot asks for it first, because a player's food is only
     * bought by a bot that wants some. What it doesn't get now it still wants for a while.
     *
     * @param sellers Whether to buy from players only, who stand at the markets near the banks.
     */
    private suspend fun buyFood(policy: BankFood.Budget, sellers: Boolean = false, allowed: () -> Boolean) {
        if (BankFood.availableHealing(BankFood.stock(bot.inventory, bot.bank), policy) < policy.requiredHealing) {
            BotTradeIntentions.requestFood(bot, BankFood.HEALING_SLOTS, policy.minimumBiteHealing)
        }
        repeat(4) {
            if (!allowed()) return
            val owned = BankFood.stock(bot.inventory, bot.bank)
            val currentHealing = BankFood.availableHealing(owned, policy)
            if (currentHealing >= policy.requiredHealing) return
            val options = meals.asSequence().flatMap { id ->
                val portion = BankFood.portion(id)?.takeIf { it.biteHealing >= policy.minimumBiteHealing }
                    ?: return@flatMap emptySequence()
                val amount = owned[id]?.coerceAtMost(20) ?: 0
                fun healing(units: Int) = BankFood.availableHealing(owned + (id to (amount + units)), policy)
                val minUseful = ((policy.requiredHealing - currentHealing + portion.healing - 1) / portion.healing)
                val target = (minUseful..20).firstOrNull { healing(it) >= policy.requiredHealing } ?: 20
                largestQuotes(id, target, sellers).asSequence().mapNotNull { quote ->
                    val after = healing(quote.item.amount)
                    Triple(quote, after >= policy.requiredHealing, after - currentHealing).takeIf { it.third > 0 }
                }
            }.minWithOrNull(
                compareByDescending<Triple<BotSupplyPurchase.Quote, Boolean, Int>> { it.second }
                    .thenBy { if (it.second) it.first.coins.toDouble() else it.first.coins.toDouble() / it.third }
                    .thenByDescending { it.third }.thenBy { it.first.item.id }) ?: return
            buy(options.first, allowed)
        }
    }

    /**
     * Buys the cheapest pieces that together meet [BossReadiness.gearReady], leaving out slots the bot owns one for.
     */
    private suspend fun buyGear(target: BossTarget, group: Boolean, purpose: BotGearPurpose, allowed: () -> Boolean) {
        val armour = when (purpose) {
            BotGearPurpose.MELEE -> MELEE_ARMOUR
            BotGearPurpose.RANGED -> RANGED_ARMOUR
            else -> mapOf(Equipment.CHEST to 0, Equipment.LEGS to 0)
        }
        for (slot in listOf(Equipment.WEAPON) + armour.keys) {
            if (!allowed()) return
            val options = BotGearSelector.ALL_GEAR.value[slot].filter { item ->
                item.def.value.meetsAllRequirements(bot) && BotEquipmentPreferences.supports(item, setOf(purpose)) &&
                    if (slot == Equipment.WEAPON) usableWeapon(item.id, target, purpose) &&
                        BossReadiness.weaponPower(bot, item.id, purpose) >= BossReadiness.weaponFloor(target, group)
                    else BossReadiness.armourDefence(listOf(item.id)) >= armour.getValue(slot)
            }.map { it.id }.distinct()
            buyOne(options, allowed)
        }
        if (purpose != BotGearPurpose.RANGED || !allowed()) return
        val weapons = BotGearSelector.ALL_GEAR.value[Equipment.WEAPON].filter {
            bot.totalItemAmount(it.id) > 0 && it.def.value.meetsAllRequirements(bot) && usableWeapon(it.id, target, purpose)
        }.mapTo(hashSetOf()) { it.id }
        val ammo = weapons.asSequence().flatMap { CombatLoadout.requestedAmmo(it) }
            .flatMap { it.ammo.asSequence() }.filter {
                EquipmentDefinition.ALL.get(it).map { def -> def.meetsAllRequirements(bot) }.orElse(false) &&
                    weapons.any { weapon -> BossReadiness.weaponPower(bot, weapon, purpose, it) >=
                        BossReadiness.weaponFloor(target, group) }
            }.distinct().toList()
        if (ammo.any { bot.totalItemAmount(it) >= 100 }) return
        val quote = ammo.flatMap { id -> quotes(id, 100 - bot.totalItemAmount(id)) }
            .minByOrNull { it.coins } ?: return
        buy(quote, allowed)
    }

    private fun usableWeapon(id: Int, target: BossTarget, purpose: BotGearPurpose): Boolean {
        val weapon = WeaponDefinition.ALL.get(id).orElse(null) ?: return false
        if (purpose == BotGearPurpose.MAGIC) return false // Native magic preparation handles staff and runes.
        if (target == BossTarget.KBD && BotGearSelector.ALL_GEAR_IDS.value[id]?.def?.value?.isTwoHanded == true) return false
        if (purpose == BotGearPurpose.RANGED && weapon.type !in Weapon.BOWS)
            return false
        if (purpose == BotGearPurpose.MELEE && weapon.type in Weapon.BOWS + CombatLoadout.thrown) return false
        return BotCombatActionHandler.allowedStyles(bot, weapon.typeDef.styles).isNotEmpty()
    }

    private fun notes(ids: List<Int>): Set<Int> = ids.mapNotNull {
        ItemDefinition.ALL.get(it).orElse(null)?.notedId?.orElse(-1)?.takeIf { note -> note >= 0 }
    }.toSet()

    private suspend fun bankNotes(notes: Set<Int>) {
        if (bot.inventory.any { it != null && it.id in notes }) BankFetch.depositAll(bot)
    }

    private fun quote(id: Int, quantity: Int, alternate: Boolean): BotSupplyPurchase.Quote? {
        if (quantity < 1 || exhausted(id, alternate)) return null
        val offer = if (alternate) purchase.alternateQuote(id, quantity) else {
            BotSupplySources.reachableQuote(bot, id, quantity)?.takeIf { it.quantity == quantity }?.let {
                BotSupplyPurchase.Quote(Item(id, quantity), it.maximumUnitPrice, it.totalCoins + quantity, false)
            }
        }
        return offer?.takeIf { it.coins in 1..(purchase.coins() - purseFloor) }
    }

    private fun quotes(id: Int, quantity: Int): List<BotSupplyPurchase.Quote> =
        listOfNotNull(quote(id, quantity, false), quote(id, quantity, true))

    private fun largestQuotes(id: Int, maximum: Int, sellers: Boolean = false): List<BotSupplyPurchase.Quote> =
        (if (sellers) listOf(true) else listOf(false, true)).mapNotNull { alternate ->
            if (exhausted(id, alternate)) return@mapNotNull null
            var low = 1
            var high = maximum
            var best: BotSupplyPurchase.Quote? = null
            while (low <= high) {
                val quantity = (low + high) / 2
                val offer = quote(id, quantity, alternate)
                if (offer == null) high = quantity - 1
                else {
                    best = offer
                    low = quantity + 1
                }
            }
            best
        }

    private fun exhausted(id: Int, alternate: Boolean): Boolean = (attempts[id to alternate] ?: 0) >= 2

    private suspend fun buy(quote: BotSupplyPurchase.Quote, allowed: () -> Boolean) {
        val remaining = deadline - System.currentTimeMillis()
        if (remaining <= 0L || !allowed() || exhausted(quote.item.id, quote.alternate)) return
        attempts.merge(quote.item.id to quote.alternate, 1, Int::plus)
        withTimeoutOrNull(remaining) {
            purchase.buy(quote, allowed)
            val note = ItemDefinition.ALL.get(quote.item.id).map { it.notedId.orElse(-1) }.orElse(-1)
            if (allowed() && note >= 0) bankNotes(setOf(note))
        }
    }
}

package api.bot.boss

import api.attr.Attr
import api.bot.action.BotCombatActionHandler
import api.bot.action.BotSupplyPurchase
import api.bot.action.BotSupplySources
import api.bot.action.CombatLoadout
import api.bot.action.trading.BotExchangePricing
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
import game.bot.scripts.food.BuyFoodAtMarketScript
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
internal class BossTripSupplies(private val bot: Bot, private val visitFloor: Long? = null) {
    companion object {
        const val CANDLE_LANTERN = 4531
        private val RETRY = 20.minutes
        private val SHOPPING_TIME = 8.minutes

        /** The hitpoints that a piece of the food sold at markets heals, about. */
        private const val MARKET_BITE = 12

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
                target == BossTarget.VETION || target == BossTarget.CALLISTO || target == BossTarget.VENENATIS ||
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
         * The shopping for a visit got the bot what it needs, so it may shop again at once, for example in the middle
         * of the run.
         */
        fun barrowsSupplied(bot: Bot) {
            bot.attributes()[barrowsRetryAt.attr] = 0L
        }

        /**
         * Whether the bot's shopping allowance pays at guide prices for [healing] hitpoints of food that heals [least] a
         * bite, [doses] of prayer potions and [items]. Anything without a guide price counts as free.
         */
        fun canPayBarrows(bot: Bot, least: Int, healing: Int, doses: Int, items: Map<Int, Int>): Boolean {
            fun guide(id: Int) = bot.world.economy.getPrice(id).coerceAtLeast(0L)
            var cost = items.entries.sumOf { (id, amount) -> guide(id) * amount }
            if (healing > 0) cost += meals.mapNotNull { id ->
                val portion = BankFood.portion(id)?.takeIf { it.biteHealing >= least } ?: return@mapNotNull null
                guide(id).takeIf { it > 0 }?.times((healing + portion.healing - 1) / portion.healing)
            }.minOrNull() ?: 0L
            if (doses > 0) cost += prayerPotions.flatMap { family ->
                family.ids.mapNotNull { id ->
                    val each = family.doses(id)
                    guide(id).takeIf { it > 0 }?.times((doses + each - 1) / each)
                }
            }.minOrNull() ?: 0L
            return cost <= 0L || cost <= shoppingAllowance(bot, BotSupplyPurchase(bot, bot.actionHandler).coins())
        }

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
    private var purseFloor = visitFloor ?: 0L

    /** The coins that the shopping must leave, once it has started. A later shopping of the visit leaves them too. */
    val floor: Long? get() = visitFloor ?: purseFloor.takeIf { deadline != 0L }
    private var marketSince = 0L
    private var visitedMarket = false
    private val attempts = mutableMapOf<Pair<Int, Boolean>, Int>()

    suspend fun prepare(target: BossTarget, group: Boolean, purpose: BotGearPurpose, allowed: () -> Boolean) {
        if ((target in WildernessBossTrip.TARGETS || target == BossTarget.VETION || target == BossTarget.CALLISTO ||
                target == BossTarget.VENENATIS) && !WildernessBossTrip.hasPotions(bot)) {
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
        if (visitFloor == null) purseFloor = coins - shoppingAllowance(bot, coins)
    }

    /**
     * Buys what a visit to the Barrows lacks: food for [food] from other players, at a market or at a shop that is not
     * too far off, [doses] of prayer potions as far as other players sell them, since no shop does, [runes] and a
     * spade. Food, doses and the spade that stay short are wanted from then on, so that the bot buys or makes them when
     * it comes by.
     *
     * Buying from a player hands over to a trade, and a market to a script of its own, which pause the script that
     * shops. It calls this again on the same object when it goes on, until [allowed] still holds at the end.
     *
     * @param needed The hitpoints of food without which the visit does not set off.
     * @param runes How many of each rune the bot has to own.
     * @param fed Whether the bot owns enough food, and needs none to be bought.
     */
    suspend fun prepareBarrows(food: BankFood.Budget, needed: Int, doses: Int, runes: Map<Int, Int>,
                               fed: () -> Boolean, allowed: () -> Boolean) {
        if (deadline == 0L) {
            if (!mayStartBarrows(bot)) return
            open()
            bot.attributes()[barrowsRetryAt.attr] = System.currentTimeMillis() + RETRY.inWholeMilliseconds
        }
        // The time at a market does not count against the time for shopping.
        backFromMarket()
        keepSupplies(food, doses, runes)
        bankNotes(notes(meals + prayerPotions.flatMap { it.ids } + BarrowsBotScript.SPADE))
        if (!allowed()) return
        fun shopping() = allowed() && purchase.safe() && System.currentTimeMillis() < deadline
        if (!fed()) buyFood(food, sellers = true, allowed = ::shopping)
        buyPrayer(doses, ::shopping)
        buyOne(listOf(BarrowsBotScript.SPADE), ::shopping)
        buyRunes(runes, ::shopping)
        keepSupplies(food, doses, runes)
        val missing = needed - BankFood.availableHealing(BankFood.stock(bot.inventory, bot.bank), food)
        if (!fed() && missing > 0 && shopping() && goToMarket(missing, food.minimumBiteHealing)) return
        for (bulk in listOf(false, true)) {
            if (!fed() && shopping()) {
                BuyFoodNearbyScript.buy(bot, bot.actionHandler, BankFood.HEALING_SLOTS, ::shopping, bulk,
                    BankFood.ids(food.minimumBiteHealing).filterTo(HashSet()) { BankFood.portion(it) != null },
                    allowance())
            }
        }
        keepSupplies(food, doses, runes)
        if (!allowed()) return
        if (bot.totalItemAmount(BarrowsBotScript.SPADE) == 0) {
            BotTradeIntentions.recordStockTarget(bot, BarrowsBotScript.SPADE, 1)
        }
        if (prayerDoses() < doses) BotPotionDemand.request(bot, Potion.PRAYER_POTION)
    }

    /**
     * Notes the supplies of the visit as stock that the bot needs, so that it doesn't sell them again before the run:
     * [runes], and of what it owns the food for [food] and the bottles for [doses]. The notes run out on their own.
     */
    internal fun keepSupplies(food: BankFood.Budget, doses: Int, runes: Map<Int, Int>) {
        for ((id, amount) in runes) BotTradeIntentions.recordStockTarget(bot, id, amount)
        var healing = food.requiredHealing
        for (id in meals) {
            val portion = BankFood.portion(id)?.takeIf { it.biteHealing >= food.minimumBiteHealing } ?: continue
            val pieces = minOf(bot.totalItemAmount(id), (healing + portion.healing - 1) / portion.healing)
            if (pieces <= 0) continue
            BotTradeIntentions.recordStockTarget(bot, id, pieces)
            healing -= pieces * portion.healing
        }
        var wanted = doses
        for (family in prayerPotions) for (id in family.ids) {
            val each = family.doses(id)
            val bottles = minOf(bot.totalItemAmount(id), (wanted + each - 1) / each)
            if (bottles <= 0) continue
            BotTradeIntentions.recordStockTarget(bot, id, bottles)
            wanted -= bottles * each
        }
    }

    /**
     * @return The coins that the shopping may still spend.
     */
    private fun allowance(): Long = (purchase.coins() - purseFloor).coerceAtLeast(0L)

    /**
     * Sends the bot to buy food from the traders of a market for [missing] hitpoints, once in a shopping, within the
     * coins that the shopping may still spend.
     *
     * @return Whether it set off, which pauses the script that shops.
     */
    internal fun goToMarket(missing: Int, least: Int, now: Long = System.currentTimeMillis(),
                            sells: () -> Boolean = { BuyFoodAtMarketScript.mayTry(bot, false, least) }): Boolean {
        if (visitedMarket || !sells()) return false
        visitedMarket = true
        marketSince = now
        val bites = ((missing + MARKET_BITE - 1) / MARKET_BITE).coerceIn(1, BankFood.HEALING_SLOTS)
        bot.scriptStack.pushHead(BuyFoodAtMarketScript(bot, bites, false, least, allowance()))
        return true
    }

    /**
     * Gives the shopping back the time that the bot spent at a market.
     */
    internal fun backFromMarket(now: Long = System.currentTimeMillis()) {
        if (marketSince <= 0L) return
        deadline += now - marketSince
        marketSince = 0L
    }

    /**
     * Buys the runes that the bot lacks from shops or other players, at no more than the exchange's highest price.
     */
    internal suspend fun buyRunes(runes: Map<Int, Int>, allowed: () -> Boolean,
                                  offers: (Int, Int) -> List<BotSupplyPurchase.Quote> = { id, amount ->
                                      largestQuotes(id, amount) },
                                  pay: suspend (BotSupplyPurchase.Quote) -> Unit = { buy(it, allowed) }) {
        for ((id, amount) in runes) {
            val guide = bot.world.economy.getPrice(id)
            if (guide < 1L) continue
            for (attempt in 0 until 4) {
                val owned = bot.totalItemAmount(id)
                if (owned >= amount || !allowed()) break
                val quote = offers(id, amount - owned)
                    .filter { it.unitPrice <= BotExchangePricing.highest(guide) && it.coins <= allowance() }
                    .minByOrNull { it.coins.toDouble() / it.item.amount } ?: break
                pay(quote)
            }
        }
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
        // The loadout for these takes a crushing weapon only, so no other one is worth buying.
        if (target in BossReadiness.CRUSHED && id !in VetionBotFight.WEAPONS) return false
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

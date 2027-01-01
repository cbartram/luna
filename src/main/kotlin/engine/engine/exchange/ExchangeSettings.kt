package engine.exchange

/**
 * Settings of the Grand Exchange, read from the `exchange` section of `data/luna.jsonc`. Missing fields, and a missing
 * section, keep the defaults below. Changes take effect on server restart.
 *
 * @author cbartram
 */
class ExchangeSettings(
    private val enabled: Boolean = false,
    private val slots: Int = 8,
    private val offlinePauseDays: Int = 7,
    private val taxEnabled: Boolean = false,
    private val taxPercent: Int = 2,
    private val buyLimitMultiplier: Double = 1.0,
    private val botShare: Double = 0.9,
    private val botMinOffer: Int = 100,
    private val botBuyShare: Double = 0.5,
    private val botMinBid: Int = 25,
    private val botPriceStep: Int = 5,
    private val botPriceWaitMinutes: Int = 60,
    private val botPriceLimit: Int = 5,
    private val botItemShare: Double = 0.25,
    private val botPriceCatchUp: Int = 6
) {

    /**
     * If the exchange is open to new offers. [GrandExchange] does not read this, so whoever places an offer for a player
     * or a bot checks it.
     */
    fun enabled() = enabled

    /**
     * How many offers one account can have at once.
     */
    fun slots() = slots

    /**
     * After how many days logged out the offers of an account stop trading.
     */
    fun offlinePauseDays() = offlinePauseDays

    /**
     * If sellers pay the sales tax. Only [GrandExchange] reads this, others ask [GrandExchange.saleTax].
     */
    fun taxEnabled() = taxEnabled

    /**
     * The sales tax in percent of the price of each item.
     */
    fun taxPercent() = taxPercent

    /**
     * What the buy limit of every item is multiplied by.
     */
    fun buyLimitMultiplier() = buyLimitMultiplier

    /**
     * The part of the selling visits of bots that goes to the exchange instead of a market or a shop, from 0 to 1.
     */
    fun botShare() = botShare

    /**
     * What a lot has to be worth, at the price that is asked, for a bot to offer it.
     */
    fun botMinOffer() = botMinOffer

    /**
     * The part of the coins of a bot that can be in its buy offers, from 0 to 1.
     */
    fun botBuyShare() = botBuyShare

    /**
     * What a buy offer of a bot has to be worth.
     */
    fun botMinBid() = botMinBid

    /**
     * By about how many percent of its own price a bot changes the price of an offer that does not trade.
     */
    fun botPriceStep() = botPriceStep

    /**
     * After about how many minutes without a trade a bot changes the price of an offer.
     */
    fun botPriceWaitMinutes() = botPriceWaitMinutes

    /**
     * How many times what an item usually costs a bot asks or bids at most, and by how many times less at least.
     */
    fun botPriceLimit() = botPriceLimit

    /**
     * The part of the coins of a bot that can be in its offer to buy one item, above 0 and at most 1.
     */
    fun botItemShare() = botItemShare

    /**
     * How many missed steps a bot takes at most at one visit.
     */
    fun botPriceCatchUp() = botPriceCatchUp
}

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
    private val offlinePauseDays: Int = 7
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
}

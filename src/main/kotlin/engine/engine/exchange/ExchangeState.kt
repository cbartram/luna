package engine.exchange

/**
 * Everything that the Grand Exchange has to know after a restart.
 *
 * @param nextId The id of the next offer.
 * @param offers Every offer in a slot, the oldest first.
 * @param limits The running buy limits.
 * @param away Since when each account that is logged out has been so.
 * @param history The finished offers that are kept, the oldest of each account first.
 * @author cbartram
 */
data class ExchangeState(
    val nextId: Long,
    val offers: List<ExchangeOffer>,
    val limits: List<BuyCount>,
    val away: Map<String, Long>,
    val history: List<FinishedOffer>
)

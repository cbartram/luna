package engine.bot.dashboard

import engine.exchange.OfferState
import engine.exchange.OfferType
import java.time.Instant

/*
 * What the routes about the Grand Exchange answer with. All of it is immutable, so any thread may read it. In JSON,
 * times are in epoch milliseconds and a property that is `null` is left out. docs/DASHBOARD.md describes the fields.
 *
 * @author cbartram
 */

data class ExchangeSnapshot(val time: Instant,
                            val hours: Int,
                            val enabled: Boolean,
                            val taxOn: Boolean,
                            val now: OnOffer,
                            val totals: Totals,
                            val before: Totals?,
                            val openBefore: MarketThen?,
                            val hourly: List<ExchangeHour>,
                            val mostTraded: List<TradedItem>,
                            val wanted: List<OneSidedItem>,
                            val offered: List<OneSidedItem>,
                            val traders: List<Trader>,
                            val latest: List<DealSnapshot>,
                            val since: Instant?)

data class OnOffer(val openOffers: Int,
                   val buyOffers: Int,
                   val sellOffers: Int,
                   val coinsHeld: Long,
                   val goodsValue: Long)

data class MarketThen(val openOffers: Int, val coinsHeld: Long, val goodsValue: Long)

data class Amounts(val trades: Int, val quantity: Long, val value: Long)

data class Totals(val all: Amounts,
                  val exchange: Amounts,
                  val hand: Amounts,
                  val tax: Long,
                  val exchangeShare: Double?,
                  val endedOffers: Int,
                  val filledOffers: Int,
                  val filledShare: Double?,
                  val medianFillSeconds: Long?)

data class ExchangeHour(val time: Instant, val exchange: Amounts, val hand: Amounts, val tax: Long)

data class TradedItem(val id: Int,
                      val name: String,
                      val trades: Int,
                      val quantity: Long,
                      val value: Long,
                      val lastPrice: Int)

data class OneSidedItem(val id: Int, val name: String, val quantity: Long, val offers: Int, val price: Int)

data class Trader(val username: String,
                  val trades: Int,
                  val bought: Long,
                  val sold: Long,
                  val value: Long,
                  val profit: Long)

/** A trade on the exchange. A side without a name is a real player. */
data class DealSnapshot(val time: Instant,
                        val id: Int,
                        val name: String,
                        val quantity: Long,
                        val price: Int,
                        val value: Long,
                        val tax: Long,
                        val seller: String?,
                        val buyer: String?,
                        val buyerCameLast: Boolean,
                        val sellerWaitedSeconds: Long?,
                        val buyerWaitedSeconds: Long?)

data class ExchangeItemsSnapshot(val time: Instant,
                                 val hours: Int,
                                 val enabled: Boolean,
                                 val items: List<ExchangeItem>,
                                 val since: Instant?)

data class ExchangeItem(val id: Int,
                        val name: String,
                        val bestBuy: Int?,
                        val bestSell: Int?,
                        val wanted: Long,
                        val offered: Long,
                        val trades: Int,
                        val quantity: Long,
                        val value: Long,
                        val lastPrice: Int?,
                        val guide: Long,
                        val before: Long)

data class ExchangeItemSnapshot(val time: Instant,
                                val hours: Int,
                                val enabled: Boolean,
                                val id: Int,
                                val name: String,
                                val tradeable: Boolean,
                                val guide: Long,
                                val buyLimit: Int?,
                                val bestBuy: Int?,
                                val bestSell: Int?,
                                val wanted: Long,
                                val offered: Long,
                                val buyOffers: Int,
                                val sellOffers: Int,
                                val lastPrice: Int?,
                                val lastTrade: Instant?,
                                val buyLevels: List<BookLevel>,
                                val sellLevels: List<BookLevel>,
                                val offers: List<BookOffer>,
                                val trades: Int,
                                val quantity: Long,
                                val value: Long,
                                val buyers: List<ItemTrader>,
                                val sellers: List<ItemTrader>,
                                val hourly: List<PriceHour>,
                                val latest: List<DealSnapshot>,
                                val since: Instant?)

data class BookLevel(val price: Int, val quantity: Long, val offers: Int)

/**
 * An open offer. One of a real player has no [username], and its [quantity] is what is left to trade.
 */
data class BookOffer(val type: OfferType,
                     val username: String?,
                     val quantity: Int,
                     val filled: Int?,
                     val price: Int,
                     val placedAt: Instant?,
                     val paused: Boolean?)

/** Who bought or sold an item. All real players together have no [username]. */
data class ItemTrader(val username: String?, val trades: Int, val quantity: Long, val value: Long)

data class PriceSide(val quantity: Long, val price: Long)

/** What was paid on average in one hour, by which side came last to the trade. */
data class PriceHour(val time: Instant, val buyerLast: PriceSide?, val sellerLast: PriceSide?)

data class ExchangeBotSnapshot(val time: Instant,
                               val hours: Int,
                               val enabled: Boolean,
                               val username: String,
                               val used: Boolean,
                               val taxOn: Boolean,
                               val offers: List<BotOffer>,
                               val finished: List<EndedOffer>,
                               val moreFinished: Boolean,
                               val earned: Long,
                               val spent: Long,
                               val tax: Long,
                               val profit: Long,
                               val items: List<ItemResult>,
                               val limits: List<LimitSnapshot>,
                               val since: Instant?)

/** An offer in a slot, which counts from 0. */
data class BotOffer(val slot: Int,
                    val type: OfferType,
                    val id: Int,
                    val name: String,
                    val quantity: Int,
                    val filled: Int,
                    val price: Int,
                    val guide: Long,
                    val placedAt: Instant,
                    val state: OfferState,
                    val paused: Boolean,
                    val readyItems: Int,
                    val readyCoins: Long,
                    val tax: Long)

data class EndedOffer(val type: OfferType,
                      val id: Int,
                      val name: String,
                      val quantity: Int,
                      val filled: Int,
                      val price: Int,
                      val coins: Long,
                      val tax: Long,
                      val placedAt: Instant,
                      val endedAt: Instant,
                      val reason: String)

data class ItemResult(val id: Int,
                      val name: String,
                      val bought: Long,
                      val spent: Long,
                      val sold: Long,
                      val earned: Long,
                      val resold: Long,
                      val profit: Long)

data class LimitSnapshot(val id: Int, val name: String, val limit: Int, val bought: Long, val resetsAt: Instant)

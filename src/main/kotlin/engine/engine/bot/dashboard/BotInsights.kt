package engine.bot.dashboard

import engine.coins.CoinLedger
import engine.coins.offerCoins
import api.bot.isRealBot
import api.drops.DropTableHandler
import engine.exchange.OfferType
import engine.bot.gear.BotItemTracker.Companion.itemOwnershipRevision
import engine.exchange.ExchangeOffer
import game.content.privateLair.LairCopy
import io.luna.game.GameService
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.bot.Bot
import io.luna.game.persistence.PlayerData
import io.luna.game.task.Task
import org.apache.logging.log4j.LogManager
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier

/**
 * What the bot dashboard tells about the world beyond the bots that are online now: every bot with its levels, who knows
 * whom, how the last days went, what goes wrong, the economy, and what monsters drop.
 *
 * It follows the world from [start] to [close], also while nobody looks. The game thread only copies what is needed. The
 * rest happens on a thread of its own, which is also the one that writes the history. Every other method is safe to
 * call from any thread, and callbacks on a future run on that thread or the game thread unless they name an executor.
 *
 * @param world The world whose bots are shown.
 * @param game Runs work on the game thread.
 * @param server Describes the server as a whole.
 * @param folder The folder for the history.
 * @param index Every bot of [world].
 * @param news What happened to the bots of [world].
 * @param worker Answers requests, one at a time. It is shut down with this.
 * @param records Writes the records, one at a time, so that no request holds them up. It is shut down with this.
 * @author cbartram
 */
class BotInsights @JvmOverloads constructor(private val world: World,
                                             private val game: GameService,
                                             private val server: Supplier<ServerSnapshot>,
                                             folder: Path = FOLDER,
                                             private val clock: Clock = Clock.systemUTC(),
                                             private val index: BotIndex = BotIndex.live,
                                             private val news: BotNews = BotNews.live,
                                             private val worker: ExecutorService = newWorker(),
                                             private val records: ExecutorService = newWorker("BotRecords"))
    : AutoCloseable {

    companion object {
        private val logger = LogManager.getLogger(BotInsights::class.java)

        /**
         * Where the history is kept, which is on the volume of a container.
         */
        private val FOLDER = Path.of("data", "dashboard", "history")

        /**
         * How many ticks pass between two looks at the bots, which is 6 seconds.
         */
        const val LOOK_TICKS = 10

        /**
         * How many looks pass between two samples of the history, which is a minute.
         */
        const val SAMPLE_LOOKS = 10

        /**
         * How many samples pass between two looks at the prices, which is about as often as they change.
         */
        const val PRICE_SAMPLES = 10

        private const val CLOSE_TIMEOUT_SECONDS = 5L

        /**
         * How many requests about the economy, the exchange and the drops may be waiting at once. More are turned away.
         */
        const val MOST_WAITING = 32

        private fun newWorker(name: String = "BotInsights"): ExecutorService =
            Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }
    }

    private val history = WorldHistory(folder)

    private val economy = EconomyHistory(folder)

    /**
     * Where the trades of the Grand Exchange are kept.
     */
    internal val exchangeHistory: ExchangeHistory
        get() = economy.exchange

    private val health = BotHealth(clock.instant())

    private val market = ExchangeSnapshots(economy, ExchangeSnapshots.Companion::itemName)

    /**
     * Only the [worker] uses it.
     */
    private val monsterDrops = MonsterDrops()

    /**
     * The experience of each bot at the last sample. Game thread only.
     */
    private var experience: Map<String, Long> = emptyMap()

    private var sampledAt: Instant = clock.instant()

    private var deaths = 0

    private var kills = 0

    private var bosses = 0

    /**
     * The feelings at the last look at the prices. Counting them takes a copy of every bot, so it is done with those.
     */
    @Volatile
    private var social = SocialCounts.NONE

    private var looks = 0

    /**
     * The last copy of the exchange and the tick it was made on. Game thread only.
     */
    private var latestCopy: ExchangeCopy? = null

    private var latestCopyTick = 0L

    /**
     * The last answer about the whole exchange for each route and time, with the copy it was made from. Only the
     * [worker] uses it.
     */
    private val answers = HashMap<Pair<String, HistorySpan>, Pair<ExchangeCopy, Any>>()

    /**
     * How many requests are waiting.
     */
    private val waiting = AtomicInteger()

    private var samples = 0

    /**
     * Whether a look has failed, so that it is logged once.
     */
    private var failed = false

    private val follow = object : Task(false, LOOK_TICKS) {
        override fun execute() {
            try {
                look()
            } catch (e: Exception) {
                if (!failed) logger.warn("The bot dashboard could not follow the bots.", e)
                failed = true
            }
        }
    }

    /**
     * Reads the history and the saves, and begins to follow the bots. Game thread only.
     */
    fun start() {
        val loaded = CompletableFuture.runAsync({
            history.load(clock.instant())
            economy.load(clock.instant())
        }, records)
        worker.execute { loaded.handle { _, _ -> }.join() }
        deaths = news.count(BotNewsKind.DEATH)
        kills = news.count(BotNewsKind.KILL)
        bosses = news.count(BotNewsKind.BOSS)
        TradeNews.follow(economy, records)
        ExchangeRecorder.live.follow(economy.exchange, records)
        world.schedule(follow)
        // The first prices are only complete with the wealth of those that are offline.
        index.readSaves(world, game).thenRun { game.sync(Runnable { price() }) }
    }

    /**
     * Every bot of the world with its levels.
     */
    fun population(): CompletableFuture<PopulationSnapshot> =
        bots().thenApplyAsync({ PopulationSnapshot.of(it, clock.instant()) }, worker)

    /**
     * Who knows whom.
     */
    fun social(): CompletableFuture<SocialSnapshot> =
        bots().thenApplyAsync({ SocialSnapshot.of(it, clock.instant()) }, worker)

    /**
     * How many bots have the levels for each boss.
     */
    fun bossReadiness(): CompletableFuture<BossReadinessSnapshot> =
        bots().thenApplyAsync({ BossReadinessSnapshot.of(it, clock.instant()) }, worker)

    /**
     * How the last days went.
     *
     * @param hours `24` or `168`. Anything else is a day.
     */
    fun history(hours: String?): CompletableFuture<HistorySnapshot> =
        CompletableFuture.supplyAsync({ history.snapshot(HistorySpan.of(hours), clock.instant()) }, worker)

    /**
     * What goes wrong with the bots.
     */
    fun health(): CompletableFuture<HealthSnapshot> =
        CompletableFuture.supplyAsync({ health.snapshot(clock.instant()) }, worker)

    /**
     * What every monster drops and how often.
     */
    fun drops(): CompletableFuture<DropsSnapshot> = limited {
        game.sync(Supplier { DropTableHandler.getNpcDropTables() })
            .thenApplyAsync({ monsterDrops.snapshot(it, clock.instant()) }, worker)
    }

    /**
     * Prices, trades and wealth.
     *
     * @param hours As for [history].
     */
    fun economy(hours: String?): CompletableFuture<EconomySnapshot> =
        limited { bots().thenApplyAsync({ economy.snapshot(HistorySpan.of(hours), clock.instant(), it) }, worker) }

    /**
     * Every item with a price.
     *
     * @param hours As for [history].
     */
    fun items(hours: String?): CompletableFuture<ItemListSnapshot> =
        limited { CompletableFuture.supplyAsync({ economy.items(HistorySpan.of(hours), clock.instant()) }, worker) }

    /**
     * What one item costs and how much of it was traded.
     *
     * @param id The id of the item. Any text will do.
     * @param hours As for [history].
     * @return Nothing if no price of such an item is known.
     */
    fun item(id: String, hours: String?): CompletableFuture<Optional<MarketItemSnapshot>> = limited {
        CompletableFuture.supplyAsync({
            Optional.ofNullable(id.toIntOrNull()?.let {
                economy.item(it, HistorySpan.of(hours), clock.instant()) { item -> world.economy.peekPrice(item) }
            })
        }, worker)
    }

    /**
     * The Grand Exchange as a whole.
     *
     * @param hours As for [history].
     */
    fun exchange(hours: String?): CompletableFuture<ExchangeSnapshot> =
        shared("market", HistorySpan.of(hours), market::market)

    /**
     * Every item on the Grand Exchange.
     *
     * @param hours As for [history].
     */
    fun exchangeItems(hours: String?): CompletableFuture<ExchangeItemsSnapshot> =
        shared("items", HistorySpan.of(hours), market::items)

    /**
     * One item of the Grand Exchange down to its offers.
     *
     * @param id The id of the item or of its bank note. Any text will do.
     * @param hours As for [history].
     * @param side `BUY` or `SELL`, to list only the offers of one price. Any text will do.
     * @param price That price. Without both of them the best offers of each side are listed.
     * @return Nothing if there is no such item.
     */
    fun exchangeItem(id: String, hours: String?, side: String?, price: String?):
        CompletableFuture<Optional<ExchangeItemSnapshot>> {
        val item = id.toIntOrNull()?.takeIf { ItemDefinition.isIdValid(it) }
            ?.let { ItemDefinition.ALL.get(it).orElse(null) }
            ?: return CompletableFuture.completedFuture(Optional.empty())
        val unnoted = item.unnotedId.orElse(item.id())
        val step = OfferType.entries.find { it.name == side }?.let { type -> price?.toIntOrNull()?.let { type to it } }
        return limited {
            game.sync(Supplier {
                Triple(copy(), world.economy.peekPrice(unnoted), world.exchange?.buyLimit(unnoted))
            }).thenApplyAsync({ (copy, guide, limit) ->
                Optional.of(market.item(copy, HistorySpan.of(hours), unnoted, guide, limit, step))
            }, worker)
        }
    }

    /**
     * What one bot does on the Grand Exchange.
     *
     * @param hours As for [history].
     * @return Nothing if there is no bot of exactly that name, which is also the answer for a real player.
     */
    fun exchangeBot(username: String, hours: String?): CompletableFuture<Optional<ExchangeBotSnapshot>> = limited {
        game.sync(Supplier {
            botName(world, username)?.let {
                copyOf(world.exchange?.offersOf(it).orEmpty()) to world.exchange?.usedUpLimits(it).orEmpty()
            }
        }).thenApplyAsync({ found ->
            Optional.ofNullable(found?.let { (copy, limits) ->
                market.bot(copy, HistorySpan.of(hours), username, limits)
            })
        }, worker)
    }

    /**
     * Turns a request away when [MOST_WAITING] are already waiting.
     */
    private fun <T> limited(ask: () -> CompletableFuture<T>): CompletableFuture<T> {
        if (waiting.incrementAndGet() > MOST_WAITING) {
            waiting.decrementAndGet()
            return CompletableFuture.failedFuture(RejectedExecutionException("Too many requests are waiting."))
        }
        // The answer of the dashboard gives up on its own future, so the count follows the work instead.
        return ask().whenComplete { _, _ -> waiting.decrementAndGet() }.thenApply { it }
    }

    /**
     * Answers from the shared copy of the exchange. Whoever asks about the same copy gets the same answer.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> shared(route: String, span: HistorySpan,
                                 answer: (ExchangeCopy, HistorySpan) -> T): CompletableFuture<T> = limited {
        game.sync(Supplier { copy() }).thenApplyAsync({ copy ->
            val key = route to span
            val last = answers[key]
            if (last != null && last.first === copy) last.second as T
            else answer(copy, span).also { answers[key] = copy to it }
        }, worker)
    }

    /**
     * The whole exchange as it is now or was a few seconds ago, so that requests share the work of copying it. Game
     * thread only.
     */
    private fun copy(): ExchangeCopy {
        val now = world.currentTick
        latestCopy?.let { if (now - latestCopyTick in 0 until BotIndex.LASTS_TICKS) return it }
        latestCopyTick = now
        return copyOf(world.exchange?.offers().orEmpty()).also { latestCopy = it }
    }

    /**
     * Copies some offers of the exchange. Game thread only, and it changes nothing.
     */
    private fun copyOf(offers: List<ExchangeOffer>): ExchangeCopy {
        val exchange = world.exchange
        return ExchangeCopy.of(clock.instant(), exchange?.isEnabled == true, exchange?.saleTax(0, 0, 0) != null,
            offers, { botName(world, it) != null }, { exchange?.isPaused(it) == true },
            { world.economy.peekPrice(it) })
    }

    /**
     * Writes down how much is on offer, unless the exchange is off and empty, and deletes what is too old in any case.
     * Game thread only.
     */
    private fun lookAtMarket(now: Instant) {
        val time = now.toEpochMilli()
        records.execute { economy.exchange.prune(time) }
        if (world.exchange == null) return
        val copy = copy()
        if (!copy.enabled && copy.offers.isEmpty()) return
        records.execute {
            val held = copy.botHoldings
            economy.exchange.add(MarketSample(time, copy.open.size, held.coins, held.goods))
        }
    }

    /**
     * Reads a bot that is offline from its save.
     *
     * @return What the save says, or nothing if there is no bot of exactly that name.
     */
    @JvmOverloads
    fun saved(username: String, read: (String) -> PlayerData? = world.persistenceService::loadSavedPlayer):
        CompletableFuture<Optional<BotDetailSnapshot>> = CompletableFuture.supplyAsync({
        if (username !in world.bots.savedNames) Optional.empty()
        else Optional.ofNullable(read(username)).map { BotDetailSnapshot.of(username, it, world.economy) }
    }, worker).thenCompose { found -> withOffers(username, found) }

    /**
     * Adds what the Grand Exchange offers of a bot hold to its wealth, which its save does not have.
     */
    private fun withOffers(username: String, found: Optional<BotDetailSnapshot>):
        CompletableFuture<Optional<BotDetailSnapshot>> {
        if (found.isEmpty || world.exchange == null) return CompletableFuture.completedFuture(found)
        return game.sync(Supplier { Holdings.of(world, username) }).thenApply { held ->
            found.map {
                val items = it.items.withOffers(held)
                it.copy(items = items, bot = it.bot.copy(wealth = items.wealth))
            }
        }
    }

    private fun bots(): CompletableFuture<List<IndexedBot>> = game.sync(Supplier { index.all(world) })

    /**
     * Copies how every bot is, and hands it to the [worker].
     */
    private fun look() {
        val now = clock.instant()
        val experience = HashMap<String, Long>()
        val activities = HashMap<String, Int>()
        val seen = ArrayList<BotLook>()
        for (player in world.players) {
            if (!player.isRealBot()) continue
            val gained = player.skills.sumOf { it.experience.toLong() }
            val look = lookAt(player, gained)
            experience[player.username] = gained
            look.activity?.let { activities.merge(it, 1, Int::plus) }
            seen += look
        }
        worker.execute { health.look(seen, now) }
        if (++looks % SAMPLE_LOOKS == 0) sample(now, experience, activities)
    }

    private fun lookAt(bot: Bot, experience: Long) = BotLook(
        username = bot.username,
        activity = bot.memory.diary.openActivity(),
        script = bot.scriptStack.current()?.let { scriptName(it) },
        position = LairCopy.of(bot)?.real(bot.position) ?: bot.position,
        progress = experience * 31 + bot.itemOwnershipRevision,
        log = bot.logManager)

    private fun sample(now: Instant, current: Map<String, Long>, activities: Map<String, Int>) {
        val world = server.get()
        // A bot that has just logged in has gained nothing that is known of.
        val gained = current.entries.sumOf { (bot, total) -> maxOf(0, total - (experience[bot] ?: total)) }
        val (died, killed, slain) = listOf(BotNewsKind.DEATH, BotNewsKind.KILL, BotNewsKind.BOSS).map(news::count)
        val sample = HistorySample(now.toEpochMilli(), world.onlineSince.toEpochMilli(),
            Duration.between(sampledAt, now).toSeconds().toInt(), world.bots, world.botTarget, world.players, activities,
            gained, died - deaths, killed - kills, slain - bosses, social.ties, social.grudges, social.friendships)
        experience = current
        sampledAt = now
        deaths = died
        kills = killed
        bosses = slain
        records.execute { history.add(sample) }
        if (++samples % PRICE_SAMPLES == 0) price() else countCoins(now)
    }

    internal fun price() {
        val now = clock.instant()
        lookAtMarket(now)
        val bots = index.all(world)
        val economy = world.economy
        val flows = drainCoins()
        records.execute {
            this.economy.coinFlows.add(now, flows, bots.sumOf { it.coins })
            social = SocialCounts.of(bots)
            this.economy.priced(now, economy.prices.mapValues { it.value.price.toLong() }, bots.sumOf { it.coins },
                bots.sumOf { it.wealth })
        }
    }

    /**
     * Writes down what was made and removed, so that a restart loses little of it.
     */
    private fun countCoins(now: Instant) {
        val flows = drainCoins()
        records.execute { economy.coinFlows.add(now, flows, null) }
    }

    private fun drainCoins() = CoinLedger.live.drain(offerCoins(world.exchange?.offers().orEmpty())) {
        world.bots.exists(it)
    }

    /**
     * Stops following the bots, and waits for what is still to be written.
     */
    override fun close() {
        follow.cancel()
        // A second call finds everything written already.
        if (!records.isShutdown) countCoins(clock.instant())
        // The records first. Whoever still waits for an answer gets none.
        records.shutdown()
        records.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        worker.shutdown()
        worker.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }
}

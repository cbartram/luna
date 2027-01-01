package engine.exchange

import engine.exchange.GrandExchange.PlaceResult
import io.luna.Luna
import io.luna.game.model.World
import io.luna.game.model.mob.Player
import io.luna.game.persistence.JsonGameSerializer
import org.apache.logging.log4j.LogManager
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.function.LongSupplier

/**
 * The Grand Exchange of a running server, from the start of the server to its end, and the only way to it. With a
 * passive serializer no player is saved, so the exchange keeps nothing either. While there is nothing on the exchange it
 * makes no files.
 *
 * Players and bots place, abort and collect through an [ExchangeSession] from [open], which moves their items and coins.
 * Below it, placing and collecting hand back a [Held], which keeps the change off the disk until a journal has it
 * together with the player's save. Every [Held] has to be released.
 *
 * All of it belongs to the game thread, except [load] and [applyJournaled].
 *
 * @param gone Which of these accounts do not exist. It names none if it cannot tell.
 * @author cbartram
 */
class ExchangeService internal constructor(
    private val grandExchange: GrandExchange,
    private val store: ExchangeStore,
    private val clock: LongSupplier,
    private val gone: (Set<String>) -> Set<String>
) {

    /** If new offers can be placed, which the settings decide. Aborting and collecting always can. */
    var isEnabled = false
        internal set

    private val savedListeners = ArrayList<ExchangeListener>()

    private var started = false

    private var closed = false

    /** The session of each account that has one. */
    private val sessions = LinkedHashMap<String, ExchangeSession>()

    /** The journal writes that have not happened yet, each with what tries them again. */
    private val unjournaled = LinkedHashMap<CompletableFuture<*>, () -> Unit>()

    private var ticks = 0

    /** Between [start] and [close]. A change made outside of that would not be kept. */
    internal val isRunning: Boolean
        get() = started && !closed

    /** If a place or a collect is being made right now, inside which no other may start. */
    internal val isBusy: Boolean
        get() = store.isHolding

    /**
     * Makes the exchange ready once the item list and the saved bot names are loaded, and before anybody can log in:
     * parks the offers of accounts that do not exist, gives every account a logout time, since nobody is logged in, and
     * matches what was left crossing.
     *
     * Parked offers stay where they are and do not trade. They come back when the account logs in, or has a save again
     * at a later start.
     */
    fun start() {
        store.closeJournal()
        grandExchange.refresh()
        for (account in gone(grandExchange.accountsKept())) {
            logger.warn("The account {} has no save and is no bot. Its {} Grand Exchange offer(s) are parked and do " +
                    "not trade until it logs in: {}", account, grandExchange.offersOf(account).size,
                grandExchange.offersOf(account).joinToString { "${it.id}: ${it.type} item ${it.itemId}" })
            grandExchange.park(account)
        }
        logOutEverybody()
        grandExchange.matchCrossing()
        if (store.isDirty && store.canSnapshot) store.snapshot()
        started = true
    }

    /**
     * Called on every game tick.
     */
    fun tick() {
        if (!started) return
        try {
            if (++ticks % RETRY_TICKS == 0 && unjournaled.isNotEmpty()) retryJournal()
            if (sessions.isNotEmpty()) endLeftSessions()
            if (!store.isAvailable) {
                store.report()
            } else {
                store.flushDeferred()
                if (grandExchange.skippedMatching) grandExchange.matchCrossing()
                grandExchange.renewBuyLimits()
                if (store.wantsSnapshot) store.snapshot()
            }
            tellSaved()
        } catch (e: Exception) {
            logger.error("The Grand Exchange failed during a game tick.", e)
        }
    }

    /**
     * Opens what one player or bot is doing on the exchange, which ends what it had open before.
     *
     * @param collectOnly For the collection box of a bank, whose session neither places nor aborts.
     */
    fun open(player: Player, collectOnly: Boolean = false): ExchangeSession {
        end(player.username)
        val session = ExchangeSession(this, player, collectOnly)
        sessions[player.username] = session
        return session
    }

    /**
     * Ends the session of an account, if it has one.
     */
    fun end(account: String) {
        sessions.remove(account)?.ended()
    }

    /** Ends for good the sessions whose owner moved, died or left, so that coming back does not bring one back. */
    private fun endLeftSessions() {
        sessions.values.removeIf { session -> !session.isOpen.also { if (!it) session.ended() } }
    }

    internal fun forget(session: ExchangeSession) {
        sessions.remove(session.player.username, session)
    }

    /**
     * Places an offer, see [GrandExchange.place]. Only [ExchangeTransfers] takes what it holds from its owner. What the
     * exchange throws is in the result, so that a change that was made before it is still handed back.
     */
    internal fun place(account: String, type: OfferType, itemId: Int, quantity: Int, price: Int,
                       slot: Int? = null): Held<Result<PlaceResult>> =
        store.holding { runCatching { grandExchange.place(account, type, itemId, quantity, price, slot) } }

    /**
     * Takes items and coins out of an offer, see [GrandExchange.collect]. The result is `false` while a change of the
     * offer is not on the disk.
     */
    internal fun collect(account: String, offerId: Long, items: Int, coins: Long): Held<Result<Boolean>> =
        store.holding { runCatching { grandExchange.collect(account, offerId, items, coins) } }

    /**
     * Ends an open offer, see [GrandExchange.abort]. It changes no save, so nothing is held back.
     */
    internal fun abort(account: String, offerId: Long): Boolean = grandExchange.abort(account, offerId)

    internal fun refusalOf(account: String, itemId: Int, quantity: Int, price: Int,
                           slot: Int?): GrandExchange.Refusal? =
        grandExchange.refusalOf(account, itemId, quantity, price, slot)

    /**
     * Tries [retry] from time to time until [written] completes, so that a failed journal write does not leave the
     * exchange closed until something else writes the journal.
     */
    internal fun awaitJournal(written: CompletableFuture<*>, retry: () -> Unit) {
        if (!written.isDone) unjournaled[written] = retry
    }

    private fun retryJournal() {
        unjournaled.keys.removeIf { it.isDone }
        unjournaled.values.firstOrNull()?.invoke()
    }

    /**
     * Applies the changes of a journal after a crash, in the order of their numbers, see [applyJournaled].
     *
     * @return Completes once all of them are on the disk. Only then may the journal forget them.
     */
    fun recover(changes: List<String>): CompletableFuture<Void> {
        val written = changes
            .sortedBy { (ExchangeCodec.decode(it) as ExchangeCodec.Line.Change).number }
            .map(::applyJournaled)
        store.writeIfUnthreaded()
        return CompletableFuture.allOf(*written.toTypedArray())
    }

    /**
     * Applies a change of a journal after a crash, see [ExchangeStore.applyJournaled]. It works only before [start].
     *
     * @return Completes once the change is on the disk. Only then may the journal forget it.
     */
    fun applyJournaled(change: String): CompletableFuture<Unit> = store.applyJournaled(change)

    /**
     * Gives back the buy limits that are over, see [GrandExchange.renewBuyLimits].
     */
    fun renewBuyLimits() = grandExchange.renewBuyLimits()

    fun offer(offerId: Long): ExchangeOffer? = grandExchange.offer(offerId)

    fun offers(): List<ExchangeOffer> = grandExchange.offers()

    fun offersOf(account: String): List<ExchangeOffer> = grandExchange.offersOf(account)

    fun book(itemId: Int, type: OfferType): List<ExchangeOffer> = grandExchange.book(itemId, type)

    /** How many the standing offers of one side of an item hold up to a price, see [GrandExchange.units]. */
    fun units(itemId: Int, type: OfferType, account: String, limit: Long): Long =
        grandExchange.units(itemId, type, account, limit)

    /**
     * What an account could trade right now, see [GrandExchange.depth].
     */
    fun depth(itemId: Int, type: OfferType, account: String, limit: Long, most: Int = Int.MAX_VALUE): ExchangeDepth? =
        grandExchange.depth(itemId, type, account, limit, most)

    /**
     * The best prices of the open buy offers, see [GrandExchange.bids].
     */
    fun bids(): Map<Int, ExchangeBid> = grandExchange.bids()

    fun isPaused(account: String): Boolean = grandExchange.isPaused(account)

    fun buyLimit(itemId: Int): Int? = grandExchange.buyLimit(itemId)

    fun leftToBuy(account: String, itemId: Int): Int? = grandExchange.leftToBuy(account, itemId)

    fun usedUpLimits(account: String): List<UsedUpLimit> = grandExchange.usedUpLimits(account)

    fun saleTax(itemId: Int, price: Int, quantity: Int): Long? = grandExchange.saleTax(itemId, price, quantity)

    /**
     * If every change of an offer is on the disk.
     */
    fun isSaved(offerId: Long): Boolean = store.isSaved(offerId)

    /**
     * Adds a listener that hears of a change only once it is on the disk, on a game tick or when the server stops.
     * Whatever is told to a player or recorded should come from here, so that a crash cannot take it back.
     */
    fun addSavedListener(listener: ExchangeListener) {
        savedListeners += listener
    }

    /**
     * The finished offers of an account that are on the disk, the newest first. See [GrandExchange.historyOf].
     */
    fun history(account: String): List<FinishedOffer> =
        grandExchange.historyOf(account).filter { store.isSaved(it.offer.id) }

    /** [history] with what is not on the disk yet, for a bot that looks for an offer of its own. */
    internal fun unsavedHistory(account: String): List<FinishedOffer> = grandExchange.historyOf(account)

    /** The time that offers are dated with, in milliseconds. */
    internal fun now(): Long = clock.asLong

    fun loggedIn(account: String) = grandExchange.loggedIn(account)

    /**
     * Only accounts with something on the exchange are remembered as logged out.
     */
    fun loggedOut(account: String) {
        if (grandExchange.offersOf(account).isNotEmpty()) grandExchange.loggedOut(account, clock.asLong)
    }

    /**
     * Writes everything down when the server stops, and tells the listeners of what was written last.
     */
    fun close() {
        closed = true
        sessions.values.toList().forEach { it.ended() }
        sessions.clear()
        if (started) {
            logOutEverybody()
            if (store.isDirty && store.canSnapshot) store.snapshot()
        }
        store.close(CLOSE_TIMEOUT_MILLIS)
        tellSaved()
    }

    private fun tellSaved() {
        for (event in store.takeSaved()) {
            for (listener in savedListeners) {
                try {
                    listener.onEvent(event)
                } catch (e: Exception) {
                    logger.error("A listener for saved Grand Exchange changes failed on {}.", event, e)
                }
            }
        }
    }

    private fun logOutEverybody() {
        grandExchange.offers().map { it.account }.distinct().forEach(::loggedOut)
    }

    companion object {
        private val logger = LogManager.getLogger()

        private const val CLOSE_TIMEOUT_MILLIS = 15_000L

        /** Every this many ticks an unwritten journal is tried again, about every 3 seconds. */
        private const val RETRY_TICKS = 5

        /**
         * Reads the exchange of a server from `data/game/exchange`. This comes before saves are recovered and before
         * anybody can log in.
         *
         * @return `null` if its settings are wrong while it is off and has no data, which does not stop the server.
         * @throws IOException If the files cannot be read, which has to stop the server.
         */
        @JvmStatic
        @Throws(IOException::class)
        fun load(world: World): ExchangeService? {
            val clock = LongSupplier { System.currentTimeMillis() }
            val disk = if (world.serializerManager.isPassive) ExchangeDisk.Nowhere
            else FolderDisk(Path.of("data", "game", "exchange"))
            val grandExchange = create(Luna.settings().exchange(), disk, clock) ?: return null
            val store = ExchangeStore(grandExchange, disk)
            store.load()
            val gone = { accounts: Set<String> ->
                // Only the JSON saves can be listed cheaply and surely.
                if (world.serializerManager.isJson) {
                    missingAccounts(accounts, listOf(JsonGameSerializer.PLAYER_DIR, JsonGameSerializer.BOT_DIR),
                        world.bots::exists)
                } else {
                    emptySet()
                }
            }
            return ExchangeService(grandExchange, store, clock, gone)
                .also { it.isEnabled = Luna.settings().exchange().enabled() }
        }

        /**
         * The empty exchange of these settings, or `null` if they are wrong and nothing depends on them: the exchange
         * is off and nothing is on the disk.
         */
        internal fun create(settings: ExchangeSettings, disk: ExchangeDisk, clock: LongSupplier): GrandExchange? =
            try {
                // GrandExchange does not read these.
                require(settings.botShare() in 0.0..1.0) { "exchange.bot_share must be from 0 to 1." }
                require(settings.botMinOffer() >= 1) { "exchange.bot_min_offer must be at least 1." }
                require(settings.botBuyShare() in 0.0..1.0) { "exchange.bot_buy_share must be from 0 to 1." }
                require(settings.botMinBid() >= 1) { "exchange.bot_min_bid must be at least 1." }
                require(settings.botPriceStep() in 1..20) { "exchange.bot_price_step must be from 1 to 20." }
                require(settings.botPriceWaitMinutes() >= 1) { "exchange.bot_price_wait_minutes must be at least 1." }
                require(settings.botPriceLimit() in 2..100) { "exchange.bot_price_limit must be from 2 to 100." }
                require(settings.botItemShare() > 0.0 && settings.botItemShare() <= 1.0) {
                    "exchange.bot_item_share must be above 0 and at most 1."
                }
                require(settings.botPriceCatchUp() in 1..24) { "exchange.bot_price_catch_up must be from 1 to 24." }
                GrandExchange(settings, clock)
            } catch (e: IllegalArgumentException) {
                if (settings.enabled() || disk.size(ExchangeStore.LOG) > 0 || disk.size(ExchangeStore.STATE) > 0) {
                    throw e
                }
                logger.error("The exchange settings are wrong, so there is no Grand Exchange: {}", e.message)
                null
            }

        /**
         * The accounts that have no save and are no bot. It names none if a folder cannot be listed.
         */
        internal fun missingAccounts(accounts: Set<String>, folders: List<Path>,
                                     isBot: (String) -> Boolean): Set<String> {
            if (accounts.isEmpty()) return emptySet()
            val saves = HashSet<String>()
            try {
                for (folder in folders) {
                    Files.newDirectoryStream(folder, "*.json").use { files ->
                        files.forEach { saves += it.fileName.toString().removeSuffix(".json") }
                    }
                }
            } catch (e: Exception) {
                logger.warn("The saves cannot be listed, so no Grand Exchange offers are parked.", e)
                return emptySet()
            }
            return accounts.filterTo(LinkedHashSet()) { it !in saves && !isBot(it) }
        }
    }
}

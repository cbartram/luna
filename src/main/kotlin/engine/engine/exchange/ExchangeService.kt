package engine.exchange

import engine.exchange.GrandExchange.PlaceResult
import io.luna.Luna
import io.luna.game.model.World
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
 * Placing and collecting move items between a player's save and the exchange, so they hand back a [Held], which keeps
 * the change off the disk until the caller has a journal of it. Every [Held] has to be released.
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

    private val savedListeners = ArrayList<ExchangeListener>()

    private var started = false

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
            if (!store.isAvailable) {
                store.report()
            } else {
                store.flushDeferred()
                if (grandExchange.skippedMatching) grandExchange.matchCrossing()
                if (store.wantsSnapshot) store.snapshot()
            }
            tellSaved()
        } catch (e: Exception) {
            logger.error("The Grand Exchange failed during a game tick.", e)
        }
    }

    /**
     * Places an offer, see [GrandExchange.place].
     */
    fun place(account: String, type: OfferType, itemId: Int, quantity: Int, price: Int,
              slot: Int? = null): Held<PlaceResult> =
        store.holding { grandExchange.place(account, type, itemId, quantity, price, slot) }

    /**
     * Takes items and coins out of an offer, see [GrandExchange.collect]. The result is `false` while a change of the
     * offer is not on the disk.
     */
    fun collect(account: String, offerId: Long, items: Int, coins: Long): Held<Boolean> =
        store.holding { grandExchange.collect(account, offerId, items, coins) }

    /**
     * Ends an open offer, see [GrandExchange.abort]. It changes no save, so nothing is held back.
     */
    fun abort(account: String, offerId: Long): Boolean = grandExchange.abort(account, offerId)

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

    fun isPaused(account: String): Boolean = grandExchange.isPaused(account)

    fun buyLimit(itemId: Int): Int? = grandExchange.buyLimit(itemId)

    fun leftToBuy(account: String, itemId: Int): Int? = grandExchange.leftToBuy(account, itemId)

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
            return ExchangeService(grandExchange, store, clock) { accounts ->
                // Only the JSON saves can be listed cheaply and surely.
                if (world.serializerManager.isJson) {
                    missingAccounts(accounts, listOf(JsonGameSerializer.PLAYER_DIR, JsonGameSerializer.BOT_DIR),
                        world.bots::exists)
                } else {
                    emptySet()
                }
            }
        }

        /**
         * The empty exchange of these settings, or `null` if they are wrong and nothing depends on them: the exchange
         * is off and nothing is on the disk.
         */
        internal fun create(settings: ExchangeSettings, disk: ExchangeDisk, clock: LongSupplier): GrandExchange? =
            try {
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

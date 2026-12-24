package engine.exchange

import api.bot.script.InventoryProductionFixtures
import engine.trade.afterReceiving
import engine.trade.saveInventory
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.def.ArrayDefinitionRepository
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.NoteDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.attr.Attribute
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.persistence.GameSerializer
import io.luna.game.persistence.PersistenceService
import io.luna.game.persistence.PlayerData
import io.luna.util.parser.impl.ItemExchangeDefinitionFileParser
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.util.OptionalInt
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/** The items of these tests. The logs and the whip do not stack and have notes. */
internal object Items {
    const val COINS = 995
    const val LOGS = 1511
    const val LOGS_NOTE = 1512
    const val FEATHER = 314
    const val WHIP = 4151
    const val WHIP_NOTE = 4152

    private val notes = ArrayList<NoteDefinition>()

    /** The note of each item before [initialize], for [close] to put back. */
    private val former = HashMap<Int, OptionalInt>()

    fun initialize() {
        InventoryProductionFixtures.initialize()
        if (ItemExchangeDefinition.ALL.size == 0) ItemExchangeDefinitionFileParser().run()
        for ((note, item) in listOf(LOGS_NOTE to LOGS, WHIP_NOTE to WHIP)) {
            notes += NoteDefinition(note, item)
            former[item] = ItemDefinition.ALL.retrieve(item).notedId
            notedId(item, OptionalInt.of(note))
        }
    }

    fun close() {
        former.forEach { (item, note) -> notedId(item, note) }
        former.clear()
        notes.forEach { it.close() }
        notes.clear()
    }

    private fun notedId(item: Int, note: OptionalInt) {
        val field = ItemDefinition::class.java.getDeclaredField("notedId")
        field.isAccessible = true
        field.set(ItemDefinition.ALL.retrieve(item), note)
    }
}

/** The process is gone. Nothing of the server catches it, as it is no exception. */
internal class Death : Error("The process died.")

/** The saves of the accounts, one JSON file each, which can be made to fail. */
internal class FileSaves(private val folder: Path) : GameSerializer() {

    var broken = false

    /** Hears of each write before and after it, and may throw a [Death]. */
    var onSave: ((username: String, written: Boolean) -> Unit)? = null

    override fun loadPlayer(world: World?, username: String): PlayerData? {
        val file = folder.resolve("$username.json")
        return if (Files.exists(file)) Attribute.getGsonInstance().fromJson(Files.readString(file), PlayerData::class.java)
        else null
    }

    override fun savePlayer(world: World?, username: String, data: PlayerData) {
        check(!broken) { "The saves are broken." }
        onSave?.invoke(username, false)
        Files.createDirectories(folder)
        Files.writeString(folder.resolve("$username.json"), Attribute.getGsonInstance().toJson(data))
        onSave?.invoke(username, true)
    }

    override fun deletePlayer(world: World?, username: String) = false
}

/** Work that runs only when a test says so. */
internal class ManualWorker : AbstractExecutorService() {
    val waiting = ConcurrentLinkedDeque<Runnable>()
    override fun execute(command: Runnable) {
        waiting.addLast(command)
    }

    fun step(): Boolean = waiting.pollFirst()?.also { it.run() } != null
    override fun shutdown() = Unit
    override fun shutdownNow() = mutableListOf<Runnable>()
    override fun isShutdown() = false
    override fun isTerminated() = false
    override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
}

/**
 * A server with its saves, journal and exchange, whose disk writes happen one at a time when the test asks for them.
 * [crash] drops all that is in memory and starts again from the files. With [threaded] the exchange has its writer thread
 * and its files in a real folder.
 *
 * @author cbartram
 */
internal class ExchangeWorld(private val folder: Path, private val limits: Boolean = false,
                             private val threaded: Boolean = false) {

    val saves = FileSaves(folder.resolve("saves"))

    val journalFile: Path = folder.resolve("save_recovery.json")

    var disk = FakeDisk()

    /** Dies at the next append to the log: `false` with half of it written, `true` with all. */
    var dieAtAppend: Boolean? = null

    private var beforeRecovery: (() -> Unit)? = null

    var now = 1_000_000L

    var enabled = true

    lateinit var world: World
        private set
    lateinit var persistence: PersistenceService
        private set
    lateinit var worker: ManualWorker
        private set
    lateinit var store: ExchangeStore
        private set
    lateinit var exchange: GrandExchange
        private set
    lateinit var service: ExchangeService
        private set

    val online = LinkedHashMap<String, Bot>()

    val accounts = LinkedHashSet<String>()

    val messages = ArrayList<Pair<String, String>>()

    init {
        boot()
    }

    fun boot() {
        online.clear()
        world = mock(World::class.java, RETURNS_DEEP_STUBS)
        `when`(world.serializerManager.serializer).thenReturn(saves)
        `when`(world.playerMap).thenAnswer { online }
        `when`(world.logoutService.isSavePending(org.mockito.ArgumentMatchers.anyString())).thenReturn(false)

        exchange = GrandExchange(8, 7, { now }, definition = { id ->
            if (limits) ItemExchangeDefinition.ALL.get(id).orElse(null) else null
        })
        store = ExchangeStore(exchange, if (threaded) FolderDisk(folder.resolve("exchange")) else dying(disk), threaded)
        store.load()
        service = ExchangeService(exchange, store, { now }) { emptySet() }
        service.isEnabled = enabled
        `when`(world.exchange).thenReturn(service)

        val constructor = PersistenceService::class.java.getDeclaredConstructor(World::class.java, Path::class.java)
        constructor.isAccessible = true
        persistence = constructor.newInstance(world, journalFile)
        val field = PersistenceService::class.java.getDeclaredField("worker")
        field.isAccessible = true
        (field.get(persistence) as ExecutorService).shutdown()
        worker = ManualWorker()
        field.set(persistence, worker)
        `when`(world.persistenceService).thenReturn(persistence)

        beforeRecovery?.also { beforeRecovery = null }?.invoke()
        persistence.recoverOnStartup()
        service.start()
    }

    private fun dying(files: FakeDisk): ExchangeDisk = object : ExchangeDisk by files {
        override fun append(name: String, bytes: ByteArray) {
            val all = dieAtAppend ?: return files.append(name, bytes)
            files.append(name, if (all) bytes else bytes.copyOf(bytes.size / 2))
            throw Death()
        }
    }

    /**
     * The process is gone. Only the files are left.
     *
     * @param before Runs in the next start, once the exchange is loaded and before the journal is recovered.
     */
    fun crash(before: (() -> Unit)? = null) {
        // A writer thread would go on with the files. What is held back stays unwritten.
        if (threaded) store.close(5_000)
        disk = disk.copy()
        disk.broken = false
        saves.broken = false
        saves.onSave = null
        dieAtAppend = null
        beforeRecovery = before
        boot()
    }

    /** Makes writes of the journal fail, or work again. */
    fun breakJournal(broken: Boolean) {
        val journal = PersistenceService::class.java.getDeclaredField("journal")
        journal.isAccessible = true
        val value = journal.get(persistence)
        val file = value.javaClass.getDeclaredField("file")
        file.isAccessible = true
        file.set(value, if (broken) folder.resolve("nowhere").resolve("journal.json") else journalFile)
    }

    /** An account that has never logged in, with what it owns. */
    fun create(name: String, inventory: List<Item> = emptyList(), bank: List<Item> = emptyList()): Bot {
        val bot = bot(name)
        inventory.forEach { check(bot.inventory.add(it)) }
        bank.forEach { check(bot.bank.add(it)) }
        accounts += name
        saves.savePlayer(world, name, snapshot(name, bot))
        online[name] = bot
        return bot
    }

    fun login(name: String): Bot {
        val data = checkNotNull(persistence.loadSavedPlayer(name))
        val bot = bot(name)
        bot.inventory.load(data.inventory)
        bot.bank.load(data.bank)
        bot.bank.loadLayout(data.bankTabs, data.bankPlaceholders, data.bankPlaceholdersEnabled)
        online[name] = bot
        ExchangeNews.report(bot, service)
        service.loggedIn(name)
        return bot
    }

    fun logout(name: String) {
        val bot = checkNotNull(online[name])
        service.end(name)
        persistence.journalLogout(snapshot(name, bot))
        online.remove(name)
        service.loggedOut(name)
        worker.execute { runCatching { persistence.recoverSave(name) } }
    }

    fun autosave(name: String) {
        val data = snapshot(name, checkNotNull(online[name]))
        worker.execute { runCatching { persistence.write(name, data) } }
    }

    /** A trade by hand, with what the confirmation screen does to inventories and journal. */
    fun trade(first: String, second: String, given: Item?, taken: Item?): Boolean {
        val a = checkNotNull(online[first])
        val b = checkNotNull(online[second])
        val aAfter = a.inventory.workingCopy()
        val bAfter = b.inventory.workingCopy()
        if (given != null && !aAfter.removeExactly(given)) return false
        if (taken != null && !bAfter.removeExactly(taken)) return false
        val aResult = aAfter.afterReceiving(listOf(taken)) ?: return false
        val bResult = bAfter.afterReceiving(listOf(given)) ?: return false
        val aData = snapshot(first, a).apply { saveInventory(a.inventory, aResult) }
        val bData = snapshot(second, b).apply { saveInventory(b.inventory, bResult) }
        persistence.journalTrade(aData, bData)
        a.inventory.replaceContents(aResult, b.inventory, bResult)
        return true
    }

    fun snapshot(name: String, bot: Bot) = PlayerData(name).apply {
        inventory = bot.inventory.save()
        bank = bot.bank.save()
        bankTabs = bot.bank.saveTabs()
        bankPlaceholders = bot.bank.savePlaceholders()
        isBot = false
    }

    private fun bot(name: String): Bot {
        val bot = InventoryProductionFixtures.bot()
        `when`(bot.username).thenReturn(name)
        `when`(bot.world).thenReturn(world)
        `when`(bot.position).thenReturn(Position(3164, 3485))
        `when`(bot.asPlr()).thenReturn(bot)
        // The messages of the exchange are for people.
        `when`(bot.isBot).thenReturn(false)
        `when`(bot.controllers.primary).thenReturn(PlayerController(bot))
        `when`(bot.createSaveData()).thenAnswer { snapshot(name, bot) }
        org.mockito.Mockito.doAnswer { messages.add(name to it.getArgument<Any>(0).toString()) }
            .`when`(bot).sendMessage(org.mockito.ArgumentMatchers.any())
        return bot
    }

    /** One tick of the game, one task of the persistence worker and every write of the exchange. */
    fun settle() {
        do {
            var worked = false
            while (worker.step()) worked = true
            while (store.writeNext()) worked = true
        } while (worked)
        service.tick()
    }

    /** What every account and the exchange hold between them, notes counting as their item. */
    fun totals(): Map<Int, Long> {
        val totals = sortedMapOf<Int, Long>()
        fun add(id: Int, amount: Long) {
            if (amount != 0L) totals.merge(ItemDefinition.ALL.retrieve(id).unnotedId.orElse(id), amount, Long::plus)
        }
        for (name in accounts) {
            val bot = online[name]
            val data = if (bot != null) snapshot(name, bot) else checkNotNull(saves.loadPlayer(world, name))
            (data.inventory + data.bank).forEach { add(it.id, it.amount.toLong()) }
        }
        for (offer in service.offers()) {
            add(offer.itemId, offer.heldItems.toLong() + offer.readyItems)
            add(Items.COINS, offer.heldCoins + offer.readyCoins)
        }
        return totals
    }

    fun held(container: ItemContainer, id: Int): Long =
        container.sumOf { if (it != null && it.id == id) it.amount.toLong() else 0L }
}

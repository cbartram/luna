package engine.exchange

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The format of the files of the exchange. Every line of the log, and the state, is one JSON object with the version of
 * the format in `v`.
 *
 * A field that is not known is ignored, so a field can be added without a new version as long as ignoring it loses
 * nothing. It is gone once the state is written again. A change that a reader must not ignore needs a higher [VERSION],
 * which stops the server instead of being read wrongly. A missing field, an unknown kind of change or a number that is
 * no whole number cannot be read.
 *
 * @author cbartram
 */
internal object ExchangeCodec {

    const val VERSION = 1

    /**
     * One line of the log.
     */
    sealed interface Line {

        /** The first line, of a log that continues the state with the number [after]. */
        class Header(val after: Long) : Line

        /** The changes between the numbers [after] and [before] were lost in a crash, and the log goes on without. */
        class Gap(val after: Long, val before: Long) : Line

        class Change(val number: Long, val event: ExchangeEvent) : Line
    }

    /**
     * The first line of a log, which continues the state with the number [after].
     */
    fun header(after: Long): String = versioned().apply {
        addProperty("type", "log")
        addProperty("after", after)
    }.toString()

    /**
     * The line that says that no change between the numbers [after] and [before] exists.
     */
    fun gap(after: Long, before: Long): String = versioned().apply {
        addProperty("type", "gap")
        addProperty("after", after)
        addProperty("before", before)
    }.toString()

    /**
     * The line of one change, without the line break.
     */
    fun encode(number: Long, event: ExchangeEvent): String {
        val line = versioned()
        line.addProperty("n", number)
        fun type(name: String) = line.addProperty("type", name)
        when (event) {
            is ExchangeEvent.Placed -> {
                type("placed")
                line.add("offer", offer(event.offer))
            }
            is ExchangeEvent.Traded -> {
                type("traded")
                val trade = event.trade
                line.addProperty("item", trade.itemId)
                line.addProperty("quantity", trade.quantity)
                line.addProperty("price", trade.price)
                line.addProperty("tax", trade.tax)
                line.addProperty("time", trade.time)
                line.add("buy", offer(trade.buy))
                line.add("sell", offer(trade.sell))
                event.count?.let { line.add("count", count(it)) }
            }
            is ExchangeEvent.Aborted -> {
                type("aborted")
                line.add("offer", offer(event.offer))
                line.addProperty("time", event.time)
            }
            is ExchangeEvent.Collected -> {
                type("collected")
                line.add("offer", offer(event.offer))
                line.addProperty("items", event.items)
                line.addProperty("coins", event.coins)
            }
            is ExchangeEvent.LimitStarted -> {
                type("limit_started")
                line.addProperty("account", event.account)
                line.addProperty("item", event.itemId)
                event.group?.let { line.addProperty("group", it) }
                line.addProperty("since", event.since)
            }
            is ExchangeEvent.LimitEnded -> {
                type("limit_ended")
                line.addProperty("account", event.account)
                line.addProperty("item", event.itemId)
                event.group?.let { line.addProperty("group", it) }
            }
            is ExchangeEvent.Away -> {
                type("away")
                line.addProperty("account", event.account)
                event.since?.let { line.addProperty("since", it) }
            }
        }
        return line.toString()
    }

    /**
     * Reads one line of the log.
     *
     * @throws RuntimeException If the line cannot be read.
     */
    fun decode(text: String): Line {
        val line = read(text)
        val type = line.text("type")
        if (type == "log") return Line.Header(line.long("after"))
        if (type == "gap") return Line.Gap(line.long("after"), line.long("before"))
        val event = when (type) {
            "placed" -> ExchangeEvent.Placed(offer(line.child("offer")))
            "traded" -> ExchangeEvent.Traded(
                ExchangeTrade(line.int("item"), line.int("quantity"), line.int("price"), line.long("tax"),
                    offer(line.child("buy")), offer(line.child("sell")), line.long("time")),
                if (line.has("count")) count(line.child("count")) else null)
            "aborted" -> ExchangeEvent.Aborted(offer(line.child("offer")), line.long("time"))
            "collected" ->
                ExchangeEvent.Collected(offer(line.child("offer")), line.int("items"), line.long("coins"))
            "limit_started" -> ExchangeEvent.LimitStarted(
                line.text("account"), line.int("item"), line.textOrNull("group"), line.long("since"))
            "limit_ended" ->
                ExchangeEvent.LimitEnded(line.text("account"), line.int("item"), line.textOrNull("group"))
            "away" -> ExchangeEvent.Away(line.text("account"), if (line.has("since")) line.long("since") else null)
            else -> error("Unknown kind of change '$type'.")
        }
        return Line.Change(line.long("n"), event)
    }

    /**
     * The state with the number of the last change that is in it.
     */
    fun encodeState(number: Long, state: ExchangeState): String = versioned().apply {
        addProperty("n", number)
        addProperty("next_id", state.nextId)
        add("offers", array(state.offers, ::offer))
        add("limits", array(state.limits, ::count))
        add("away", JsonObject().also { away -> state.away.forEach { (name, since) -> away.addProperty(name, since) } })
        add("history", array(state.history) { finished ->
            offer(finished.offer).apply { addProperty("finished_at", finished.time) }
        })
    }.toString()

    /**
     * Reads a state and the number of the last change in it.
     *
     * @throws RuntimeException If the state cannot be read.
     */
    fun decodeState(text: String): Pair<Long, ExchangeState> {
        val state = read(text)
        val away = state.child("away")
        return state.long("n") to ExchangeState(
            state.long("next_id"),
            state.list("offers", ::offer),
            state.list("limits", ::count),
            away.keySet().associateWith { away.long(it) },
            state.list("history") { FinishedOffer(offer(it), it.long("finished_at")) })
    }

    private fun versioned() = JsonObject().apply { addProperty("v", VERSION) }

    private fun read(text: String): JsonObject {
        val json = JsonParser.parseString(text).asJsonObject
        val version = json.int("v")
        check(version <= VERSION) {
            "It was written by a newer server: version $version, and this server reads up to $VERSION."
        }
        check(version >= 1) { "Unknown version $version." }
        return json
    }

    private fun offer(offer: ExchangeOffer) = JsonObject().apply {
        addProperty("id", offer.id)
        addProperty("account", offer.account)
        addProperty("type", offer.type.name)
        addProperty("item", offer.itemId)
        addProperty("quantity", offer.quantity)
        addProperty("price", offer.price)
        addProperty("slot", offer.slot)
        addProperty("placed_at", offer.placedAt)
        addProperty("filled", offer.filled)
        addProperty("coins", offer.coins)
        addProperty("ready_items", offer.readyItems)
        addProperty("ready_coins", offer.readyCoins)
        addProperty("state", offer.state.name)
        addProperty("tax", offer.tax)
    }

    private fun offer(json: JsonObject): ExchangeOffer {
        val offer = ExchangeOffer(
            json.long("id"), json.text("account"), OfferType.valueOf(json.text("type")), json.int("item"),
            json.int("quantity"), json.int("price"), json.int("slot"), json.long("placed_at"), json.int("filled"),
            json.long("coins"), json.int("ready_items"), json.long("ready_coins"),
            OfferState.valueOf(json.text("state")), json.long("tax"))
        check(offer.quantity >= 1 && offer.price >= 1 && offer.slot >= 0 && offer.filled in 0..offer.quantity &&
                offer.readyItems >= 0 && offer.readyCoins >= 0) { "Impossible values in $offer." }
        return offer
    }

    private fun count(count: BuyCount) = JsonObject().apply {
        addProperty("account", count.account)
        addProperty("item", count.itemId)
        count.group?.let { addProperty("group", it) }
        addProperty("since", count.since)
        addProperty("bought", count.bought)
    }

    private fun count(json: JsonObject) = BuyCount(
        json.text("account"), json.int("item"), json.textOrNull("group"), json.long("since"), json.long("bought"))

    private fun <T> array(values: List<T>, encode: (T) -> JsonElement) =
        JsonArray(values.size).also { array -> values.forEach { array.add(encode(it)) } }

    private fun JsonObject.field(name: String): JsonElement = checkNotNull(get(name)) { "The field '$name' is missing." }

    private fun JsonObject.text(name: String): String = field(name).asString

    private fun JsonObject.textOrNull(name: String): String? = if (has(name)) text(name) else null

    private fun JsonObject.long(name: String): Long = field(name).asBigDecimal.longValueExact()

    private fun JsonObject.int(name: String): Int = field(name).asBigDecimal.intValueExact()

    private fun JsonObject.child(name: String): JsonObject = field(name).asJsonObject

    private fun <T> JsonObject.list(name: String, decode: (JsonObject) -> T): List<T> =
        field(name).asJsonArray.map { decode(it.asJsonObject) }
}

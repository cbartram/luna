package engine.exchange

import api.predef.*
import io.luna.game.event.impl.CommandEvent
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Player

/*
 * Developer commands for the Grand Exchange. They go through an ExchangeSession, as the screens and the bots do. Slots are
 * numbered from 1.
 *
 * @author cbartram
 */

fun CommandEvent.number(index: Int): Int? = args.getOrNull(index)?.toIntOrNull()

fun session(plr: Player): ExchangeSession? {
    val session = world.exchange?.open(plr)
    if (session == null) plr.sendMessage("There is no Grand Exchange on this server.")
    return session
}

fun describe(offer: ExchangeOffer): String =
    "Slot ${offer.slot + 1}: ${offer.type.name.lowercase()} ${offer.quantity} x " +
        "${ItemDefinition.ALL.retrieve(offer.itemId).name} at ${offer.price}, ${offer.filled} done, " +
        "${offer.state.name.lowercase()}, ready ${offer.readyItems} items and ${offer.readyCoins} coins."

/** ::geplace <buy|sell> <item id> <quantity> <price> [slot] */
cmd("geplace", RIGHTS_DEV) {
    val type = OfferType.entries.find { it.name.equals(args.getOrNull(0), ignoreCase = true) }
    val item = number(1)
    val quantity = number(2)
    val price = number(3)
    if (type == null || item == null || quantity == null || price == null) {
        plr.sendMessage("Use ::geplace <buy|sell> <item id> <quantity> <price> [slot].")
    } else {
        session(plr)?.let { session ->
            session.setUp(type, number(4)?.let { it - 1 })
            session.itemId = item
            session.quantity = quantity
            session.price = price
            val result = session.confirm()
            if (result is ExchangeResult.Placed) plr.sendMessage(describe(result.offer))
            session.close()
        }
    }
}

/** ::geabort <slot> */
cmd("geabort", RIGHTS_DEV) {
    val slot = number(0)
    if (slot == null) {
        plr.sendMessage("Use ::geabort <slot>.")
    } else {
        session(plr)?.let { session ->
            val result = session.abort(slot - 1)
            if (result is ExchangeResult.Aborted) plr.sendMessage(describe(result.offer))
            session.close()
        }
    }
}

/** ::gecollect <slot> [bank] [items] */
cmd("gecollect", RIGHTS_DEV) {
    val slot = number(0)
    if (slot == null) {
        plr.sendMessage("Use ::gecollect <slot> [bank] [items].")
    } else {
        session(plr)?.let { session ->
            val result = session.collect(slot - 1, toBank = "bank" in args, asItems = "items" in args)
            if (result is ExchangeResult.Collected) {
                plr.sendMessage("Collected ${result.items} items and ${result.coins} coins.")
            }
            session.close()
        }
    }
}

/** ::geoffers */
cmd("geoffers", RIGHTS_DEV) {
    session(plr)?.let { session ->
        val offers = session.offers()
        if (offers.isEmpty()) plr.sendMessage("You have no Grand Exchange offers.")
        offers.forEach { plr.sendMessage(describe(it)) }
        session.close()
    }
}

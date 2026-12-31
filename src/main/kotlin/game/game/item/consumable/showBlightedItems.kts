package game.item.consumable

import api.predef.*
import io.luna.game.event.impl.PlayerTickEvent

// Bots have no client that shows their spells.
on(PlayerTickEvent::class).filter { !plr.isBot }.then { BlightedItems.showWhetherTheyWork(plr) }

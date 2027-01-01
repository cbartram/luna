# The Grand Exchange

The Grand Exchange is the market north west of Varrock's centre. You say what you want to buy or sell and at what price,
and the server trades it with somebody else's offer when the two meet. The other side can be offline by then, and it can
be a player or a bot.

This page is about how it works here and how to run it. The screens and sprites are part of the game cache, so both
server and client need cache `243-4.3.0` or newer, see [CACHE.md](CACHE.md).

## Rules for players

**Where.** Click "Exchange" on a clerk or on the booth in front of one to make offers, and "History" on a clerk for what
you have traded. "Collect" on a banker, bank booth or bank chest opens the collection box, so you can fetch your goods at
almost any bank. A few banks have no "Collect" option, because another option has its place. Their bankers or keepers
may still offer it when you talk to them.

**Offers.**

* You have 8 offer slots.
* What you offer is taken from you when you place the offer. A sell offer takes the items from your inventory, notes
  included. A buy offer takes the coins from your inventory first and then from your bank.
* A buy offer and a sell offer trade when the buyer pays at least what the seller asks. The price is that of the offer
  that was there first, so the newer offer gets the better deal. A buyer gets the difference back.
* Your own offers never trade with each other.
* An offer can trade a part at a time. It stays until you abort it or until it is done, and it keeps its slot until you
  have collected everything.
* Selling below a tenth of the guide price asks you once more.
* A trade changes the guide price of the item over time. An offer alone does not. A trade of something dear moves it
  further than one of something cheap: once a day for each two accounts and item, it counts as one sample for every
  5,000 coins, at most 32, where that is more than its units.

**Limits and tax.**

* You can buy only so many of an item in 4 hours, counted from the first one that you bought. The four doses of a potion
  share one limit. Selling has no limit.
* The sales tax of Old School (2 percent, paid by the seller) is off unless the server turns it on.

**Bank PIN.** An account with a PIN has to enter it for every buy offer and every time it collects. Selling and aborting
do not ask.

**Where you cannot use it.** In the Wilderness, in a duel, in a trade, in a minigame or any other special area, or while
logging out.

**Being away.** After 7 days logged out your offers stop trading. They keep their place and go on when you log in. When
you log in you are told about offers that have finished.

**Old client.** A client whose cache has no exchange screens is told to update. Nothing opens for it.

Only tradeable items on the list can be offered. Charged weapons have to be uncharged first, and items that carry their
own data cannot be offered.

## Rules for bots

Bots use the same desks and the same rules as players. The exchange is where they trade first, and trading by hand is for
the rest.

* They sell what they have no use for, and they buy things that they are looking for. An open offer is only a hope: a
  bot goes on buying the same thing in shops, and ends the offer once it has the goods.
* Bots place no buy offer for an item that nothing in the game gives more of, such as the amulet of accuracy, which only
  comes from a quest. They still buy one that somebody sells. An open offer for such an item ends when the bot next
  looks through its offers at the desks.
* A bot plans its equipment around pieces that it can get, and still takes another one that somebody offers.
* Only a short reviewed list of items can be without a source. One on it counts as having one if a monster drops it, a
  shop restocks it, it lies on the ground, a recipe makes it, or another dose, charge or poisoned form of it has one.
  This is worked out from what the server loads at the start.
* Before a bot looks for food, potions, tools or other supplies among those who trade by hand, it buys what is on sale at
  the desks. It takes that along at once and leaves no offer behind.
* While the exchange is open, bots that trade by hand stand on the square around the desks and not in the markets of the
  other towns. Those are only used when the square is full, or while the exchange is closed.
* A bot that is short of coins sells to whoever has an offer to buy there, and does not wait for a buyer.
* Merchant bots buy stock of their trade on the exchange and sell it by hand.
* A first price is near the guide price. When somebody already offers the other side for up to 10 percent off the guide
  price, the bot takes that offer.
* An offer that does not trade for about an hour moves closer to the other side, from its own price, at the next visit.
  A bot that was away takes the steps that it missed, up to `exchange.bot_price_catch_up`, and never more than 50 percent
  up or 33 percent down at one visit.
* The steps follow how much of the item others offer to buy (for at least half the guide price) and to sell (for at most
  twice of it), with the bot's own lot counted on both sides. With more than twice as much wanted as for sale, buyers
  raise twice as fast and sellers wait, and a new sale asks 10 percent more. With more than twice as much for sale as
  wanted, sellers go down twice as fast and buyers raise half as fast.
* What making an item costs only limits a bid when the materials for one batch are on sale, at the desks or in a shop
  that the bot can reach, and then by those prices.
* A sale that stays at the edge of its band for a day ends, and the item is left off for two hours, as an offer to buy
  at its most does.
* While neither side outweighs the other, no bid goes more than 10 percent over the guide price and no ask more than 10
  percent under it. That band leans 3 percent towards what the item costs in a new world, so that a price with nothing to
  hold it does not wander off. No bid goes beyond twice the guide price, however much an item is wanted, and only sales
  move the guide price.
* One account counts for at most the buy limit of an item on each side, whatever its offers hold.
* What a bot needs right now and nobody sells counts as wanted for half an hour. No offer is placed for it, so no coins
  wait for goods that would come too late.
* A shop only limits a price when the shops have the whole lot between them and the bot can go in, such as the Fishing
  Guild with Fishing 68.
* A bot pays at most what a shop asks or making the item costs, and has at most `exchange.bot_item_share` of its coins in
  its offer for one item. An offer to buy that pays the most of its bot stays for a day, then ends for two hours. A sale
  at the least that the bot takes ends, and the item is left off for two hours.
* No bot asks or bids more than `exchange.bot_price_limit` times what an item costs in a new world, or less than that
  part of it, unless the guide price is already further.
* At its next visit a bot replaces an offer to buy that is over what it pays by now, for one item by more than one
  coin or 1 percent, or for all of the offer by more than 20 percent. It ends the offer if the price it pays is less than sellers take. The bot
  also bids no more than what shops ask that have the quantity of its offer. Merchants keep their own rules.
* For its saving goal or stopgap a bot offers what it may spend on that piece, in place of `exchange.bot_item_share` and
  `exchange.bot_buy_share`. Twice the guide price, shops and making still limit the price. It offers only while that
  covers a first bid, and an offer that it no longer covers ends. The goal piece comes before other wants.
* A bot remembers the price that its offer had moved to for a week, and what it last traded at for a day.
* A trade on the exchange weighs on the guide price by its units or its value, whichever is more: one sample for every
  5,000 coins, at most 32. A single sale of a rare piece of armour counts for much, a single log for little.
* A cook bids no more for raw fish than the meals bring.
* Merchants price their stock by rules of their own.
* Bots collect at every bank that they visit.
* Bots work for the open offers to buy, those of players included. A bot that seeks profit, or that was short of coins
  a while ago, makes, buys in a shop, gathers or hunts what somebody offers to buy. An offer counts when it pays at least
  half of the guide price and no less than a shop or high alchemy. Offers of the bot itself and paused offers never count.
* A bot also picks up what lies on the ground for an offer, at the few reviewed spots that it may enter and reach, such
  as the monk's robes of the monastery north of Edgeville. No more bots go for one item than it has spawns at a spot.
* A thief of level 38 with food picks the pockets of the Master Farmers for the seeds that are wanted. One session of
  15 minutes holds a share of each wanted seed that is worth it, and what it did not bring is given up.
* Jewellery that is wanted enchanted is smithed, strung and enchanted when its parts can be had, even where the plain
  piece itself would cost more than the offer pays.
* A bot hunts a wanted drop when the trip pays: the wanted item at what is offered for it and the other drops that it is
  likely to see and that fit in its bag, less the food that it is likely to eat. It leaves food on the ground. A drop
  counts at what an offer pays for as many as it wants, and beyond that at what a shop or high alchemy gives a bot that
  can cast it, never over the guide price. The hunt ends at the wanted drop, so the other loot counts up to then. Among
  the hunts that pay, the better ones are the more likely. A bot that likes to wear the item and has none does not hunt
  it. While the offers stand and it kills something, the bot goes on for up to three trips of 10 minutes from its
  arrival, and banks for more food between them. At one place there are as many hunters as its monsters feed, one for
  every two of them and at most six. A party of bots does not call a hunter away, the party of a player does. Hunts
  reach, among others, iron boots from cockatrice and cave slime, steel boots, rune boots, rune full helms and the
  abyssal whip. A trip to the Slayer Tower or the Fremennik dungeon needs the Slayer level of the monster and what
  protects against it.
* Bots that can do the Barrows go more often while Barrows pieces have offers to buy, and buy their food and potions
  as for any visit. Such a bot holds a share of the wanted pieces for its visit. It offers a piece that it gained at
  the desks, unless it wants to wear it. While it looks for work for offers, a bot only picks the Barrows when it has
  its supplies already.
* Each kind of work is weighed by the coins that it brings for the time that it takes. A spot or the farmers are left
  alone when the way there and the wait for the goods make it pay too little.
* Such a bot looks for this work between two activities, and at the start of an outing when it is short of coins, and
  mostly takes what it finds. This look takes on one order at a time. No bot takes on an order without a slot for the
  sale, one that is free or only needs collecting, and it keeps that slot free until the sale. A bot that logs out soon
  does not look, and one with a bank PIN takes no part. Much stock or few coins do not stop work that
  needs no coins: making or rune crafting from its own materials, gathering and hunting. Buying still follows the usual
  limits.
* A bot starts work for an offer only when what it would sell to the desks is worth at least `exchange.bot_min_offer`,
  quantity times price. Offers of several buyers for one item count together. The same goes for taking goods it already
  holds there. A gathering trip for an offer comes before one for a shortage listing only when it is worth at least
  1,000 coins.
* Bots share the offers: what one bot has taken on is left to it by the others while it works for it and takes the goods
  to the desks. After a restart, and while a gathering trip is paused, the others can take it until the bot goes on. A
  bot that already holds goods of its own may still sell them to an offer that another bot works for.
* Materials on sale at the desks count when such a bot works out what it can make, up to 10 percent over the guide price.
  It spends coins for an offer only where the goods would bring them back at the guide price.
* What was made, bought, gathered or hunted for an offer goes to the desks and is offered at the price that is paid
  there, never more than was got. A bot also goes there with other goods when an offer pays at least what it asks for
  them. If the offer is gone or pays less by then, the goods are spare like any others. What was bought for an offer is
  free to sell to it, also an item that the bot keeps otherwise. When it does not get there, the bot buys none of that
  item for an hour. A gathering trip that is stopped
  before its time still takes what it got there.
* The bot log says when a bot starts work for an offer and, once, how it ends: with a sale or given up, and why. The work
  is saved with the bot and survives a restart.
* At least a tenth of its coins, and at least 1,000, never go into a buy offer of a bot. A bot also keeps what it needs
  for its plans.

## Settings

All are in the `exchange` section of `data/luna.jsonc`, and a change counts from the next start. Each one can be set from
outside with `LUNA_EXCHANGE_` and its name in upper case, such as `LUNA_EXCHANGE_ENABLED=false`.

| Setting | Shipped | What it does | Good values |
| --- | --- | --- | --- |
| `enabled` | `true` | If new offers can be placed | `false` to close it, see below |
| `slots` | 8 | Offers one account can have at once | 8, as in Old School |
| `offline_pause_days` | 7 | Days logged out after which an account's offers wait. At least 1 | 7 to 30 |
| `tax_enabled` | `false` | If sellers pay the sales tax. The coins leave the game | `true` if you want a coin sink |
| `tax_percent` | 2 | The tax, 0 to 99, rounded down and at most 5,000,000 coins for each item | 2 |
| `buy_limit_multiplier` | 1.0 | Multiplies every 4 hour buy limit | 1.0. Higher for a small world |
| `bot_share` | 0.9 | 0 to 1. How much of the bots' trips to trade go to the desks. The others trade by hand beside them. 0 keeps bots away, and they trade by hand in all towns | 0.9 |
| `bot_min_offer` | 100 | What a lot has to be worth for a bot to offer it, and what work for a buy offer has to bring. At least 1 | 100 |
| `bot_min_bid` | 25 | What a buy offer of a bot has to be worth. At least 1 | 25 |
| `bot_buy_share` | 0.5 | 0 to 1. The part of its coins a bot can have in buy offers. 0 means no bot buys | 0.5 |
| `bot_price_step` | 5 | 1 to 20. About how many percent a bot moves a price that does not trade | 5 |
| `bot_price_wait_minutes` | 60 | Minutes without a trade after which a bot moves the price. At least 1 | 60 |
| `bot_price_limit` | 5 | 2 to 100. How many times the price of a new world a bot goes to, up or down | 5 |
| `bot_item_share` | 0.25 | Above 0, at most 1. The part of its coins a bot can have in its offer for one item | 0.25 |
| `bot_price_catch_up` | 6 | 1 to 24. Missed price steps that a bot takes at one visit | 6 |

Without the whole `exchange` section, or without `enabled` in it, the exchange is closed.

A wrong value stops the server with a message that names the setting. If the exchange is off and has nothing on the
disk, the server starts without an exchange and logs the message instead.

## Commands for developers

Slots count from 1. These need developer rights.

| Command | What it does |
| --- | --- |
| `::geplace <buy\|sell> <item id> <quantity> <price> [slot]` | Places an offer of your own |
| `::geabort <slot>` | Aborts one |
| `::gecollect <slot> [bank] [items]` | Collects from one, into the bank or as items instead of notes |
| `::geoffers` | Lists your offers |
| `::gebot <bot_name> <buy\|sell> <item id> <quantity> <price>` | Makes a bot do it now. Also `abort <slot>`, `collect` and `bank [x y]`. Underscores stand for spaces |

## Files

Everything is under `data/` (in Docker on the `/var/lib/luna` volume), so it stays when the image changes.

| File | What it holds |
| --- | --- |
| `data/game/exchange/log.jsonl` | One line for every change to an offer, numbered |
| `data/game/exchange/state.json` | All offers, buy limits and histories at one moment. It is written every 10,000 changes and at start and stop, and then the log begins anew |
| `data/game/save_recovery.json` | Player saves and exchange changes that were written together and are not yet in their own files |
| `data/game/def/items/exchange.jsonc` | The items that can be traded, with their buy limits. Part of the image |

Items and coins that wait in offers are only in `data/game/exchange`, not in any player save. The files are missing until
there is something to keep.

## Backup and going back

Stop the server, then copy the whole `data` folder, or the whole Docker volume. The exchange, the player saves, the bot
saves and `save_recovery.json` belong to one moment. **Never restore one of them without the others**, or items and coins
appear twice or are lost. A copy taken while the server runs can be out of step between the files.

With `game.serializer` set to `SqlGameSerializer`, the player and bot saves are in the database and not under `data`, so
a copy of `data` alone is not enough. Stop the server, then copy `data` and dump the database, both before the server
runs again, and always restore both from that same moment. If only one side is restored:

| What is older | What happens |
| --- | --- |
| The database, while `data/game/exchange` is newer | Items and coins that were put into offers since the backup are in the saves again and in the offers too. What was collected since then is gone from the saves and from the offers |
| `data/game/exchange`, while the database is newer | Items and coins that were put into offers since the backup are in neither. What was collected since then is in the saves and waits in the offers again |

`data/game/save_recovery.json` belongs to the `data` side. At start the server writes the saves in it over those in the
database, so an old copy of the file takes those accounts back.

Before you go back to an older server version:

1. Start the newer version once and stop it cleanly. While `save_recovery.json` holds changes of the exchange, an older
   server refuses to start instead of dropping them.
2. Close the exchange rather than go back, if that solves your problem (see below).
3. A version from before the exchange ignores `data/game/exchange`. What is in offers stays there, out of reach until a
   newer version runs again. Nothing is deleted.
4. A version that is older than the format of the files refuses to start.

## After a crash

Start the server again. It reads `state.json`, then the log, then the changes in `save_recovery.json`. A last line of the
log that was cut off is dropped, and nothing that could already have been collected is lost. Bots go back to where they
were saved last, together with what the exchange did since, as they do without the exchange.

While the disk fails or is too slow, the exchange says that it is not available and changes nothing. It tries again by
itself.

If the server refuses to start with `Could not read ... of the Grand Exchange`, the files are damaged or do not belong
together. Do not delete or edit lines. Put back the latest backup of the whole `data` folder, and keep a copy of the
damaged one.

## Add an item

1. The item has to be tradeable in `data/game/def/items.jsonc` (and in `data/dumps/items.json`).
2. Run `python -I data/tools/exchange/items.py`. It writes `exchange.jsonc` from the list of the Old School wiki, with
   buy limits, so do not edit that file by hand. An item that the wiki does not list does not get in. Items from a newer
   cache are found by their number in `data/tools/maps/items.txt`. The four doses of a potion go into `POTIONS`, and a
   tax free item into `TAX_FREE` in the tool.
3. Read what the tool prints and check the difference with `git diff`.
4. The search of the client reads its list from the cache, so build and publish a new cache version, see
   [CACHE.md](CACHE.md). Until then the server takes the item, but buyers cannot search for it.

## Close it again

Set `LUNA_EXCHANGE_ENABLED=false` on the server (or `"enabled": false` in `data/luna.jsonc`) and restart. No new image is
needed for the variable.

* Nobody can place a new offer, neither players nor bots. Choosing to buy or to sell only says so.
* A player who still has offers can open the screens at the clerks, booths and banks as before, abort them and collect.
  A player without offers is told that the exchange is not open.
* Offers that are already there can still trade with each other, for example when an account that was away logs in.
* Bots leave their offers alone and stay away. What is theirs stays in the offers until you open the exchange again.
  Until then they do not count on it, and get what they need elsewhere.

## Where to look

The [dashboard](DASHBOARD.md) has to be on (`LUNA_DASHBOARD_ENABLED`). `#/economy` shows the last 24 hours or 7 days of
the exchange and of trades by hand. `#/item?id=<id>` shows the offers, prices and traders of one item, and
`#/bot/<username>` the offers and profit of one bot. It keeps these records for 7 days, in `data/dashboard/history`.

The server log has the warnings and errors of the exchange. Search it for `Grand Exchange`.

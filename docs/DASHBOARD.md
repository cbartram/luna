# Bot dashboard

A small web server inside the game server, for admins who want to see what the bots are doing. It only reads: nothing
on it changes the game. It is off by default.

## Turn it on

Pick a token of at least 32 characters and pass it in the environment, so it never ends up in git:

```bash
export LUNA_DASHBOARD_TOKEN=$(openssl rand -hex 32 | tr -d '\r')
LUNA_DASHBOARD_ENABLED=true ./gradlew run
```

Open http://127.0.0.1:43596 once the server logs `Bot dashboard ready` and sign in with the token, or with the game
account of an [administrator or developer](#signing-in).

| Setting in `data/luna.jsonc` | Variable | Default |
| --- | --- | --- |
| `dashboard.enabled` | `LUNA_DASHBOARD_ENABLED` | `false` |
| `dashboard.bind_address` | `LUNA_DASHBOARD_BIND_ADDRESS` | `127.0.0.1` |
| `dashboard.port` | `LUNA_DASHBOARD_PORT` | `43596` |
| `dashboard.token` | `LUNA_DASHBOARD_TOKEN` | empty |
| `dashboard.token_login` | `LUNA_DASHBOARD_TOKEN_LOGIN` | `true` |

The server refuses to start when the dashboard is enabled with a missing or short token, or with the port of another
listener. With `token_login` set to `false` the token signs nobody in and may be left out, and the server refuses to
start if accounts cannot sign in either.

The dashboard speaks plain HTTP. Before you bind it to anything but loopback, put a TLS proxy or a private network in
front of it. Behind a proxy that sends `X-Forwarded-Proto: https`, the session cookie is marked `Secure`.

In a container, set `LUNA_DASHBOARD_BIND_ADDRESS=0.0.0.0` and publish the port, since loopback is only reachable from
inside it.

## The home page

The first page shows how the server and its world are doing, what just happened, and a table of every online bot. It
follows them live, and nothing on it changes the game.

* The **[overview](#the-overview)** at the top is about the whole server. The filters do not apply to it.
* The **bar** above the table is split by how many bots are in each activity. An activity's color and shape are the same
  everywhere on the dashboard. Errands for food are light yellow circles and those for tools light yellow diamonds. The
  legend below the bar also lists the activities that no bot is doing, with a 0. Click either to see only that activity,
  and again to see all.
* Search for parts of a username, activity, script, zone or subzone. Every word has to match. Zones and scripts have a
  dropdown each, with counts.
* The filters apply to the feed, the bar and the table, also to the [map](#the-map), and stay when you switch to it. The
  bar and the dropdowns count what the search and the other filters let through, and bots without a value count as
  `No activity`, `No zone` or `No script`.
* The **table** has a row for each bot. Click a column's title to sort by it, and again to turn the order
  around. Bots without a value come last. The filters and the titles stay in view while the page scrolls. In a window
  that is too narrow for all columns, the table scrolls by itself below its titles, and the filters scroll away.
* `For` is how long a bot has been at its activity, `Aim` the level it is going for, and `XP/h` how fast it has gained
  experience since the activity began, in all skills together. `Wealth` is what everything it owns is worth, up to a minute
  ago. A developer account that runs automation has a badge beside its name.
* Click a row to open the bot at `#/bot/<username>`, or its arrow with the middle mouse button for a new tab.
* The address holds the search, the filters, the order of the table and the place on the map, such as
  `#/map?zone=VARROCK`. A bookmark, a link or a reload brings them back.
* The time of the last update is in the top right corner, with a warning once it is more than 5 seconds old. A lost
  connection comes back by itself.

* On a phone or in another narrow window the links at the top scroll sideways, the names stay in view while the table
  does, and on the map page the legend is below the map. Hold a finger on a chart and move it sideways for single
  values, and tap anything that has a hint to read it.

### The overview

Three tiles show what the server uses now and how that went in the last hour. The number above each chart is what its
upper edge stands for. CPU and tick times that stay below half of their limit are drawn on a smaller scale, so that
their changes can be seen. Once they come closer, the chart reaches up to the limit, a dashed line. The memory chart
always does. Point at a chart, or go there with the Tab key and use the arrow keys, for a single value and its time.

* **CPU** is how many processor cores the server kept busy on average. The limit is that of its container, or all cores of
  the machine if it has none.
* **Memory** is what the container uses, without the files that the kernel only caches. It is the number that
  `kubectl top pod` shows, and the container is killed when it goes above the limit. The part of it that is the Java heap
  is below the chart, with what the garbage collector has yet to free. Outside of a container the tile shows the
  **Java heap** alone.
* **Game tick** is how long the game worked on a tick on average. A tick starts every 600 ms, so one that takes longer
  makes everything in the game late. The gray line is the slowest tick of each measurement, and below the chart is the
  slowest one of the last hour.
* A tile turns yellow when CPU or memory reach 90% of the limit, or when a tick of the last minute took longer than
  600 ms.
* The server measures every 15 seconds, also while nobody looks. A restart begins a new hour.

**World** shows how many real players are online, how many bots are and how many the server wants, how many times the
normal experience players and bots gain, how long the server has been accepting logins, and how many bots there are with
those that are offline. The wanted number is `bots.base_online_count`, unless somebody set another one in the game or
`vary_population` in `data/game/bots/hours.jsonc` lets it follow the time of day. Bots that were brought in for an event
do not count here, so the number at the top of the page can be higher.

### The live feed

Logins, logouts and changes of activity come from comparing two updates, so they are only known while the page is open.
Nothing of that kind is reported for the first update, or when more than 10 ticks passed since the last one. More than
10 logins or logouts in one update are one line.

Level ups, deaths, kills of players and bosses, and rare drops come from the [server](#the-fleet), which remembers the
last ones. They are there with their own time when the page is opened, and after a lost connection. A busy kind does not
push out the others. Level ups of the same bot and skill are one entry.

The feed shows the newest 100 entries, and the buttons above it narrow it down to one kind. The filters of the page look
at what the bot was doing, and where, when it happened.

### The map

`#/map`, or `Map` in the header, shows where the bots are. The filters are those of the home page.

* Drag the map to move it and turn the wheel to zoom. With the keyboard, the arrow keys move it, `+` and `-` zoom and
  `0` shows everything. On a touch screen, one finger moves it and two zoom.
* The corner at the top left says which tile the mouse is on, as `x, y, plane`, and the tile has an outline. These are
  the numbers for `::move` in the game: `3222, 3218, 0` is `::move 3222 3218 0`. On a touch screen, tap a place to see
  them.
* Choose a part of the world and a plane at the top, each with how many bots are there. `Special areas` are places such
  as Zanaris and the minigames, and `Dungeons` is everything underground. `Instances` appears while a bot is in a copy
  of a place that was made for it, such as the Fight Cave. There is no image of those.
* Point at a marker for the bot's name and activity, and click it to open the bot. When several bots stand on the tile,
  the click lists them to choose from. A tap always shows the names first, and a tap on a name opens the bot.
* On the upper planes the ground floor shows through where they are empty.
* The surface is a square. Where the game has no map around the land, water is drawn, but there is nothing to stand on.

The images are drawn ahead of time, because that takes several hundred megabytes of memory and about ten seconds that a
running server should not spend on it. The Docker image comes with them. Anywhere else, draw them once:

```bash
./gradlew renderDashboardMap
```

It writes 6 MB to `data/dashboard/map`. The server does not need a restart, only open the map again. Without the images
it is a plain grid, and everything else on it works. Draw them again after switching to another cache.

### The bosses

`#/bosses`, or `Bosses` in the header, shows every boss that bots go to again and again with its picture, and any other
that one of them has killed. Click a boss to see only what is about it, and again to see all. The filters of the other
pages do not apply here.

**Groups right now** follows the bots that are after a boss, live:

* `Gathering` is a party that waits at a bank for others, with how many it needs, who called it together, who has packed
  and when it gives up. `On the way` is a party that has set off. `Fighting` are all bots in the lair of the boss, since a
  party breaks up when it arrives. `Getting ready` are bots without a party that are not there, for example because they get
  supplies.
* Each bot has its hitpoints and the monster it is attacking, and a boss that is being attacked has its health.
* At the Barrows and in the Fight Cave every bot fights alone, so it is a group of its own there.

**Boss kills** says how often bots killed each boss, with the five best killers of each. The boss that was killed most often
comes first.

* Bots that are offline count as well. Their kills are read from the saves once the server is up, so in a large world
  they may be missing for a few seconds after a start.
* A kill belongs to the bot that did the most damage, as the loot does. Only the bot that woke a Barrows brother can
  fight it.
* Which monsters are bosses is in `data/game/def/npcs/bosses.jsonc`. Quest bosses are among them. Nazastarool dies three
  times in one fight, and each of those counts. Kolodion of the Mage Arena and Delrith, who is banished, do not count.
* Bots that were brought in for an event are left out, because they are never saved.
* Kills from before the server counted them are unknown, except that a bot which remembers its first kill of a boss has
  at least that one.

**Who is ready** says for each boss that bots go to, alone or in a group, how many of them have each level it takes. Point
at a level to see how many bots lack nothing but that one. The closest bots are those that need the fewest levels more in
all. Only levels count here. A bot also needs gear, food and other supplies before it goes. The numbers are the rules of
`BossReadiness`, and are asked for when the page is opened.

## The drops

`#/drops` shows what every monster drops and how often. The list finds monsters by their name or by what they drop:
`dragon axe` lists everything that can drop one, with the odds of each. The strongest bosses are at the top. Monsters of
one name with different drops, such as goblins, are one entry with a button for each kind.

The drops of a monster are icons grouped by rarity, or a table that can be sorted. Always is every kill, Common goes to
1/25, Uncommon to 1/100, Rare to 1/1,000, and all below is Very rare. What is in a table with a rate of 0 is Turned off.
Point at an icon for its exact chance and for the kills it takes until half of all players have it. A click on it lists
every monster that drops the item.

The odds are those of one kill now, by a player without a Ring of Wealth. They come from the tables that the server rolls on
and not from `drops.jsonc`, so they hold what is only decided there: bank notes, chances that add up to more than 1, the
gem and rare drop tables, and the scrolls of Treasure Trails, which only drop for a player without one. A monster is on the
page as soon as `DropTableHandler` has a table for it, and nothing else has to be done for new ones. Loot that is not
in the table of an NPC is not there, such as that of the Barrows chest and the keys for some clues.

Scurrius has a second table, for everybody who fought him without dealing the most damage. The page shows it below the first
one. It is `fighter_drops` in `drops.jsonc`, and only works for a boss that shares its kill count (`CountedBoss`). All rolls of
a kill together give at most one unique drop, so the odds of the spine there are those of one roll.

**Unique drops** are the items that no other monster has in a table of its own. Bank notes, scrolls and what is on a shared
table do not count. For some monsters that finds the wrong things, such as the supplies of the Kalphite Queen, so
`data/game/def/npcs/uniques.jsonc` names theirs instead. Add a monster there only when its unique drops look wrong. The
server reads the file when it starts, so a change needs a restart.

### More unique drops

Unique drops can come more often, for every monster or for single ones. `game.unique_drops` in `data/luna.jsonc` holds
what the server starts with:

```jsonc
"unique_drops": {
  // 1.0 is the normal rate, 5.0 is five times as often, and 0.0 turns them off.
  "multiplier": 5.0,
  // Monsters that have their own multiplier instead, by name.
  "monsters": {"King black dragon": 10.0}
}
```

The variables are `LUNA_GAME_UNIQUE_DROPS_MULTIPLIER=5` and
`LUNA_GAME_UNIQUE_DROPS_MONSTERS={"King black dragon": 10}`. An administrator can also change it in the game, from the next
kill on and until the server stops:

| Command | What it does |
| --- | --- |
| `::droprate` | Shows the multipliers |
| `::droprate 5` | 5 times as often for every monster without a multiplier of its own |
| `::droprate 10 king black dragon` | 10 times as often for one monster |
| `::droprate reset`, `::droprate reset king black dragon` | Goes back to `data/luna.jsonc` |

What counts as unique is what this page lists under **Unique drops**. To multiply something else, give the monster an entry in
`uniques.jsonc` with all of its unique drops, because an entry takes the place of the ones that were found.
What always drops, the gem and rare drop tables and the scrolls of Treasure Trails stay as they are. The page has the multiplier
for all monsters at the top and the one of a monster beside its unique drops. The odds everywhere are the ones that the
server rolls with now, and what differs from its normal rate has that as well. An open page follows a change within a minute.

A roll still gives one item at most. More unique drops first replace the kills that gave nothing from that roll. After that
the other items of the roll become a little rarer, which the page shows too. Where the unique drops would fill more than
the whole roll, they come less often than the multiplier says.

## The pages about the whole world

These pages also know the bots that are offline. Their saves are read once after a start, and a bot is updated when it logs
out. Each page asks for its numbers when it is opened and again every now and then, so nothing of this is in the live
stream. What somebody chooses on a page is in its address.

### Population

`#/population` shows how many bots are in each band of levels, for each skill. A lighter cell holds more bots, by the
square root of their share, so that the few with high levels stay visible. Choose a skill to rank bots by it. Beside it are
the leaders, below it the combat levels, and a table that compares the personalities. All of it follows the choice of a
personality and of online or offline bots.

The wealth of a bot that is offline is from when it logged out, or from the start of the server. What its Grand Exchange
offers hold is as it is now, for online and offline bots.

### Social

`#/social` draws who knows whom. Everybody that a bot feels something about is a circle, and the more of the people shown
feel something about them, the larger it is. A red line is a grudge and a blue one a liking, wider and stronger with the
feeling, and an arrow points at whom it is about. Filled circles are online. A square is somebody who is no bot, such as a
real player.

All ties at once are too many to read, so each view answers one question, and a line above the graph says what it shows:

* `Most resented`, the first one, has the eight people with the most grudges against them and everybody who bears those.
  `Best liked` is the same for likings.
* `Mutual` has the pairs who feel the same about each other, which are feuds and friends.
* `Circles` has the circles of friends: groups of three or more bots who have more friendships with each other than with
  others. Two bots are friends when both like each other by 0.2 or more. Nobody assigns the circles.
* `Online now` has the ties between people who are online.
* `Everybody` has all of them. This view, `Mutual` and `Online now` can be narrowed down to grudges or likings, and every
  view to ties of some strength.
* Click somebody, or search for them, to see them alone with the people they have a tie with and the ties between those. The
  list on the right then says what they feel and what others feel about them. Click another one to go on from there, or
  `Back to all`. `Show in the social graph` in the journal of a bot leads here as well.
* Drag somebody to pull them out of the crowd. Those they have a tie with follow, others make room, and everybody bounces
  back once you let go. Drag the space between people to move the graph.
* Groups without a tie between them lie beside each other.
* Drag, zoom and use the keyboard as on the [map](#the-map). Zoom in to see all names.
* Without somebody chosen, the right side ranks who is best known, resented and liked, and the pairs who feel the same
  about each other, and compares the personalities.
* The strengths fade with the time a bot is online, as in its memory. A bot that knows nobody is only counted.

### History

`#/history` shows the last 24 hours or 7 days: bots online against the wanted number, what they did, the experience all of
them gained in an hour, deaths and kills, and the likings, grudges and friendships between people. A dashed vertical line is a start of the server, which every deploy causes.
Point at a chart or use the arrow keys for the values of one time, or open the table below it.

The server writes one line a minute, also while nobody looks, to `data/dashboard/history`. It keeps 7 days, which take
about 5 MB, and goes on after a restart. A gap means that it was not running. Experience of a bot between its last minute
and its logout is not counted.

### Health

`#/health` shows what goes wrong:

* **Every bot online** is one dot for each bot. Lit are those that stand still, those that start a script over and over, and
  those that wait for others. A bot counts once, by the first of these. A click on the dot of a bot that stands still shows
  it on the map below. Point at one of the counts to see only its dots.
* **Scripts in a loop** were started 10 times or more by one bot within 10 minutes. A script that carries on after an
  interruption was not started again. The dial of a bot turns as often as its script starts.
* **Where it goes wrong** is a map with a list beside it. Whatever is chosen in one is marked in the other.
  * **Standing still** are bots that have not moved, gained experience, or gained or lost an item for 5 minutes. Those that
    trade or socialize **wait for others** and have a list of their own.
  * **Failed trips** are those that a bot gave up after its last attempt, by region of the destination. The area of a bubble
    stands for how many failed. The dashed line of the chosen one begins where the last bot got stuck, if the reason says so.
* **Trouble by script** counts the lines of the decision logs that the [bot page](#the-decision-log) marks as trouble, by
  the script that ran. The size of a tile is the number of lines, in the last 24 hours or the last hour, and its color how
  many there are for each hour that bots ran the script. A click on a tile tells more about it, with the bots that stand
  still in that script. The table below the tiles has the same numbers.

The last hour is compared with the average of the hours before it once the server has counted for 3 hours. An arrow on a tile
says that there is at least half as much again, or a third less. The address holds what is chosen, so a link leads to the same
bot, region or script.

The counts are for the last 24 hours and begin again with a restart. The server reads the logs every 6 seconds. A bot that
writes more than 100 lines in that time loses some, and the page says how many.

### Economy

`#/economy` shows the last 24 hours or 7 days of the Grand Exchange and of trades by hand. The two have the same two
colors all over the page.

* **Numbers at the top:** trades and their value, open offers, the coins and goods that offers of bots hold, the part of
  ended offers that filled, the median time to fill, and the tax removed (only while the tax is on or when some was
  removed). Each says how it changed, where the records reach back far enough to compare.
* **Volume over time:** the value traded for each hour.
* **Items on the exchange**, to sort by any column and to search: best buy and sell price, the gap between them, wanted,
  on offer, traded, value, last price, guide price and its change. The first 100 are shown.
* **Wanted, and nobody sells** and **For sale, without a buyer**, the latest 40 trades, and who trades the most on the
  exchange with their profit.
* Which prices rose and fell the most, every item with a price, how many coins there are, and how wealth is spread over
  the bots.

The time, both searches and the sorting are in the address. A line at the top says when the exchange is off or nothing
was traded on it, and from when on its numbers are complete. The numbers come from `/api/exchange`,
`/api/exchange/items` and `/api/economy`.

Search for any item with a price by parts of its name, or click one anywhere on the page. **The page of an item**,
`#/item?id=453`, shows:

* its guide price now, and by how much that changed in the last hour, day and week as far as prices are known,
* **on the exchange now:** the best buy and sell price, the gap between them in coins and percent, how many are wanted and
  on offer, the last trade and the buy limit,
* **the order book:** both sides by price with the quantity at each price, as bars that meet in the middle. A click on a
  price, or Enter on it, lists its offers. The arrow keys move between the prices,
* **the open offers**, to sort by any column: who made each, buy or sell, price, quantity, how much has traded, how far the
  price is from the guide price, and age. A real player shows only as "a player" with a price and what is left,
* **what drops it:** monsters on a line from Always to 1/100,000, and in a list with the likeliest first. Monsters at
  about the same odds share a stack of up to three portraits with the number of the others above, and the list has eight
  until it is asked for all. The slider sets a number of kills, and the bars show the chance to have the item at least
  once by then. Choosing a rarity lists only its monsters and fades the others on the line. A click on a monster opens
  [its drops](#the-drops). An item that no monster drops says so,
* the guide price over time, with marks for what was paid on average in each hour: by hand, and on the exchange apart for
  trades in which the buyer came last and those in which the seller did. Only trades of nothing but this item for nothing
  but coins count for that,
* how many of it changed hands, in all and for each hour, by hand and on the exchange. A narrow window takes steps of 6
  hours for 7 days,
* who buys and who sells the most of it on the exchange, and the last trades with it, by hand and there, with their tax.

An item that cannot be on the exchange, or has nothing there, shows one line instead of those parts. The numbers come from
`/api/economy/items/{id}` and `/api/exchange/items/{id}`, which is asked for the offers of one price where it did not list
all of them. The number of a bank note shows its item. What drops it comes from `/api/drops`, which the page keeps for 5
minutes because it is the same for every item.

Prices are written every 10 minutes, which is how often the game changes them, and trades as they happen, to the same folder
as the history and for the same 7 days. Items that cost less than 20 coins are left out of the movers, because one coin more
is a leap for them. Only trades with a bot are recorded, a real player in one of them is not named, and what is bought in
shops does not count. Trades on the Grand Exchange count here beside those made by hand, and `exchange` marks them.

## The bot page

`#/bot/<username>` shows one bot and follows it live: what it is doing, its goals, what it is trying to get, its items,
where it is and its stats, its decisions and messages with the newest first, and a journal of what it remembers. What it
is doing, why and where comes before what it owns and wants.

* The **map** follows the bot. The pink line is the way it came, which fades with age and has gaps where the bot
  teleported. The smaller markers are the other bots around, with their names as on the [map](#the-map). Drag the map to
  look around, which stops following, and click `Follow` to go back to the bot. The mouse wheel scrolls the page, and so
  does one finger that moves up or down. Two fingers zoom, and also move the map once it does not follow the bot.
* The yellow dashed line to a flag is the trip the bot planned. It is straight from one point of the plan to the next,
  so it is not the exact path, and it has gaps where the bot does not walk, such as ladders, ships and teleports. The
  page reads it from the bot's decision log, where the server writes it (`WebWalkPlan.toString()`). When the page is
  opened in the middle of a trip, the part up to the next point may be missing, or the whole trip if its line has left
  the log. The line goes away when the bot arrives or fails, or when its script is paused or stopped.
* The **skills** are in the order of the game's skills tab, each with the level now, the real level and the progress to
  the next one. A cell lights up when the skill gains XP. The bot's aim is outlined, and a skill it wants to reach in
  the long run has a star. Point at a skill, or go there with the Tab key, for its exact XP.
* **Player killing** is there for bots that hunt players. It tells what nothing in the game gives away: whether the bot is a
  lackluster, ordinary, good or master fighter, how good it is at praying, changing gear, special attacks, freezing, eating
  and judging a fight, and how many fights it learned from. The word is also among the facts at the top, as `PK skill`. A
  bot that did not log in since 2027-01-01 has no such skill yet.
* Items show as they look in the game, also as bank notes and in larger stacks. Point at one for its name, its exact
  amount and what it is worth.
* A stack's amount is written as in the game: in full up to 99999, then rounded down to 100K and from ten million on to
  10M. Values are shortened too. Hover over a total for the exact number.
* A script shows its status and how long ago it last started or resumed, with the top of the stack first.
* Placeholders in the bank are faded with a dashed border, and fillers are hatched. The bank is listed as its first tab shows it in
  the game: what is in no tab, then each tab.
* When the bot logs out, the page says so and keeps showing how it was. It goes on by itself when the bot is back.
* The page of a bot that is offline shows what its save says: its items, skills, goals and memory. What it wants, how it
  feels, its decisions and its messages are not in there.

The part about the [Grand Exchange](#the-grand-exchange) asks its own route every minute, so the live stream stays
small. The page shows the slots from 1, as the game and the commands do.

* **Slots:** the eight of the game, each with its side, item, progress, price, how far that is from the guide price, how
  long ago it was placed and what waits to be collected. A list below adds up what waits in all of them.
* **Result:** coins earned and spent for the last 7 days, the tax while it is on or when some was paid, and the profit on
  what it bought and sold again. A profit shows only where something was.
* **Finished offers** of the last 7 days, to sort by any column, and the **buy limits** that are used up.

A bot without an offer or a trade there in the last 7 days gets one line, also while the exchange is off. The page of an
offline bot shows its offers as well.

The name in the address has to be exact, as the home page links it.

### The decision log

* `Steps` sorts the lines into steps such as travel, bank and work, each with an icon and a word. Steps that repeat right
  after each other become one entry: how many trips there were, how long one takes from its start to the start of the
  next, and what it is made of. Click an entry for its lines.
* Trouble is never folded away. `Trouble` shows nothing else, with the number of lines about it on the button.
* `Raw` is every line as the bot wrote it.
* The server only keeps the last 100 lines of a bot, which is under three minutes for most. The page collects up to 2,000
  while it is open. It says how many lines it missed, for example after a lost connection, and starts over when the bot
  logs in again.
* The rules are patterns in `steps.js` for texts that come from hundreds of scripts. A line that no rule knows belongs to
  the step before it, so a new wording never hides a line.

### The journal

* The diary is a ribbon of the sessions the bot remembers, oldest first, with the one it is in at the end. A block has the
  color and mark of its activity. It rises above the line when the session went well for the bot and falls below it when
  it went badly. Its width grows with the square root of the minutes. Point at a block, or reach it with the keyboard, for
  its numbers.
* The bars of the mood are how likely the bot is to feel each emotion, and the arrow on them is which way the last day has
  moved that.
* People are ordered by how strongly the bot feels about them. A name is a link while a bot of that name is online. Others,
  such as real players, are text. How long ago something happened with them counts **the time the bot was online**, because
  that is how it remembers people. All other ages are real time.
* A part that the bot remembers nothing for is left out.
* The bosses it killed are counted for all its life. The numbers beside other monsters are only what it still remembers.
* `Show as text` is what `View memory` of the developer item shows.

Every tab that shows the fleet, the map or a bot keeps a connection open, and browsers allow six to one server over
plain HTTP. With six open in one browser, the next tab has to wait until one of them is closed, and so does signing out.

The icons come from the game cache alone. It has no pictures of items, so the server draws one from the item's 3D model
when a browser first asks for it, like the client does. That takes less than a millisecond, and browsers keep the icon
for good. Nothing has to be set up for it. The icons of the skills are in the cache as they are, and come as one image.
An item or skill whose icon is missing shows its name.

The page is plain HTML, CSS and JavaScript modules, without a build step. The server only sends files that end in `html`,
`js`, `css`, `json`, `svg`, `png` or `ico`, and its policy blocks inline scripts and styles.

Modules that work without a page have tests in `src/test/js`. They need Node 22.7 or newer and nothing else:

```bash
node --test "src/test/js/*.test.js"
```

## Signing in

* A browser sends `{"username": "<name>", "password": "<password>"}` or `{"token": "<token>"}` to `POST /api/login` and
  gets a session cookie. The session lasts until the dashboard was not opened for `dashboard.session_days`, 90 by default.
  `POST /api/logout` ends it.
* Sessions survive a server restart. `data/net/dashboard_sessions.json` holds the SHA-256 of their ids, so a copy of the
  file signs nobody in. Delete the file while the server is stopped to sign everybody out.
* A script can send `Authorization: Bearer <token>` with every request instead.
* After five failures an address has to wait, first one second and then twice as long each time, up to a minute. Until
  then it gets status 429 with a `Retry-After` header. So does an account, from whatever address somebody tries it.
  Behind a proxy everybody shares the proxy's address, so they share the wait too. Open sessions keep working.
* Somebody who keeps failing on purpose can keep an account waiting, even for the right password. Leave the token on as
  the other way in unless only trusted people can reach the dashboard.

### With a game account

An account can sign in if its **save** has the rights `ADMINISTRATOR` or `DEVELOPER`, it is not banned and it is not a
bot's. Everybody else gets the same answer, `Invalid credentials.`, and the server log only says which address failed.

* `game.developer_usernames`, beta mode and the whitelist do not count by themselves. But the game writes the rights that
  a player has into the save, so **an account that was created in beta mode (`game.runtime_mode` `DEVELOPMENT`) is saved as
  a developer** and can sign in, as can one of the `developer_usernames` after playing once. On a world that others can
  join in beta mode, keep them from reaching the dashboard.
* Rights that change in the game count once the account is saved, which happens when it logs out and every
  `game.autosave_minutes`. The server reads the saves of everybody who is signed in at startup and every five minutes, and
  ends the sessions of accounts that lost their rights, were banned or changed their password. Changing the token, or
  turning it off, ends the sessions that were started with it.
* With `game.password_strength` set to `NONE` the game accepts any password, so no account can sign in.

## Routes

Answers are JSON with camelCase names. An error is `{"error": "<what went wrong>"}`.

| Route | Sign in | Answer |
| --- | --- | --- |
| `GET /api/health` | No | `{"ok": true}` |
| `GET /api/login` | No | Which ways to sign in are turned on: `account` and `token`, each `true` or `false` |
| `POST /api/login` | No | The same as `/api/me`, and the session cookie |
| `POST /api/logout` | No | `{"ok": true}` |
| `GET /api/me` | Yes | `signedInWith` (`account`, `token` or `bearer`), the account's `username`, and for a session `expires` in epoch milliseconds |
| `GET /api/bots` | Yes | Every online bot, see below. 503 when the game does not answer within two seconds |
| `GET /api/bots/{username}` | Yes | Everything about one bot, see below. 404 when there is no bot of exactly that name, 503 as above |
| `GET /api/population` | Yes | Every bot with its levels, wealth and personality, offline ones included |
| `GET /api/social` | Yes | The `people` that bots feel something about, and the `ties` between them by their places in that list |
| `GET /api/boss-readiness` | Yes | How many bots have the levels for each boss |
| `GET /api/drops` | Yes | What every monster drops and how often, now and normally, about 600 KB |
| `GET /api/history` | Yes | The last 24 hours in steps of 5 minutes, or with `?hours=168` the last 7 days in steps of 30 |
| `GET /api/bot-health` | Yes | What goes wrong with the bots. `/api/health` only says that the listener runs |
| `GET /api/economy` | Yes | Prices, trades and wealth of the last 24 hours, or of 7 days with `?hours=168` |
| `GET /api/economy/items` | Yes | Every item with its price and trades, for the same times |
| `GET /api/economy/items/{id}` | Yes | The prices and trades of one item, for the same times. 404 when no price of it is known |
| `GET /api/exchange` | Yes | The Grand Exchange as a whole, for the last 24 hours, or 7 days with `?hours=168`. See [below](#the-grand-exchange) |
| `GET /api/exchange/items` | Yes | Every item with an open offer or a trade on the exchange, for the same times |
| `GET /api/exchange/items/{id}` | Yes | The order book and trades of one item or its note, for the same times. 404 when there is no such item |
| `GET /api/exchange/bots/{username}` | Yes | What one bot does on the exchange, for the same times. 404 when there is no bot of exactly that name |
| `GET /api/stream` | Yes | The fleet, live, as Server Sent Events. With `?watch=<username>` one bot as well |
| `GET /api/icons` | Yes | How to ask for the icons of items, bosses and skills, see below |
| `GET /api/icons/{id}-{version}.png` | Yes | The icon of an item, 32 pixels on each side. 404 for an item or a version that does not exist |
| `GET /api/icons/npc-{id}-{version}.png` | Yes | The picture of an NPC, 128 pixels on each side. 404 as for items |
| `GET /api/icons/skills-{version}.png` | Yes | The icons of all skills beside each other, see below. 404 for another version |
| `GET /api/map` | Yes | The images of the world map, see below |
| `GET /api/map/{file}` | Yes | One of those images, a PNG. Its name changes with its content, so browsers keep it for good |

Every other path is a page from `src/main/resources/dashboard`. The KDoc of `PopulationSnapshot`, `SocialSnapshot`,
`BossReadinessSnapshot`, `DropsSnapshot`, `HistorySnapshot`, `HealthSnapshot`, `EconomySnapshot` and
`MarketItemSnapshot` shows the JSON of those routes. The routes of the exchange are described here.

### The fleet

`GET /api/bots` answers with every online bot at one moment. It is at most two game ticks (1.2 seconds) old.

```json
{
  "tick": 1042,
  "time": 1797612479645,
  "server": {
    "onlineSince": 1797609860000,
    "players": 2,
    "bots": 487,
    "botTarget": 500,
    "botAccounts": 1349,
    "botExperience": 13.0,
    "playerExperience": 5.0,
    "load": {
      "time": 1797612470000,
      "seconds": 15,
      "cores": 4,
      "container": true,
      "memoryLimit": 6144,
      "heap": 3012,
      "heapLimit": 4608,
      "cpu": [0.52, 0.49],
      "memory": [5021, 5048],
      "tick": [50, 51],
      "slowestTick": [74, 81]
    }
  },
  "bots": [
    {
      "username": "brad_nomad",
      "combatLevel": 3,
      "totalLevel": 30,
      "personality": "NO_LIFE",
      "activity": "TRAINING_SKILLS",
      "script": "MineBotScript",
      "zone": "VARROCK",
      "subZone": "VARROCK_SW_MINE",
      "position": {"x": 3182, "y": 3376, "plane": 0},
      "automation": false,
      "minutes": 12,
      "aim": {"skill": "Mining", "level": 14, "target": 15},
      "hourlyExperience": 5400,
      "wealth": 28900
    }
  ],
  "activities": {"TRAINING_SKILLS": 1},
  "zones": {"VARROCK": 1},
  "scripts": {"MineBotScript": 1},
  "news": [
    {
      "number": 1797612000417,
      "time": 1797612470200,
      "kind": "LEVEL",
      "bot": "brad_nomad",
      "skill": "Mining",
      "level": 15,
      "gained": 1
    }
  ],
  "bosses": [
    {
      "name": "Giant Mole",
      "kills": 14,
      "bots": 2,
      "best": [{"bot": "brad_nomad", "kills": 9}, {"bot": "zoe_kid", "kills": 5}]
    }
  ],
  "bossGroups": [
    {
      "boss": "Giant Mole",
      "phase": "RECRUITING",
      "zone": "FALADOR_EAST_BANK",
      "size": 4,
      "until": 1797612960000,
      "members": [
        {"bot": "brad_nomad", "combatLevel": 71, "health": 66, "totalHealth": 66, "host": true, "ready": true}
      ],
      "targets": []
    }
  ]
}
```

Times are in epoch milliseconds. `activity`, `script`, `zone` and `subZone` are left out while a bot has none.
`activities`, `zones` and `scripts` count the bots in each. `automation` marks a connected developer account that runs a
script, rather than a server bot. `minutes` is how long the bot has been at its activity, and `hourlyExperience` how fast
it has gained experience since then. Both are left out between activities, the second also during the first minute, and
`aim` while the bot has none. `wealth` is up to a minute old. The KDoc of `BotFleetSnapshot` describes every field.

`server` is what the [overview](#the-overview) shows. `botTarget` is 0 while the server logs no bots in. The lists in
`load` have one number for each measurement of the last hour, `seconds` apart and with the oldest first, and `time` is
when the last one was made: the busy cores, the memory in MiB, and the milliseconds that ticks took on average and at
most. Those two are `null` where no tick ended. `container` is `false` when `memory` is only the Java heap. The KDoc of
`ServerSnapshot` and `ServerLoad` describes every field.

`bosses` has the `kills` of each boss by all bots together, offline ones included, how many `bots` have killed it, and the
five `best` of them.

`bossGroups` has the bots that are after a boss now. Its `phase` is `FIGHTING`, `TRAVELLING`, `RECRUITING` or `PREPARING`,
and `size` and `until` are left out without a party. A member has a `target` while it attacks something, and `targets` are the
bosses under attack with their `health` and `totalHealth`. The KDoc of `BossGroupSnapshot` describes every field.

`news` holds the last 50 things that happened to server bots and at least the last 10 of each kind, with the oldest
first. Every answer repeats them, so leave out the numbers you have seen. Numbers only go up, also after a restart of
the server. The other fields depend on the `kind`:

| Kind | Fields |
| --- | --- |
| `LEVEL` | `skill`, the new `level`, and how many levels it `gained` at once |
| `DEATH` | `killer`, and whether it died `byPlayer`, which may be a bot as well. A death without a killer is not reported |
| `KILL` | `victim`, a player or bot. Kills of ordinary monsters are not reported |
| `BOSS` | `boss`, its name, and how many `kills` of it the bot has by now |
| `DROP` | `item` with its `name` and `amount`, for the drops that bots themselves count as rare |

Nothing is recorded about players, except that they killed a bot or were killed by one.

### One bot

`GET /api/bots/{username}` answers with everything the dashboard knows about one bot. Its parts are:

| Property | What it holds |
| --- | --- |
| `tick`, `time` | When it was true |
| `bot` | The bot's row in the fleet |
| `doing` | Its `activity`, its `scripts` from the top of the stack, and its `production` lines |
| `wants` | What it is trying to get: `explicit`, `temporary`, `activity`, `toolUpgrades` and `supplies` |
| `goals` | Its `ambition` and its `aim` |
| `items` | Its `inventory`, `equipment` and `bank` with their values, and its `wealth`. `offers` is what its Grand Exchange offers hold, which is part of the `wealth`, and is left out when they hold nothing |
| `stats` | Its `skills`, hitpoints, prayer, energy and poison |
| `mind` | The scores of its `emotions`, and what it remembers: its `diary`, `outlook`, `people`, `monsters`, `places`, `self` and `hours`, and all of it again as the lines of the developer item in `memory` |
| `pk` | For a bot that hunts players, its `purpose`, `styles` and `build`, and its `skill`: the `kind`, the `level` from 0 to 1, the `fights` and the `areas` with a `level` each |
| `recent` | Its decision `log`, the `chat` it sent and its notable `acquisitions`, each with the oldest first |

A bot that is offline has `savedAt`, the time it logged out, which is also its `time`. Its `tick` is 0, and `wants`, `recent`
and the `emotions` are empty.

The KDoc of `BotDetailSnapshot` shows the whole JSON, and that of the classes beside it describes every field. A field
without a value is left out, as in the fleet. A script has a `status` and a `started` time but not its saved state,
because asking a script for that can change what the bot does. Chat that a bot receives is not recorded.

The lines of the `log` have an `id` that goes up by one with every line, so a reader can tell new lines from the ones it
has, and knows when it missed some. It starts again at 1 when the bot logs in.

In `mind`, at most 32 sessions, 20 people, 20 kinds of monsters, 20 bosses and 12 places are sent, and `peopleKnown`,
`monstersKnown`, `bossesKnown` (in `self`) and `placesKnown` tell how many there are. `playedSinceMillis` of a person is in the bot's time online, unlike every other
time.

### The Grand Exchange

The four routes under `/api/exchange` answer 503 like the others when the game does not answer, and when 32 requests
about the economy and the exchange are already waiting. Each has `time`, `hours` (24 or 168), `enabled`, which says if
new offers can be placed, and `since`, from when on in that time the records are complete. While there is no exchange, or
nothing was ever on it, `enabled` is `false` or the lists are empty, and no route is an error. Money and quantities can
pass 2,147,483,647, so read them as whole numbers of up to 53 bits. Times are in epoch milliseconds and a property
without a value is left out.

**How old an answer is.** The exchange is copied at most once in 10 ticks (6 seconds) and the copy is shared, so all
numbers of one answer belong to one tick, which `time` tells. The bot route copies the offers of its bot each time.

**How far back it goes.** To keep its memory at about 100 MB, the server holds the newest 450,000 fills, how the newest
500,000 offers of bots ended, and of each bot its last 100 ended offers. At 5 fills a second that is about 25 hours, so
the numbers for 7 days then cover only the time from `since` on. `since` is also late while the records are young, and
after a gap: where two looks at the market are more than an hour apart, because the server or the dashboard was off,
`since` starts after it. No look is written while the exchange is off and empty, so such a time counts as a gap too. A
shorter break is not noticed, and what was traded in it is missing.

**Who is named.** Real players are never named. A trade between two real players is not recorded and counts nowhere. A
trade of a bot with a player counts, with the player's side left out. The offers of players show in the order book of
their item with their price and what is left to trade, and in the number of open offers. Coins and goods in offers,
fill rates, times to fill and buy limits are those of bots only.

**Trades.** Fills of the same two offers are one trade, at the time of the last fill. They are recorded once they are on
the disk, so a trade that a crash undoes never shows up. The exchange is recorded only while the dashboard is on. Fills,
finished offers and a look at the market every 10 minutes are kept for 7 days, in the files `exchange-fills-<day>.jsonl`,
`exchange-offers-<day>.jsonl` and `exchange-market-<day>.jsonl` of `data/dashboard/history`, with days in UTC.

A trade in `latest` has `time`, `id`, `name`, `quantity`, `price` (before tax), `value` (quantity times price), `tax`,
`seller` and `buyer` (left out for a player), `buyerCameLast` (the sell offer was there first and set the price), and
`sellerWaitedSeconds` and `buyerWaitedSeconds` for the sides that are bots.

#### `GET /api/exchange`

| Property | What it holds |
| --- | --- |
| `taxOn` | If the sales tax is on |
| `now` | `openOffers`, `buyOffers` and `sellOffers`, with those of players. `coinsHeld` and `goodsValue` (by the guide price) in the offers of bots, what waits to be collected included |
| `totals` | `all`, `exchange` and `hand` trades, each as `trades`, `quantity` and `value`. `tax` removed. `exchangeShare` of the trades, from 0 to 1. `endedOffers` and `filledOffers` of bots, the `filledShare` and `medianFillSeconds` |
| `before` | The same as `totals` for the 24 hours before. Left out unless the records reach back over all of them, and always for 7 days, since only 7 days are kept |
| `openBefore` | `openOffers`, `coinsHeld` and `goodsValue` at the start of the time. Left out while that is not known |
| `hourly` | For each hour with a trade, its `exchange` and `hand` amounts and the `tax` |
| `mostTraded` | Up to 20 items by value: `id`, `name`, `trades`, `quantity`, `value`, `lastPrice` |
| `wanted`, `offered` | Up to 20 items with buy offers and nothing for sale, and the other way round: `id`, `name`, `quantity`, `offers`, and the best `price` |
| `traders` | Up to 20 bots by value: `username`, `trades`, `bought`, `sold` (after tax), `value`, `profit` |
| `latest` | The last 40 trades on the exchange, the newest first |

The `value` of a trade on the exchange is what was paid. That of a trade by hand is its coins where coins are on one side
only, and otherwise the guide value of its larger side. `profit` is explained with the bot route.

#### `GET /api/exchange/items`

`items` with `id`, `name`, `bestBuy` (the highest price of a buy offer), `bestSell` (the lowest of a sell offer), `wanted`
and `offered` (quantities left), `trades`, `quantity` and `value` in the time, `lastPrice` of the last 7 days, the `guide`
price and what it was `before`, at the start of the time.

#### `GET /api/exchange/items/{id}`

| Property | What it holds |
| --- | --- |
| `id`, `name`, `tradeable`, `guide`, `buyLimit` | The unnoted item. `tradeable` is `false` for what cannot be on the exchange. `buyLimit` is left out without one |
| `bestBuy`, `bestSell`, `wanted`, `offered`, `buyOffers`, `sellOffers` | The order book as a whole, paused offers included |
| `lastPrice`, `lastTrade` | Of the last 7 days |
| `buyLevels`, `sellLevels` | Up to 200 prices of each side, the best first: `price`, `quantity` left, `offers` |
| `offers` | Up to 200 buy offers and then 200 sell offers, in the order in which they trade: `type` (`BUY` or `SELL`), `username`, `quantity`, `filled`, `price`, `placedAt`, `paused`. A player's has only `type`, `price` and `quantity`, which is what is left |
| `trades`, `quantity`, `value` | In the time |
| `buyers`, `sellers` | Up to 10 by value: `username` (left out for all players together), `trades`, `quantity`, `value` |
| `hourly` | For each hour with a trade: `buyerLast` and `sellerLast`, each the `quantity` and the average `price` |
| `latest` | The last 40 trades |

With `?side=BUY` or `?side=SELL` and `price`, `offers` holds only the offers of that side at that price, up to 200, with
the same rules for players. Everything else is as without them, and so it is when only one of the two is given or one
cannot be read.

The guide price over time and the volume by hand are in `GET /api/economy/items/{id}`.

#### `GET /api/exchange/bots/{username}`

Real players get the same 404 as names that nobody has.

| Property | What it holds |
| --- | --- |
| `used` | If the bot has an offer, or had one that ended or traded in the last 7 days |
| `taxOn` | If the sales tax is on |
| `offers` | Its slots, from 0: `slot`, `type`, `id`, `name`, `quantity`, `filled`, `price`, `guide`, `placedAt`, `state` (`OPEN`, `FINISHED` or `ABORTED`), `paused`, and `readyItems` and `readyCoins` to collect, and the `tax` |
| `finished` | Up to 100 offers that ended in the time, the newest first: `type`, `id`, `name`, `quantity`, `filled`, `price`, `coins`, `tax`, `placedAt`, `endedAt`, `reason` (`filled` or `aborted`) |
| `moreFinished` | If more offers ended in the time than `finished` lists |
| `earned`, `spent`, `tax`, `profit` | In the time. `earned` is after tax |
| `items` | For each item traded in the time: `id`, `name`, `bought`, `spent`, `sold`, `earned`, `resold` (how many of the sold ones have a recorded purchase), `profit` |
| `limits` | The buy limits that are used up: `id`, `name`, `limit`, `bought`, `resetsAt` |

`profit` adds up, over the sales in the time, the price after tax less the price paid for the same number of items. Each
sale uses the oldest recorded purchase of that item on the exchange that no earlier sale has used, and can use several.
A sale, or the part of it, for which no recorded purchase is left adds nothing, though it counts in `earned`.

The records do not know where an item came from, so the number is off in these cases:

* A purchase older than the records (7 days, or less when `since` says so) is forgotten. A later sale of those items
  takes the cost of a newer purchase instead, if there is one, and adds nothing otherwise.
* The same happens when a bot sells items that it had before, gathered, or got from a shop or a trade by hand: the sale
  takes the cost of a purchase on the exchange.
* Items that a bot bought and then used up or traded away by hand still count as unsold, so a later sale takes their
  cost.

As the oldest records go, the profit of the same time can change. `bought`, `spent`, `sold`, `earned` and `tax` count the
trades of the time alone.

### The icons

`GET /api/icons` answers with the version that belongs in the name of every item's icon, the items that look different
in larger stacks, and the image with the skills.

```json
{
  "version": "35129547",
  "stacks": {
    "995": [{"amount": 2, "item": 996}, {"amount": 10000, "item": 1004}]
  },
  "skills": {"file": "skills-d87719a5.png", "size": 25},
  "npcs": {"version": "5c1b7e02", "bosses": {"Giant Mole": 3340}}
}
```

A stack of 10,000 coins, which are item 995, therefore has the icon `1004-35129547.png`. The example leaves out the
other items and the steps between 2 and 10,000 coins. The version changes with the item definitions in the cache, and with the
way icons are drawn (`DRAWING` in `ItemIconRenderer`). An open page asks for the list again when it shows another view and
when an icon is gone, so it follows a server that was updated.

The skills are beside each other in the order of their ids, starting with Attack, each in a square of `size` pixels. The
version of that image is a checksum of its pixels. `skills` is left out if the cache has no such sprites.

The bosses are drawn from their 3D models as well. The Giant Mole has the picture `npc-3340-5c1b7e02.png` here. The Barrows
brothers are pink and see-through, because their models are.

### The map images

`GET /api/map` answers with the images that `renderDashboardMap` drew. The list is empty if it never ran.

```json
{
  "images": [
    {
      "file": "surface-0-1c291ca3.png",
      "band": "SURFACE",
      "plane": 0,
      "minX": 2048,
      "minY": 2304,
      "maxX": 3839,
      "maxY": 4095,
      "scale": 2
    }
  ]
}
```

There is one for each `plane` with any ground in each `band`: `SURFACE`, `SPECIAL` and `DUNGEONS`. The other numbers are
the first and last tiles on it and the pixels along the side of a tile. North is up, so tile `x, y` starts
`(x - minX) * scale` pixels from the left and `(maxY - y) * scale` from the top. What the cache leaves empty is
transparent, except on the ground floor of the surface: a region of 64 by 64 tiles with nothing in it is water there.
The bounds of the surface are made a square with such regions, as far as its band goes.

### The live stream

```js
const stream = new EventSource('/api/stream?watch=brad_nomad');
stream.addEventListener('fleet', event => showFleet(JSON.parse(event.data)));
stream.addEventListener('bot', event => showBot(JSON.parse(event.data)));
stream.addEventListener('offline', () => showOffline());
```

* A `fleet` event holds the same JSON as `GET /api/bots`. One is sent when the stream opens, then one every two ticks.
* With `?watch=<username>`, a `bot` event with the JSON of `GET /api/bots/{username}` comes just as often, only without
  the lines in `mind.memory`. With them, a bot with a full bank and a full memory would take more than the 64 KB after
  which a connection counts as busy. While no bot of that name is online, an `offline` event with
  `{"username": "<username>"}` comes in its place, so a page learns within two ticks that a bot logged out or came back.
* A bot is only read while somebody watches it or asks for it, and all streams that watch the same one share the work.
* A browser that is still receiving an event skips the ones that come meanwhile. The `bot` event is sent before the
  `fleet` event, so the larger one never crowds it out.
* A comment every 15 seconds keeps proxies from closing the stream. A lost stream reconnects after three seconds.
* The stream ends when its session does. At most eight streams can be open, and the next one gets status 503.
* `EventSource` reconnects after a lost stream, but gives up on a 401 or 503. Its `error` event has no status, so ask
  `GET /api/me` whether to sign in again.

The server only reads the bots while a stream is open or a request asks for them. Its own load is measured all the time.

# Map importer

Adds map squares of a newer Old School cache to the revision 377 cache. The server and the client read the result like
any other 377 cache, so the protocol stays as it is. It needs Python 3.8 or newer and nothing else.

The cache files are not in the repository, and neither is the result. Bring your own copy of the newer cache. The
importer was written for revision 243, whose map squares are not encrypted. Take a cache from before a holiday event:
number 2778 of OpenRS2 is from 1 December, and two weeks later Varrock is covered with snow and presents.

## Use

From the `luna` folder, with the server and the client stopped:

```bash
python -I data/tools/maps/import_maps.py --classic ../luna-cache/luna-cache.zip \
    --newer path/to/newer/cache --out ../luna-cache/luna-cache-maps.zip
./gradlew installCache -PcacheZip=../luna-cache/luna-cache-maps.zip
```

`luna-cache.zip` is the unchanged 377 cache, from the
[first release of the upstream client](https://github.com/luna-rs/luna-client/releases/tag/v1.0).

Then build or run `luna-client` with the same zip, given as an absolute path:

```bash
./gradlew run -PcacheZip=/absolute/path/to/luna-cache-maps.zip
```

Without `-PcacheZip` both sides use the published cache, which has the areas of the last published import. To undo it all,
install `luna-cache.zip` the same way. Always start from the original cache, not from a result of the importer.
`--only desert morytania` adds just those areas. It needs `--numbers` with another folder, because the server does not
start without the numbers of all areas.

## Add or change an area

Every area has files of its own, so that several people can each add one in a branch of their own and merge them without
conflicts. They share a name, `w<wave>_<name>`, such as `w1_102_canifis` for the story #102 of the first wave. Those of a
[dungeon](#dungeons) start with `d` instead. The files are read in the order of their names, all of `w` before all of `d`,
which gives the numbers in the cache, so a new area gets a higher wave than the published ones. Only the `.py` file is
needed.

| File | What it has |
|---|---|
| `data/tools/maps/areas/w1_102_canifis.py` | The squares, and what has to change on them |
| `data/tools/maps/areas/w1_102_canifis.npcs.txt` | NPCs, as in `npcs.txt` |
| `data/tools/maps/areas/w1_102_canifis.graphics.txt` | Graphics, as in `graphics.txt`, which all count as "late" |
| `data/tools/maps/areas/w1_102_canifis.animations.txt` | Player animations, as in `animations.txt` |
| `data/game/world/npc_spawns/w1_102_canifis.jsonc` | NPC spawns, a list as in `npc_spawns.jsonc` |
| `data/game/world/item_spawns/w1_102_canifis.json` | Item spawns |
| `data/game/def/npcs/npc_combat/w1_102_canifis.jsonc` | Fights of its NPCs |
| `data/game/def/npcs/drops/w1_102_canifis.jsonc` | Drops of its NPCs |
| `src/test/kotlin/api/bot/webwalk/areas/CanifisRoutes.kt` | An `AreaRoutes` object with the ways that bots walk into it |

The `.py` file has the names that it needs out of those in `areas/w0_base.py`, which holds the first areas:

```python
"""Canifis (#102)."""
from terrain import block

AREAS = {"canifis": block((54, 54), (54, 54))}
SCRIPTED = {12345}  # Only an example
```

What the files say is joined. The importer stops if two of them give one square to two areas, or one object two different
values, or one NPC two different lines. The same NPC line in two lists adds the NPC once. Each NPC line ends with two spaces, `#` and the NPC's name,
which `ImportedNpcsTest` compares with the cache.

Entries of the main data files that a replaced square breaks are changed or removed where they are. New ones go into the
files of the area. `npcs.txt`, `graphics.txt` and `animations.txt` stay as they are. `items.txt` is one list for all areas,
because saves hold the numbers of items, so agree on a new item with whoever merges the branches.

`sailing.py` lists the objects of Sailing, such as ledger tables and buoys. The squares of every area outside `w0_base.py`
come without them.

### Try an area

```bash
python -I data/tools/maps/trial.py
./gradlew installCache -PcacheZip=build/luna-cache-trial.zip
./gradlew test
python -I data/tools/maps/trial.py --restore
```

`trial.py` builds the areas of the checkout with everything that the newest version has. It writes the number files into
`data/game/world`, where the server and the tests read them, so the cache and those files always belong together. Put the
committed ones back before you commit, and stage files by name. The numbers are committed only together with a published
version. `--newer` takes a folder with the newer cache, which saves the download in another checkout.

The installed trial cache stays until you delete `data/game/cache`. After `--restore` the numbers no longer belong to it, so
build again before the next test run. Give the client the same zip with `./gradlew run -PcacheZip=...`. After another
change of the areas, run `trial.py` and `installCache` again.

`render.py` draws one floor of a rectangle from the 377 cache and from the trial cache side by side, or from any built
caches with `--cache`. A rectangle is a square, two squares or two tiles:

```bash
python -I data/tools/maps/render.py build/before-after.png 43,153
python -I data/tools/maps/render.py build/before-after.png 3072,3392,3135,3455 --plane 1
```

It needs `build/cache-inputs/classic.zip`, which the first `trial.py` downloads. For a square that was imported before, give
the published cache on the left: `--cache build/luna-cache-<revision>-<version>.zip build/luna-cache-trial.zip`, where
`release.py --check` builds the first one.

The report of the importer ends with the numbers that are used up and with what each area costs.

### Name an imported object or NPC

Their numbers change with the list of areas, so nothing but the number files may hold one.

* NPCs: `old_school_id` in the data files, and `ImportedNpcs.npc(9182)` in scripts and tests.
* Animations and graphics: `ImportedNpcs.animation(4847)` and `ImportedNpcs.graphic(2640)`.
* Objects: add the newer number to `SCRIPTED` in the file of the area, and use `ImportedObjects.number(36522)` in scripts
  and tests. `ImportedObjects.named` finds trees, rocks and stations by name without that. An object that is on no map
  square, because only a script places it, goes into `SPAWNED` instead.
* Items keep their numbers, see [Items](#items).

A test that uses a new number fails until the number files of a build with that area are there.

`ObstacleGenerationDriftTest` compares all doors with a snapshot, which says "imported" in place of an imported number. If
your area changes doors, delete `src/test/resources/api/bot/webwalk/obstacles.jsonc`, run the test with the trial cache and
check that only doors of your squares differ. Then put it back with `git checkout`. The snapshot belongs to the committed
door files, so it is made again and committed together with the numbers.

### Limits

| What | Limit |
|---|---|
| Object numbers | 32,767 |
| NPC numbers | 8,190 |
| Floors in `flo.dat` | 255 |
| Underlays among them | Numbers up to 174, in the slots that no square of the 377 map uses |
| Definitions | 2,000,000 bytes |
| Each of the two files of a square | 65,000 bytes |

The newer map has more floors than there are. `UNDERLAY_STAND_INS` in `definitions.py` names the underlay colours that have
no slot, each with the closest underlay that exists, and `OVERLAY_STAND_INS` the overlays that become one that looks alike.
They are by colour, so they do not depend on which areas are there. Another underlay without a slot stops the import, and so
does another overlay once the list has 255 floors. With all dungeons 251 are used. A new stand-in is shown to the owner
first, and it must not name a colour that a published area uses, which `release.py --check` shows.

## Publish

`release.py` does all of the above with one command and gives the result a version, see
[Publishing a new version](../../../docs/CACHE.md#publishing-a-new-version).

The same input gives the same zip, byte for byte, on Windows and on Linux. The number files belong to it: commit the ones
of the same run, because the numbers change whenever the areas do. With another cache the doors, gates and NPCs have other
numbers, and `ImportedObjectsTest` and `ImportedNpcsTest` fail.

## What it adds

The files in `areas` list the squares, by 64 tiles: Zul-Andra, Corsair Cove with the Myths' Guild, Prifddinas with Gwenith, the
east of Morytania, the south and east of the desert, the peninsula south of the Piscatoris Fishing Colony, and the lair
of Scurrius in the Varrock Sewers. Prifddinas is stored away from the surface on the newer map. It
is put on the surface, where that map has an empty lawn, so players walk in through its gates.

Below the city are the Iorwerth Dungeon and the Trahaearn mine, 6,400 tiles north of it like other dungeons. On the newer
map they lie where Luna has the dungeons of the Wilderness. To get from an Old School tile of the city or of these two to
the one in Luna, take 1,024 off its x and 2,752 off its y. Zalcano's prison, the lobby of the Gauntlet, the Sisterhood
Sanctuary below Slepe and the arena of the Nightmare keep their Old School tiles.

It also replaces Varrock and its surroundings with the newer city: the Grand Exchange, the rebuilt palace and museum with
its basement, and the corner east of Edgeville that Lucien's house moved to. Desks and clerks of the exchange stand there,
but nobody can trade with it yet.

## Options of the Grand Exchange

The clerks get "Exchange" and "History", and the booths in front of them "Exchange" and "Collect" (`KEPT_NPC_OPTIONS` and
`KEPT_OBJECT_OPTIONS`). Every banker, bank booth and bank chest of both maps gets "Collect" as its third option, where
that place is free (`add_collect` in `definitions.py`, which follows `Banking` of the server). No number changes by this.
`--without-exchange` leaves all of it out. `release.py` passes it for versions before 4.3.0.

## What changes on the way

* **Objects** that differ from the 377 ones get numbers after the last 377 one, because the client has 15 bits for them.
* **Varbits** of the newer game do not exist, so an object takes the shape a new player sees. `CHOSEN_SHAPES` overrides
  that. It and the other names in capitals below are in the files of the areas.
* **Doors** with new numbers get an open form, which is the closed one with the option "Close". `LEAVES` says which ones
  swing as a leaf of a double door, and `GATES` which ones as a gate. Both numbers go into
  `data/game/world/doors/imported_doors.json`, `imported_double_doors.json` and `imported_gates.json`. `OPEN_FORMS` names
  the open form of doors that also stand open on the newer map.
* **Stand-ins** in `STAND_INS` take over the number of a 377 object, with the newer look. Use them when a replaced square
  had a door or a machine that a script names, so that the script and its conditions keep working. The importer stops if
  that number is still used elsewhere on the map. `STAYS_CLASSIC` keeps the 377 object itself, for those that follow a
  varbit of Luna.
* **Turned models.** An object with a 377 number keeps the 377 model and stands as the newer map turns it. Where the
  newer model faces another way, `TURNED` adds quarter turns, or the object is used from the wrong side, as the chests of
  the Shade catacombs were.
* **Options** without a script are taken off: `SCENERY` lists objects that only stand there, and
  `LEFT_OUT_OBJECT_OPTIONS` single options. `LEFT_OUT_KINDS` leaves objects out altogether.
* **Gates and barriers** that a script handles are in `SCRIPTED`. Scripts name them by their newer number, which
  `data/game/world/imported_objects.json` turns into the one in the cache. The scripts are in
  `src/main/kotlin/game/game/obj/crossings`. A door in `SCRIPTED` gets no open form and stays out of the door files.
* **`LEFT_OUT`** has single objects that would shut a place off for good.
* **`SOLID`** names objects on the ground that block their tile, for a way that only a script leads across, such as the
  frayed rope bridge to the runite rock of the Fremennik Isles. The newer client never plans a path over them by itself.
* **`REPLACED`** puts another object in the place of a single one, or nothing. The portal to the clan hall in the Grand
  Exchange is a piece of the wall, so ordinary wall fills its gap, and what hung around it is gone.
* **The sea** is blocked. The newer map leaves it open for boats. Banks that are open on the 377 map too stay open.
* **City walls** of the areas in `WALLS_WITH_FLOOR` get the floor of their walkway on the ground as well. Otherwise the
  world map and the dashboard's map show black strips there.
* **Textures** past the client's 50, and the three that have another picture there, become the average colour of the
  texture. An object that shows another texture than its model gets a copy of the model with that texture.
* **Minimap icons** keep their picture where the 377 client has it. `CLOSEST_ICONS` picks one for the pictures that no
  377 object has. The importer lists the sprites of those that are left out, because Luna has nothing like them,
  such as poll booths and the starts of newer quests. Replaced squares keep the quest icons of the 377 map (`KEPT_ICONS`).
* **Coasts** in `COASTS` only keep that part of their square, and the rest of it is open water.
* **Replaced squares** keep the rectangles in `KEPT` as they are in the 377 cache.
* **Objects that move** lose the mark for shading them together with their neighbours. The client only does that for those
  that stand still, and the others would be black.
* **Animations** that move bones instead of vertex labels are left out, except those of NPCs and graphics, see below.
* **Models** with more than 4,096 faces are left out.
* **Definitions** have to fit into the 2,000,000 bytes that the client reads. The last line of the report but one says how
  many are used: 591,900 with the dungeons of Prifddinas and Slepe and their NPCs, and about 400 more with the Grand
  Exchange.

The way in and out of the lair of Scurrius has a script of its own, in
`src/main/kotlin/game/game/obj/entrances/ScurriusLair.kt`.

### Replacing a square of the 377 map

The scripts of the server know the old square by numbers and by tiles. After an import, look at each of these:

* Doors, ladders, trees, rocks and stations are found by name and option. Anything a script names by number needs an entry
  in `STAND_INS`, or its new name in the enum of the skill. A stand-in for a quest door keeps the quest's condition. Without
  one it becomes an ordinary door.
* Tiles in the code that are blocked now, or whose object moved: `KnownStairs`, `SpecialLadder`, `AgilityShortcut`, bank
  anchors in `Zone`, the `inside` of a `SubZone`, clue scrolls and the bot scripts of quests.
* Spawns in `npc_spawns.jsonc` and `item_spawns.json` that end up in a wall.
* Entries in the door files whose closed form was only in that square.
* `obstacles.jsonc` in the test resources. Compare it with the old one: only doors of the replaced squares may change.

## Dungeons

Squares below ground have a y of 64 and more, which is 4,096 tiles and up. A dungeon usually lies 6,400 tiles north of the
surface above it, and both maps have it at the same tiles. Squares from x 100 on (6,400 tiles) belong to private instances,
so the map has nothing there.

### Work on one

1. Make `areas/d<wave>_<issue>_<name>.py`, such as `d1_144_taverley.py`, with the squares in `AREAS` and the lists and data
   files of the same name beside it, as for [any area](#add-or-change-an-area). All of them are read behind everything of
   the surface: the objects and their open doors, the NPCs, graphics and animations of the dungeons get higher numbers, so
   the squares and lists of a new dungeon change no number of the surface. The other names, such as `LEFT_OUT_KINDS`,
   `CHOSEN_SHAPES` or `STAND_INS`, count for the whole map, so an entry for an object that stands on the surface too changes
   it there. Within the dungeons the order of the file names counts.
2. `python -I data/tools/maps/trial.py` builds the cache and its numbers, which takes one to two minutes.
3. `render.py` shows what changed. For a new square the left side is empty.
4. `./gradlew installCache -PcacheZip=build/luna-cache-trial.zip test --tests ...`, then `trial.py --restore`.

What to know about the ground:

* **Floors above 0.** Many caves have rooms or ledges on floors 1 to 3. `render.py --plane` draws them.
* **Rooms stored one floor up.** Where a tile of floor 1 has the bridge mark, players on floor 0 walk on what floor 1 holds,
  as in the Fremennik Slayer Dungeon (square 42,155). Objects there, such as ladders and shortcuts, are one plane up in the
  files and in tests (`NewerMap.isPlaced` with z 1). `render.py` draws them on floor 0.
* **Black ground.** The 377 squares have ground without a floor that is not blocked. Where new floor borders on a square or
  rectangle that stays old, check that nobody can walk out of the cave.
* **Same floor plan.** A square that only looks different stays as it is, unless it borders on a new one.
* **The Wilderness** below ground is a rectangle of its own in `WildernessLocatableController`, with the levels of the
  surface 6,400 tiles to the south.
* **Characters who log in** where the new ground has no way out are moved by `LoginRescue`, at most 5 steps. A room that
  moves or closes needs care for those that it does not catch.

### A way in on the surface

A dungeon whose entrance is missing brings a small rectangle of the surface and leaves the rest of the square alone.
`PARTS` in the file of the dungeon names the squares with their rectangles, as west, south, east and north within the square
(a tile modulo 64), both ends included:

```python
PARTS = {(48, 53): [(20, 30, 31, 41)]}
```

The ground and the objects inside come from the newer map, and the quest icons of the 377 map stay. Everything outside
stays as it is in the cache at that point, so this works for a square of the 377 map and for one that an area of the surface
imported, also where that area keeps the old ground with `KEPT`. An object belongs to its south west tile. `SCRIPTED`,
`REPLACED`, `LEFT_OUT` and the other lists apply inside, `WALLS_WITH_FLOOR` does not. A square of the file's `AREAS` needs
no part.

### Check a dungeon

`./gradlew checkDungeons` walks through every dungeon on the installed cache. A dungeon enters by one file of its own,
`src/test/kotlin/engine/dungeon/entries/<Name>.kt`, with an `object` of the same name, which the check finds by itself:

```kotlin
object TrahaearnMine : Dungeon("Trahaearn mine") {
    override val areas = listOf(Area.of(2240, 9664, 2303, 9727))
    override val waysIn = listOf(WayIn(Position(2245, 3295), Position(2278, 9702)))
    override val waysOut = listOf(Position(2277, 9703))
}
```

* `areas` holds the floor, on every level. Floor that leads out of them is an edge that is open.
* `waysIn` names the tile of the object that is used and the tile that a player arrives on, `waysOut` the tiles of the
  objects that lead out. Ladders, stairs and the entrances of `Entrance.kt` are followed as the server moves a player.
  A way that a script of its own offers inside of the dungeon is a `Passage`, a door that says that it is not open yet
  a `Shut`.
* `multiCombat` and `wilderness` hold the parts that are, and nothing for none.
* `allowed` lists what the check may find, each with its reason. Name the tiles, not a box around them. An exception
  that nothing needs fails.
* Name objects by their tile. Never write the number of an imported object.

The check floods the floor from every way in and fails on a way in that lands on a closed tile, a way out that cannot be
reached, floor without a floor texture, an NPC or item spawn off the floor, a tile named in the code that is not open, an
option without a script, a square without music, and multi combat or Wilderness that the entry does not say. Each finding
names its tile.

It takes a few minutes and is not part of the tests. Run it after a change of a map, a dungeon or its spawns, on the live cache:

```bash
./gradlew checkDungeons
```

For a new dungeon, run it on the trial cache and restore the number files afterwards:

```bash
python -I data/tools/maps/trial.py
./gradlew installCache -PcacheZip=build/luna-cache-trial.zip checkDungeons
python -I data/tools/maps/trial.py --restore
```

The trial cache stays installed until you delete `data/game/cache`.

### Walk through it in a client

Give the client the trial cache and turn all sound off, at the login screen and in the game.

* Go in by every way from the surface and out again.
* Visit every room. Walk along the edges of the floor: nobody gets onto black ground, through a wall or onto water or
  lava.
* Take every ladder, stair and passage in both directions.
* Use every object with an option: doors, gates, shortcuts, levers, rocks and altars. Each does something or says why not.
* Look at the floors above 0 and at rooms stored one floor up.
* Every NPC stands on the floor. Fight one of each new kind and pick up one drop of it.
* The minimap, the music, the multi combat icon and the Wilderness level are right.
* Log out and in again deep inside, die there, and teleport out.
* Take pictures at fixed tiles and lay them beside the pictures of `render.py`.

## NPCs

`npcs.txt` lists the newer NPCs to add, one line each:

```
9182 428 430 836  # Guard
```

The lists of the areas have the same lines. That is the newer number of the NPC and those of the animations that the server plays for it, here to attack, to block
and to die. The importer brings its models, its chat head, the animations it stands and walks with, and those of the line.
The head of the file explains the other words. The order gives the numbers after the last 377 NPC.

* The report names every NPC that cannot play one of its animations, or whose chat head is too large.
* An NPC takes the shape that a new player sees, unless `shape=` picks another one.
* `LEFT_OUT_OPTIONS` in the files of the areas has the options that Luna has nothing for, such as "Pet". They are taken off every NPC.
* `less=` takes a model off, such as the hats of the Christmas event in a cache from December.
* The new numbers go into `data/game/world/imported_npcs.json` and `imported_animations.json`. Everything else names an
  NPC by its Old School number: `old_school_id` in `npc_spawns.jsonc` and `npc_combat.jsonc`, `old_school_ids` in
  `drops.jsonc`, and `ImportedNpcs.npc(9182)` in scripts. The animations in such a fight are newer numbers too.
* Use the 377 NPC where the same one exists. Those are in `npc_spawns.jsonc` with a plain `id`.
* `ImportedNpcsTest` compares the list with the cache, and checks that nobody stands in a wall, on water or in somebody
  else.

An NPC whose fight does not exist yet loses its option "Attack" with `without=`, as Zalcano does. Without that option
nobody can hurt it, not even with a spell. It gets no entry in `npc_combat.jsonc` either.

The shops, talk lines and ferries of these NPCs are in `src/main/kotlin/game/game/npc/spawn`, in a folder for each area.

### Animations that move bones

The newest animations of the Old School game move bones, and every vertex of a model hangs on one or more of them. The 377
client only knows labels, one for every vertex, and turns and moves whole labels. `skeletal.py` makes the one into the
other: it gives the vertices that move nearly alike a label, and works out for each frame how the label has to be
stretched, turned and moved. Faces that fade keep doing so. An NPC gets this by itself when the animation that it stands
with moves bones. Sets of models that hang on the same bones, as the two forms of Vet'ion do, are fitted one by one, and
each needs animations of its own. NPCs with the same set share the fit, so the first one in the lists names all
animations.

The report says how far the vertices end up from their place. Scurrius is about 1,000 units long and is 5 off on average.
The steps of a 377 rig are counted in one byte, and a label takes four of them. That leaves room for 60 labels and 15 ways
to fade, or for fewer labels and up to 95 ways.

## Graphics

`graphics.txt` lists the newer graphics to add, such as projectiles and what is shown on an NPC, one number each. Only
append lines here too, with the word "late", which keeps the numbers of the player animations. Their new numbers go into `data/game/world/imported_graphics.json`, and scripts name them by the
Old School number with `ImportedNpcs.graphic(2640)`.

The client joins a graphic with the character that shows it, and draws at most 8,192 faces as one model.

## The grave of a player

The newer game marks a death with an NPC. The importer makes an object out of its model, size, name and options
(`GRAVE_NPC` in `import_maps.py`), because an object can be shown to its owner alone. It blocks nothing. Its number goes
into `data/game/world/imported_grave.json`. A server whose cache lacks it marks graves with a 377 wooden cross.
`--without-grave` leaves it out, and `release.py` passes it for versions before 4.1.0.

## Sounds

`sounds.txt` lists the newer sounds to add, one number each. Both games store a sound as the same instructions for a
synthesizer, so it is copied as it is and keeps its Old School number. `Sound.kt` names it by that number. The client
has room for the numbers below 5000. The importer stops on a sound that the client could not read.

## Items

`items.txt` lists the newer items to add that players can own, one number each. They get the numbers right behind the last
377 item, 7956 and on, in the order of the list. Saves of players hold these numbers, so only append lines, and raise
`ItemDefinition.SIZE` with every line. The note of an item is a newer item too, so list it right behind the item if players
are to have it. Its number is one higher than that of the item in most cases. Cache versions before 2.1.0 do not have them, and the server keeps their drops and
recipes switched off then.

What an item does is up to the server: `items.jsonc`, the files in `data/game/def/equipment`, and scripts. The options of an
item that players own come from the newer cache, so the server needs an answer for each of them. Weapons that hold
charges have "Check" and "Uncharge" from version 4.0.1 on, and `data/game/def/equipment/charged_weapons.jsonc` names
their slots, which a test asks of every imported item with either option. `--without-charge-options` leaves both out,
and `release.py` passes it for versions before 4.0.1. The items that animations put into a hand have no options.

`RESTYLED_ITEMS` in `import_maps.py` names the 377 items that get the models and colours of the newer game. The newer
animations of crossbows need them, because they hold the 377 crossbow on its side. Name, options, value and number stay.
`--without-new-looks` leaves it out, and `release.py` passes it for versions before 15.0.0. It also leaves out the mark
that makes the client draw a dialogue again when the model of a newer item arrives late.

## Animations of players

`animations.txt` lists the newer animations that players play, such as those of a spell, one number each. Only append
lines here too. Their new numbers go into `data/game/world/imported_animations.json` with those of the NPCs, and scripts
name them by the Old School number with `ImportedNpcs.animation(4847)`. `weapon_animations.jsonc` does the same with
`old_school_` in front of a key, such as `"old_school_attack": 4230`.

* An animation that puts something into a hand of the player brings that item along, behind the 377 ones. The server
  leaves those out (`ItemDefinition.SIZE`), so nobody can own one.
* Animations that move bones do not work for players.
* A client whose cache lacks the animation loses the connection when it sees a player play it. Everybody needs the new
  client before a server with an animation that can be seen anywhere goes live.

## Bots

Bots plan their trips on a graph that the server makes from the map at every start. A new area is part of it once
something in it is named:

* Lanes of `AreaCrossing` become ways for bots by themselves. Other scripted ways in need an entry in
  `src/main/kotlin/api/api/bot/webwalk/generate/AreaPassageSpec.kt`.
* A `Zone` or `SubZone` gives the area a place to go to. Banks have to be listed in the `bankAnchors` of a zone.
* A port of the charter ships needs an entry in `CharterPort.kt` (`src/main/kotlin/game/game/content/charterShips`) and
  both of Trader Stan's crew in `npc_spawns.jsonc`. Bots then sail to it and from it.
* Corridors of more than 25 tiles without a waypoint need one in `data/game/bots/webwalk/waypoints_manual.json`.
* `./gradlew checkAreaRoutes` walks from the 377 map into every area and out again. It is not part of the tests, so run it after a change of a map. A new area gets an `AreaRoutes` object.
* Trees, rocks, stalls, ranges, anvils and spinning wheels work by their name and option, see `ImportedObjects.named`. A
  tree or rock with a new name needs that name in `TreeStump.kt` or `Ore.kt`.
* A place to work at needs a `SubZone` and an entry in its factory in
  `src/main/kotlin/engine/engine/bot/coordinator/skill`, or in `ProductionZones.kt` for stations.
* `AreaStrength.kt` says how strong a bot has to be to go to an area on its own, for work and for shops. Set the level by
  the monsters that attack on sight there and on the way.

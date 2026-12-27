"""Which squares of the newer map are added, by their x and y in squares of 64 tiles."""
from terrain import OPEN_SEA


def block(xs, ys):
    return {(x, y): (x, y) for x in range(xs[0], xs[1] + 1) for y in range(ys[0], ys[1] + 1)}


def sea(*squares):
    """Open water where the newer map has islands that are not wanted."""
    return {square: OPEN_SEA for square in squares}


AREAS = {
    # Zul-Andra and Zulrah's shrine. The coast north of it is in the 377 map.
    "zulandra": {**block((33, 35), (47, 47)), **sea((33, 46), (34, 46), (35, 46), (36, 46))},
    # Corsair Cove, its resource area and the Myths' Guild.
    "feldip": {**block((38, 41), (43, 45)), **block((37, 37), (43, 46)), (42, 45): (42, 45)},
    # The surface has an empty lawn where Prifddinas is. The city lies elsewhere on the newer map in the same layout, so
    # it is put in the place of the lawn, and the gates lead into it.
    "tirannwn": {**block((33, 33), (51, 53)), **block((34, 35), (53, 53)), **sea((33, 54), (34, 54)),
                 (35, 54): (35, 54), (34, 51): (50, 94), (35, 51): (51, 94), (34, 52): (50, 95), (35, 52): (51, 95)},
    # Meiyerditch, Darkmeyer, Ver Sinhaza and Slepe.
    "morytania": {(55, 52): (55, 52), **block((56, 58), (49, 53)), **block((59, 59), (50, 53)), **sea((59, 49))},
    # Menaphos, Unkah, the Necropolis with the Tombs of Amascut, and the east coast.
    "desert": {**block((49, 49), (41, 44)), **block((48, 48), (42, 44)), **block((50, 54), (41, 42)),
               (50, 43): (50, 43), **block((52, 54), (43, 43)), **block((53, 54), (44, 44)), **block((54, 54), (45, 47)),
               **block((55, 55), (44, 48))},
    # The peninsula south of the Piscatoris Fishing Colony with its west coast, and the sea between it and Gwenith. The
    # 377 map has the east of the peninsula, but nobody can walk on it.
    "piscatoris": {**block((36, 37), (55, 56)), **block((35, 35), (55, 57)), **sea(*block((33, 34), (55, 58)))},
    # The end of the Varrock Sewers, with the lair of Scurrius behind the broken bars.
    "scurrius": {(51, 154): (51, 154)},
    # Varrock with the Grand Exchange, the house west of it that Lucien moved to, and the basement of the museum. The
    # cache has to be from before an event, because Varrock is covered with snow in December.
    "varrock": {**block((49, 51), (52, 54)), (48, 54): (48, 54), (27, 77): (27, 77)},
    # The Iorwerth Dungeon and the Trahaearn mine, as far below the city as other dungeons are below the surface. Where the
    # newer map has them, Luna has the dungeons of the Wilderness.
    "prifddinas_dungeons": {(33, 150): (49, 193), (34, 150): (50, 193), (33, 151): (49, 194), (34, 151): (50, 194),
                            (35, 151): (51, 194)},
    # Zalcano's prison and the lobby of the Gauntlet, which stand on their own.
    "prifddinas_portals": block((47, 47), (94, 95)),
    # The Sisterhood Sanctuary below Slepe, and the arena of the Nightmare with the scenery around it.
    "slepe_sanctuary": {**block((58, 60), (151, 153)), **block((59, 61), (155, 155)), (60, 154): (60, 154)},
}

# Squares of which only the coast is wanted: rectangles that stay, by their corner tiles from 0 to 63, as west, south,
# east and north. Everything else in them becomes open water.
COASTS = {
    (35, 54): [(47, 0, 63, 63)],  # The mountains north of Gwenith, without the islands for boats
    (49, 41): [(58, 44, 63, 63)],  # The south western tip of Menaphos
    (35, 55): [(26, 3, 63, 63), (47, 0, 63, 2)],  # The west coast of Piscatoris, without the islet south of it
    (35, 56): [(19, 0, 63, 63)],
    (35, 57): [(46, 0, 63, 13)],
}

# Parts of replaced squares that stay as they are in the 377 cache, in the form of COASTS.
KEPT = {
    (36, 56): [(23, 52, 63, 63)],  # The mine and the ferry of the Piscatoris Fishing Colony, whose rocks can be mined
    (37, 55): [(13, 0, 63, 28), (38, 29, 63, 63)],  # The shore north of the Tree Gnome Stronghold
    (48, 54): [(0, 0, 43, 63), (44, 0, 63, 11), (44, 36, 63, 63)],  # Edgeville and the river, without Lucien's house
}

# Minimap icons, by the number of their sprite in the newer cache, that no object of the 377 cache has under the same
# number. The value is the `mapfunction` picture of the 377 client that is the same or comes closest. Icons for things
# that Luna does not have stay out: starts of newer quests (1454, which is picture 6), poll booths, raids, singing
# bowls, sand pits, dyes, dairy cows, Death's Domain, Forestry and the docks for boats.
CLOSEST_ICONS = {
    1505: 64,  # House portal
    1511: 63,  # Hunter area
    1515: 67,  # Estate agent
    1516: 68,  # Sawmill
    1518: 49,  # Agility shortcut, shown as agility training
    1534: 12,  # Dungeon that the newer map links to, shown as a dungeon
}

# Minimap icons, by their 377 picture, that replaced squares keep from the 377 map: the starts of quests. The newer map
# marks quests that Luna does not have in the same way.
KEPT_ICONS = {6}

# For objects whose shape depends on a varbit: which one of its shapes to use instead of the first. Most are the ways
# through Meiyerditch as they are once somebody has opened them, because Luna lacks the quest that does.
CHOSEN_SHAPES = {
    18116: 2,  # The mended ladder
    18122: 1, 18124: 1,  # The hole in the city wall, from above and from below
    18083: 2, 18084: 2,  # The table that hides a tunnel, moved aside
    18128: 1, 18129: 2, 18130: 2,  # Loose walls that are pushed over and bridge a gap
    18131: 1, 18132: 2, 18133: 2,
    18134: 1, 18135: 2, 18136: 2,
    39312: 12,  # Castle Gates of Darkmeyer with an option to enter
    57722: 8,  # Energy Barrier south of Port Phasmatys without a toll
    44595: 11,  # Rubble before the Necropolis with an option to climb over
    29710: 1,  # Pool of Nightmares while the Nightmare can be reached
    37340: 1,  # Way into the Gauntlet with the corrupted one as well
}

# Objects that are larger than the shape they take, by the number of the shape, with their width and length.
SIZES = {
    57723: (1, 2),  # Energy Barrier south of Port Phasmatys
}

# Objects that are left out, by their newer number, x, y and plane, because they shut a place off for good.
LEFT_OUT = {
    # One barricade of Meiyerditch for each of two blocks that have no other way in.
    (17644, 3604, 3292, 0), (17644, 3637, 3322, 0),
}

# Single objects that another one takes the place of, by their newer number, x, y and plane, with the newer number of the
# other one. None leaves the place empty. Those that go keep their definition, so the numbers of all others stay the same.
REPLACED = {
    # The clan hall portal of the Grand Exchange is a piece of the wall with a frame, so the wall has a gap without it. The
    # gap has unseen walls, and so do the braziers and the sword and shield, which hang in front of it.
    **{(20980, 3186, y, 0): 23795 for y in range(3471, 3474)},
    **{(20980, 3186, y, 1): 23777 for y in range(3471, 3474)},
    (38848, 3185, 3471, 0): None, (38848, 3185, 3473, 0): None,
    (41725, 3185, 3471, 0): None, (41726, 3185, 3473, 0): None, (41727, 3185, 3472, 0): None,
}

# Options for objects that have none on the newer map, by the number of the option there. Without one the client does not
# let a player click them. None takes one off.
OPTIONS = {
    26262: {30: b"Talk-to", 31: None},  # Spirit tree, whose first option belongs to a quest
    2402: {30: None, 31: b"Search"},  # Bookcase of the Shield of Arrav, whose script answers the second option
    44049: {30: b"Open"},  # Gates of Menaphos
    29706: {31: None},  # Pool of Nightmares, whose second option watches a fight
    14203: {30: b"Climb-through", 31: None, 32: b"Peek"},  # Bars of Scurrius' lair, which has no private one
}

# Areas whose city walls get the floor of their walkway on the ground as well. The newer map has none there, which the
# world map and the dashboard's map show as black strips. In the game the walls are black on top while roofs are hidden, as
# in Old School, because the objects inside of them are.
WALLS_WITH_FLOOR = {"varrock"}

# Newer objects that take over the number of a 377 one, because the scripts of the server name it. That number then has
# the newer look, so nothing else on the map may use it. The scripts need no change, and the doors keep their conditions.
# Scripts go by the place of an option in the menu, so compare those too. OPTIONS moves one.
STAND_INS = {
    2032: 2032,  # Door of Guidor's bedroom
    2050: 2050, 2051: 2051,  # Gate to the south east of Varrock
    2398: 2398, 2399: 2399,  # Doors of the Phoenix Gang's weapon store and of the Black Arm Gang
    24958: 2712,  # Door of the Cooks' Guild
    2586: 2715, 2607: 2719,  # Hopper of the Cooks' Guild and its controls
    11696: 10094,  # Dairy churn of the Cooks' Guild
    2402: 2402,  # Bookcase with the book about the Shield of Arrav
    17424: 2843,  # Drain of the palace kitchen
    2619: 2619, 2620: 2620,  # Barrels and crates of the lumber yard
    2618: 2618,  # Broken fence of the lumber yard
    16518: 9300,  # Fence south of Varrock that can be jumped over
    16533: 9315,  # Stepping stone west of the Champions' Guild
    16529: 9311, 16530: 9312,  # Tunnel under the wall of the Grand Exchange
}

# Newer objects for which the 377 one stands on the map as it is, because its shape follows a varbit that Luna sets.
STAYS_CLASSIC = {
    34816: 2455,  # Ruins of the earth altar, which open for a tiara
    14960: 1781,  # Flour bin of the Cooks' Guild, which fills
}

# Objects without a place in Luna, by their newer number: clans, treasure trail caches and loot chests.
LEFT_OUT_KINDS = {
    41724, 41728, 41730, 43470, 46323,
    28970, 28981, 28983, 28985, 28986, 29055, 34736, 34737,
}

# Objects that only stand there, by their newer number. They come without options, because nothing in Luna answers them.
SCENERY = {
    532, 11788,  # Doors that do not open
    26797, 26801,  # Poll booths
    23625, 23628,  # Bushes whose berries lie on the ground beside them
    5094, 23055, 23636, 50116, 26462,  # Combat scroll, broken cart, plaque, census and barrel of staves
    2149, 7142, 16168, 23057, 40308, 62412,  # Ways to places and quests that Luna lacks
    29708, 37949, 36060, 36075, 36076,  # Scoreboards of the Nightmare and the Gauntlet, and recipes for it
    36195, 36196,  # Furnace and altar that the fight with Zalcano needs
    36604,  # Crystal outcrop of the Iorwerth Dungeon
    14412, 14413, 14414, 14832, 14833, 14834, 14835, 14836, 14841,  # Rooftop agility course
    # Varrock Museum
    24390, 24391, 24392, 24452, 24534, 24535, 24556, 24557, 24558, 24559,
    *range(24539, 24552), *range(24590, 24604), *range(24605, 24619), *range(24620, 24664),
}

# Options of objects for something that Luna does not have.
LEFT_OUT_OBJECT_OPTIONS = {"Collect", "Exchange"}

# The open form of closed doors, for those that also stand open on the newer map. The others get one made for them.
OPEN_FORMS = {11773: 11772, 11775: 11774, 11780: 11778}

# The side of each leaf of a closed gate, whose two leaves swing as one around the left one.
GATES = {
    15510: "LEFT", 15512: "RIGHT", 15514: "LEFT", 15516: "RIGHT",  # Wheat and sheep fields of Varrock
}

# The side that the hinge is on, for closed doors that swing as a leaf of a double door. Others are single doors.
LEAVES = {
    11766: "LEFT", 11767: "RIGHT",  # Fences around Varrock
    24560: "LEFT", 24561: "RIGHT", 24567: "LEFT", 24565: "RIGHT",  # Varrock Museum and its dig
    33155: "LEFT", 33156: "RIGHT",  # Vegetable garden south east of Varrock
    37938: "LEFT", 37937: "RIGHT",  # Crombwick Manor in Slepe
    39251: "LEFT", 39253: "RIGHT",  # Darkmeyer
    39507: "LEFT",  # Slepe, a mirrored door without a second leaf
}

# Newer objects that the scripts of the server name. Their 377 numbers are written to imported_objects.json.
SCRIPTED = {
    36522, 36523,  # City Gate of Prifddinas
    29613, 39313,  # Castle Gates of Darkmeyer
    39170,  # Cracked wall between Darkmeyer and Meiyerditch
    39172, 39173,  # Wall between Meiyerditch and the city wall
    44049, 44037, 44039,  # Gates of Menaphos and the unseen wall behind them
    44003,  # Rubble on the way to the Necropolis
    43989, 43990,  # Stepping stones of the Necropolis
    31757,  # Rocks between Corsair Cove and the Feldip Hills
    31758, 31759,  # Rocks between the resource area of Corsair Cove and the Feldip Hills
    31756, 34948, 34949,  # Gangplanks of Corsair Cove and Prifddinas
    41326,  # Shantay pass at Unkah
    31616,  # Magical Barrier of the Myths' Guild
    57723,  # Energy Barrier south of Port Phasmatys
    10060, 10061,  # Booths of the Grand Exchange, with a banker and with a clerk
    26262,  # Spirit tree of the Grand Exchange
    20885,  # Crate of rotten tomatoes beside the stocks of Varrock
    36556, 36215,  # Cave entrance and steps of the Trahaearn mine
    36690, 36691,  # Cave and steps of the Iorwerth Dungeon
    36692, 36693, 36694, 36695,  # Tight gaps of the Iorwerth Dungeon
    36198, 36197, 36201,  # Platforms between Prifddinas and Zalcano's prison, and the barrier before her
    36081, 36082, 36084,  # Portal to the lobby of the Gauntlet, the platform back and the way into the Gauntlet
    29706, 37730,  # Pool of Nightmares and the energy barriers of the arena
    32641, 32643,  # Trapdoors of Slepe
    24428,  # Stairs down to the basement of the Varrock Museum
    # Meiyerditch
    17955, 17961, 17958, 17959, 17960,  # Boat and the rocks beside it
    18034, 18036, 18037, 18038,  # Hole in the city wall and the rubble under it
    18070, 18071, 18072, 18073, 18089, 18090, 18093, 18094, 18097, 18098, 18109, 18110, 18111, 18112, 18113, 18114,
    18117, 18118,  # Floorboards
    18076, 18077, 18081, 18082, 18103, 18104,  # Walls that bridge a gap
    18078, 18088, 17980,  # Walls to crawl under and to push
    18061, 18085,  # Tunnel
    18086, 18087, 18095, 18096, 18105, 18106, 18107, 18108,  # Shelves
    18099, 18100,  # Washing line
}

# Options of newer NPCs that belong to something Luna does not have. The NPCs come without them.
LEFT_OUT_OPTIONS = {
    "Collect", "Exchange", "History", "Sets",  # Grand Exchange, and the store of the tool leprechaun
    "Relocate", "Redecorate", "Buy-plank",  # Construction
    "Catch", "Tease", "Fur Clothing",  # Hunter
    "Sing", "Enchant", "Repair",  # Crystal and Barrows equipment
    "Pay (north)", "Pay (south)", "Statistics", "Pet", "Join", "Charter", "Take-net", "Deposit-all",
}

# Options of newer items that belong to something Luna does not have, by the newer number of the item. They are the other
# places that the Varrock, Camelot and Watchtower teleport tablets lead to with an achievement diary.
LEFT_OUT_ITEM_OPTIONS = {
    8007: (b"Varrock", b"Grand Exchange", b"Toggle"),
    8010: (b"Camelot", b"Seers' Village", b"Toggle"),
    8012: (b"Watchtower", b"Yanille", b"Toggle"),
}

# Options of the lists of left out ones that the Grand Exchange has after all, by the newer number of who keeps them.
# Bankers, bank booths and bank chests get "Collect" from `add_collect` in definitions.py.
KEPT_OBJECT_OPTIONS = {10061: {"Exchange", "Collect"}}  # The booth in front of a clerk
KEPT_NPC_OPTIONS = {clerk: {"Exchange", "History"} for clerk in range(2148, 2152)}

"""Mor Ul Rek, the city of the TzHaar (#161)."""
from terrain import block


# The outer city of the 377 map, and the three new squares of the inner city. The Fight Caves and Fight Pits west of
# them stay as they are, because the server copies the cave for each fight and names the tiles of the pit.
AREAS = {"mor_ul_rek": block((38, 39), (79, 80))}

# The hot vent doors to the inner city.
SCRIPTED = {30266}

# The entrance of the Fight Cave, the passage back to the volcano and the lava forges keep their 377 numbers, which the
# scripts know.
STAND_INS = {11833: 9356, 11836: 9359, 11978: 9390}

# The poll booth, the hole for a construction site, the scoreboard of TzHaar-Ket-Rak's challenges and the shop counters,
# which nothing in Luna uses.
SCENERY = {26811, 16020, 41013, 30279, 30280}

"""The caves and ruins of the deep Wilderness (#115)."""
from terrain import block


AREAS = {
    "deep_wilderness_frozen_waste": block((46, 46), (60, 61)),
    "deep_wilderness_lava": block((48, 48), (59, 59)),
    "deep_wilderness_graveyard": block((50, 50), (57, 57)),
    "deep_wilderness_lava_dragons": block((50, 50), (59, 59)),
    "deep_wilderness_scorpions": block((50, 50), (61, 61)),
    "deep_wilderness_chaos_temple_east": block((51, 51), (58, 58)),
    "deep_wilderness_demonic_ruins": block((51, 51), (60, 60)),
}

# The agility course and the gates north and south of it stay the 377 ones, which the course scripts and the door files
# know by number. Only the tile of the agility dispenser, at 61, 32, comes from the newer map.
KEPT = {
    (46, 61): [(3, 0, 4, 0), (44, 12, 63, 31), (44, 32, 60, 32), (62, 32, 63, 32), (44, 33, 63, 63)],
    (50, 61): [(24, 0, 25, 0)],
}

# The stepping stone to the isle of the lava dragons, and the entrances of caves that are closed.
SCRIPTED = {
    14918,  # Stepping stone
    678, 47175,  # Caves
    47140,  # Cave entrance
    26762, 31556,  # Caverns
    46995,  # Crevice
}

# No look inside and no price at the entrances.
OPTIONS = {
    46995: {31: None, 32: None},
    47140: {31: None, 32: None},
    47175: {31: None},
}

SCENERY = {
    40388, 40390,  # Stairs down to closed caves, which the stair plugin would try to climb with an option
    53224,  # Agility dispenser
    28938, 28952,  # STASH units of treasure trails
}

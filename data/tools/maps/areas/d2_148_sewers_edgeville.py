"""The Varrock Sewers and the Edgeville Dungeon (#148), with the lairs of Obor and Bryophyta."""
from terrain import block

# The lair of Bryophyta. The other squares of the story keep the 377 map.
AREAS = {"bryophytas_lair": block((50, 50), (155, 155))}

PARTS = {
    # The lair of Obor, and its gate in the western wall of the hill giants.
    (48, 153): [(0, 0, 63, 27), (22, 40, 23, 41)],
    # The gate to the lair of Bryophyta beside the moss giants, with the passage behind it.
    (49, 154): [(35, 45, 41, 52), (34, 52, 42, 52), (33, 53, 43, 54), (32, 55, 44, 55), (33, 56, 43, 57)],
}

SCRIPTED = {
    29486, 29487,  # The gate to the lair of Obor
    29488, 29489,  # The gate inside of the lair of Obor
    29491,  # The rocks beside it
    32534,  # The gate to the lair of Bryophyta
    32535,  # The rock pile inside of the lair of Bryophyta
}

# The chests of the two bosses and the axe in the lair of Bryophyta, which have no use without their fights.
SCENERY = {56378, 56380, 32536}

# The count of the kills of Bryophyta.
LEFT_OUT_OBJECT_OPTIONS = {"Check-Count"}

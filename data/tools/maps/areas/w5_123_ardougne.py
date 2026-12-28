"""East Ardougne and the Tower of Life (#123)."""
from terrain import block


AREAS = {"ardougne": {**block((40, 41), (50, 51)), **block((41, 41), (52, 52))}}

# Only these places are new: the zoo with the house beside it, the house with the rooftop beams west of the market, the
# house north of the market with its path, the docks, and the Tower of Life with its path. The rest of the squares keeps
# the 377 map, with the doors, ladders, stalls and chests that scripts know.
KEPT = {
    (40, 50): [(0, 0, 63, 38), (0, 39, 42, 61), (43, 49, 63, 61), (0, 62, 30, 63)],
    (40, 51): [(0, 0, 30, 63), (31, 34, 63, 63)],
    (41, 50): [(0, 0, 63, 7), (37, 8, 63, 51), (0, 49, 36, 61), (37, 52, 39, 63), (16, 62, 36, 63)],
    (41, 51): [(16, 0, 39, 29), (40, 13, 63, 60), (23, 30, 39, 31), (32, 32, 39, 60), (0, 34, 5, 63), (6, 36, 18, 63), (19, 44, 31, 60), (19, 61, 22, 63), (54, 61, 63, 63)],
    (41, 52): [(0, 0, 22, 63), (54, 0, 63, 63), (23, 13, 53, 63)],
}

# The Tower of Life stands without its quest, and its roofs without the agility course.
SCENERY = {
    21908, 21909, 21910, 21911, 21912, 21913, 21914, 21915, 21916, 21917,  # Crates of building material
    21924,  # Plants
    21873, 21878, 21870, 21880,  # The machines that make the homunculus
    21921,  # The trapdoor to the basement
    28912,  # Steep roof
}

"""Goblin Village and the Black Knights' Fortress (#119)."""
from terrain import block


AREAS = {"goblin_village": block((46, 47), (54, 54))}

# Of the eastern square only the hidden camp south of the fortress and the tent on Ice Mountain are new. The rest stays,
# with the fortress and its doors, ladders, grill and hole, which scripts know by their 377 numbers.
KEPT = {(47, 54): [(0, 0, 23, 13), (44, 0, 63, 13), (0, 14, 63, 41), (0, 42, 3, 49), (11, 42, 63, 49), (0, 50, 63, 63)]}

SCENERY = {
    40887,  # Scrubfoot's cave, for a sled race of an event
    16559, 16560, 16561,  # Crates of the village
    28954,  # Inconspicuous rocks, for stash units
    24723, 15523, 24759, 24749,  # The drain pipe, trapdoor, door and wall of the tower of Grim Tales
    47570, 47571,  # The rocks up Ice Mountain, a shortcut to the Ruins of Camdozaal
}

"""Dorgesh Kaan, the city of the cave goblins, and the caves south of it (#163)."""
from terrain import block


# The caves south of the city, and the city on three floors.
AREAS = {"dorgesh_kaan": block((42, 42), (81, 83))}

# The door to the city in the mine of the cave goblins. The mine around it keeps the 377 map.
PARTS = {(51, 150): [(53, 0, 54, 1)]}

# The door in the mine takes over its own 377 number, because the 377 definition has no option.
STAND_INS = {6919: 6919, 6920: 6920}

SCRIPTED = {
    22945,  # The bone door of the city, towards the mine
    22656, 22657,  # The blocked tunnel, which is not open
    22666,  # The ladder top above the caves
}

# The agility course, the chests and the workshop have nothing behind their options yet.
SCENERY = {23052, 22552, 22557, 22564, 22569, 22572, 22664, 22667, 22681, 22697, 22730, 22735, 23042, 23043, 23045}

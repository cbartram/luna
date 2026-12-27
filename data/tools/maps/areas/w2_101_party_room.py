"""The Party Room in Falador and Seers' Village (#101)."""
from terrain import block


AREAS = {"falador_party_room": block((47, 47), (52, 52)), "seers_village": block((42, 43), (54, 54))}

# What scripts name by number: the chest and the lever of the Party Room, the Mining Guild ladders, and the bookcase
# and walls of the Elemental Workshop.
STAND_INS = {26193: 2417, 26194: 2416, 30367: 2113, 26113: 3389, 26114: 3390, 26115: 3391}

# Coal trucks, which the mine also has on the 377 map.
STAYS_CLASSIC = {10836: 2114}

SCENERY = {
    14898, 14899, 14901, 14903, 14904, 14905, 14911, 14919, 14920, 14921, 14922, 14923, 14924, 14925, 14927,
    14928, 14929, 14930, 14931, 14932, 17049, 17050, 17051, 17052, 62418, 62419, 26119,  # Rooftop agility courses
    24286,  # A fire to warm yourself by
    39546,  # Death's Domain
    28972, 29002,  # Bushes to build on
    24098, 24099, 46240,  # Notice boards
    8720, 26813,  # Poll booths
    26017,  # Stairs down to a courtroom of a quest that Luna lacks
    26118,  # A ladder up to a roof
}

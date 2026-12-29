"""The jungle and the cave of Mos Le'Harmless (#182)."""
from terrain import block


# The island around the town in 57,46, with the newer sea around both, and the cave below it.
AREAS = {"mos_le_harmless": {**block((57, 59), (47, 47)), **block((58, 59), (46, 46)),
                             **block((56, 60), (48, 48)), **block((56, 60), (45, 45)), **block((56, 56), (46, 47)),
                             **block((60, 60), (46, 47)), (58, 146): (58, 146), (58, 147): (58, 147),
                             (59, 147): (59, 147)}}

# The eastern and northern edge of the town square, where the 377 map ends in blocked tiles, so that the town joins the
# jungle. The stepping stone over the estuary stands on the eastern edge.
PARTS = {(57, 46): [(62, 0, 63, 63), (0, 61, 63, 63)]}

# The cave entrance and its two exits, the two staircases and the stairs down to them, and both stepping stones.
SCRIPTED = {3650, 5553, 6702, 5269, 5270, 19042, 62410, 62411}

# Trouble Brewing, which nobody can enter: the doors of its waiting rooms, the deposit box beside them, and everything of
# the arena. The gangplank of the ship south of the town.
SCENERY = {
    15984,  # Waiting Room Door
    15985,  # Deposit Box
    15846, 15872,  # Red and blue flowers
    15896, 15898, 15899, 15901,  # Copper Ladders
    15928,  # Steam Pump
    15931,  # Log Store
    15934,  # Workbench
    15948, 15951, 15954,  # Jungle trees
    15970,  # Scrapey Tree
    15996,  # Portal
    16005,  # Stepping log
    17406, 17407,  # Gangplank
}

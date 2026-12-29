"""The Mining Guild (#150). The mine itself has the floor plan of the 377 map and stays."""
from terrain import block


# The new south of the guild and the square of its chamber.
AREAS = {"mining_guild": block((46, 47), (151, 151)) | block((47, 47), (152, 152))}

# The guild door, which scripts know by its 377 number.
STAND_INS = {30364: 2112}

# The entrances of the Motherlode Mine, which say that it is closed.
SCRIPTED = {26654, 30374}

# Amethyst has no item.
SCENERY = {11388, 11389}

# The dwarves of the guild shops sell nothing, and their mineral counter does not exist.
LEFT_OUT_OPTIONS = {"Toggle-minerals"}

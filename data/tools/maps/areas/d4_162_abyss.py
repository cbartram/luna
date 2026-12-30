"""The Abyssal Area, the nexus south of the Abyss, and the passage that leads there (#162)."""
from terrain import block


AREAS = {"abyssal_area": block((47, 47), (76, 76)),
         "abyssal_nexus": {**block((46, 46), (74, 75)), **block((47, 47), (74, 74)), **block((48, 48), (74, 75))}}

# The Abyss keeps its 377 square, so that its obstacles and rifts stay as they are. Only the tile of the passage to the
# nexus, at the south end of the outer ring, comes from the newer map.
PARTS = {(47, 75): [(31, 4, 31, 4)]}

# The passage to the nexus, which says that the way is not open yet.
SCRIPTED = {27054}

# What belongs to the fight against the Abyssal Sire.
SCENERY = {27027, 27057}

# The ring in the middle of the nexus, whose code is not open.
LEFT_OUT = {(29495, 3037, 4763, 0)}

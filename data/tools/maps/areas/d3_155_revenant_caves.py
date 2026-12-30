"""The Revenant Caves below the Wilderness (#155)."""
from terrain import block


AREAS = {"revenant_caves": block((49, 50), (157, 159))}

# The crevice at level 26 on the surface, with the rocks around it.
PARTS = {(47, 58): [(56, 24, 63, 36)]}

# The stairs out, the pillars over the chasms and the crevice. The caverns are in the lists of their surface areas.
SCRIPTED = {31558, 43868, 31561, 40386}

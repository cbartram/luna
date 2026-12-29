"""The Stronghold Slayer Cave below the Tree Gnome Stronghold (#145)."""
from terrain import block


AREAS = {"stronghold_slayer_cave": {**block((37, 37), (152, 152)), **block((38, 38), (152, 153))}}

# Brimstail's cave shares a square with this one and stays as it is, so only the ground of the new cave is taken. The
# square east of the cave holds the outer side of its east wall.
PARTS = {(37, 153): [(32, 0, 63, 15), (53, 16, 63, 63)], (39, 153): [(0, 0, 3, 63)]}

# The entrance on the surface, the two halves of the tunnel back up and the two mouths of the shortcut.
SCRIPTED = {26709, 27257, 27258, 30174, 30175}

"""The laboratories below Meiyerditch and Darkmeyer, and the Morytania spider cave beside them (#167)."""
from terrain import block


AREAS = {"meiyerditch_labs": {**block((55, 56), (152, 152)), (55, 153): (55, 153), (56, 151): (56, 151),
                              **block((56, 57), (153, 153)), (57, 154): (57, 154)}}

# The cave mouths of the spider cave and inside the laboratories, and the web tunnels that lead somewhere.
SCRIPTED = {42594, 42595, 43755, 43756, 43757, 43758, 43762, 43763, 54152, 54155, 54157}

# Furniture and remains that only stand there, and the web tunnel at the far end of the maze.
SCENERY = {18052, 32564, 32565, 32566, 32567, 32568, 32569, 32570, 32571, 32572, 38017, 38018, 38019, 38091, 43760,
           54159}

"""The Deep Wilderness Dungeon with the passage of fire giants along its north (#171)."""
from terrain import block


AREAS = {"deep_wilderness_dungeon": block((47, 47), (161, 161))}

# The three gates and the stairs stay the 377 ones, which the door files know as pairs of gates.
KEPT = {(47, 161): [(14, 7, 14, 8), (32, 3, 32, 4), (36, 37, 36, 38), (36, 20, 36, 20)]}

# The crevices between the stairs and the fire giants.
SCRIPTED = {19043}

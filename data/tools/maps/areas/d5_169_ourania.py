"""The Ourania Cave south west of Ardougne (#169)."""
from terrain import block


AREAS = {"ourania_cave": block((47, 47), (87, 87))}

# The ladder down on the surface, beside the Chaos altar.
PARTS = {(38, 50): [(16, 26, 25, 36)]}

# The ladder down, the ladder back up, the altar and the two cracks between the long path and the altar.
SCRIPTED = {29626, 29627, 29631, 29635, 29636}

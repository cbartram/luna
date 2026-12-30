"""The basement of the Slayer Tower (#158), with its monsters for a Slayer task."""
from terrain import block


# The basement, which lies on floor 3.
AREAS = {"slayer_tower_basement": block((53, 53), (155, 155))}

# The ladder near the entrance of the tower. The rest of the surface keeps the 377 map.
PARTS = {(53, 55): [(25, 15, 25, 15)]}

# The coffin and the chests of the basement, which a script uses.
SCRIPTED = {3577, 30185}

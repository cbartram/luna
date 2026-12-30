"""The lair of Elvarg below the Karamja volcano and Crandor (#173).

Only the northern square, 44,150, is replaced. The volcano dungeon below it has the same floor plan and stays as it is.
"""
from terrain import block

AREAS = {"karamja_volcano": block((44, 44), (150, 150))}

# The secret wall to Crandor at 2836,9600 and the rope up to Crandor at 2833,9657 keep their 377 objects.
KEPT = {(44, 150): [(20, 0, 20, 0), (17, 57, 17, 57)]}

# The wall of the lair that is climbed over, and the rocks that hold a pickaxe.
SCRIPTED = {25161, 15127}

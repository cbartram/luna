"""Crandor (#118)."""
from terrain import block


AREAS = {"crandor": block((44, 44), (50, 51))}

# The hole down to Elvarg's lair, which the entrance in the server knows by the number of the 377 rock opening.
STAND_INS = {25154: 2609}

# The two ends of the climb south of the hole.
SCRIPTED = {53234, 53236}

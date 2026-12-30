"""The Shade catacombs below Mort'ton (#166)."""
from terrain import block


AREAS = {"shade_catacombs": block((54, 54), (151, 151))}

# The chests of the newer map have a model that faces the other way than the 377 one, which they keep, so they are
# turned half around. Without that they are opened from the wall behind them.
TURNED = {number: 2 for number in range(4111, 4131)}

# The solid gold doors.
SCRIPTED = {41210}

# The gold chests, whose keys Luna lacks.
SCENERY = {41212, 41213, 41214, 41215, 41216}

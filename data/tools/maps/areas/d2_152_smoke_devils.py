"""The Smoke Devil Dungeon and the goblin maze below the Observatory, which moved one square to the south west (#152)."""
from terrain import block


AREAS = {"smoke_devils": {**block((36, 36), (146, 147)), **block((37, 37), (147, 147))}}

# The cave mouth south of Castle Wars stands on a square that is otherwise 377.
PARTS = {(37, 47): [(34, 46, 52, 60)]}

# The cave mouth and the three crevices.
SCRIPTED = {534, 535, 536, 30176}

# Luna has no smoke overlay to switch off and no private boss rooms to look into.
OPTIONS = {30176: {31: None}, 535: {31: None}}

# The keep gate of the maze, which QuestDoors names.
STAND_INS = {2199: 2199, 2200: 2200}

# The chests and the goblin stove of the Observatory Quest, which Luna lacks. The stove follows a varbit, so the number is
# that of the shape a new player sees. The crates of the maze keep their search, because a clue names one of their kind.
SCENERY = {25385, 25387, 25389, 25391, 25440}

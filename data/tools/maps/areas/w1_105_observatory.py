"""The Observatory south of Ardougne (#105)."""
from terrain import block


AREAS = {"observatory": block((38, 38), (49, 49))}

# Luna has nothing for these: the signpost, the orrery, the star charts, the telescope upstairs, the doors and the
# grapple rocks of the shortcut, the hiding place for clue items and the boards of clues and shooting stars. For those
# that follow a varbit, the number is that of the shape a new player sees. The dome is entered from the dungeon below.
# The canoe station is the one of the 377 cache, which no script handles.
SCENERY = {16024, 25397, 25401, 25438, 25526, 25527, 25578, 25579, 25580, 25581, 25582, 25583, 26634, 31848, 41230}

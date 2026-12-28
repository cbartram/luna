"""The Fishing Guild and Hemenster (#126)."""
from terrain import block


AREAS = {"fishing_guild": block((40, 40), (53, 53))}

# The sea where the newer map has the minnow platform stays, as Luna has no minnow fishing. So does the watch tower of
# Dwarf Cannon: its ladders have the numbers of ordinary ladders, which can not be taken over, and the newer map blocks
# the tiles of its timber defences without showing them.
# The ragged rectangles along the north edge keep the grass there, because the newer dirt runs on into paving that the
# 377 square north of this one does not have.
KEPT = {(40, 53): [(44, 44, 63, 57), (4, 45, 14, 54),
                   (0, 63, 17, 63), (0, 62, 15, 62), (1, 61, 12, 61), (3, 60, 9, 60), (5, 59, 7, 59)]}

# The row boat to the minnow platform, the Poll Booth, the Hunter crate and hole, and the fishing net to take.
SCENERY = {30376, 26815, 29010, 28977, 674}

# The door of the Fishing Guild keeps its number, which the script and the bots name.
STAND_INS = {20925: 2025}

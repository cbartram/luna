"""The Barbarian Outpost and the Baxtorian Falls (#106)."""
from terrain import block


AREAS = {"barbarian_outpost": block((39, 39), (54, 55))}

# The compound where Dwarf Cannon starts stays, because the quest names the tiles of its railings. So does the tile of
# the ladders of the agility course: their numbers are those of ordinary ladders, which can not be taken over.
KEPT = {(39, 54): [(52, 0, 63, 29)], (39, 55): [(36, 25, 36, 25)]}

# The rope swing, the pipe, the net, the log, the ledge and the way behind the waterfall keep their numbers, which the
# scripts and the bots name.
STAND_INS = {23131: 2282, 20210: 2287, 20211: 2284, 23144: 2294, 23547: 2302, 2010: 2010}

# The fence gates of the house of Almera and the farm beside it, and the doors of the long building in the outpost.
GATES = {1558: "LEFT", 1560: "RIGHT"}
LEAVES = {1551: "LEFT", 1549: "RIGHT"}

# Barbarian Assault and barbarian training are not part of Luna: the statues, the blackboard, the crates, the ladder
# to the waiting rooms, the poll booth, the bush to build on, and Otto's anvil, bed, pyre sites and
# whirlpool.
SCENERY = {11600, 20134, 20164, 20165, 20166, 20167, 20168, 20226, 25268, 25274, 25286, 25349, 26813, 28992}

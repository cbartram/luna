"""Lumbridge, its farms and the swamp (#103)."""
from terrain import block

AREAS = {"lumbridge": {**block((49, 49), (49, 49)), **block((50, 50), (49, 50)), **block((49, 50), (51, 51))}}

# The hopper of the mill and its controls, which the flour mill script names by their 377 numbers.
STAND_INS = {24961: 2714, 24964: 2718}

# The ruins of the water altar, which open for a tiara.
STAYS_CLASSIC = {34815: 2454}

# Treasure trail caches.
LEFT_OUT_KINDS = {28958, 28967, 34738}

# Objects that only stand there: the rowboat, the broken raft, the entrance to Death's domain, the poll booth, fishing
# nets, warning signs, signposts, the rusted anvil, the coops, the animal pen gates and the crates and shelves of the
# farm.
SCENERY = {
    30108, 17068, 17069, 17070, 38426, 8720, 674, 15566, 18493, 39620, 5571, 5572, 5573, 60760, 60763, 15765, 60785,
    15701, 15704,
}

LEFT_OUT_OBJECT_OPTIONS = {"Steal-cowbell"}

# The open form of closed doors that also stand open on the newer map.
OPEN_FORMS = {1535: 1536, 1540: 1541}

# The field gates and the gate of the chicken run, whose two leaves swing as one around the left one.
GATES = {1558: "LEFT", 1560: "RIGHT", 883: "LEFT", 23917: "RIGHT"}

# The large doors of the church and the mill.
LEAVES = {1521: "LEFT", 1524: "RIGHT"}

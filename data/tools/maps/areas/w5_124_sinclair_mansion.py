"""The Sinclair Mansion north of Seers' Village (#124)."""
from terrain import block


AREAS = {"sinclair_mansion": block((42, 42), (55, 55))}

# Murder Mystery names these by their 377 numbers: the compost heap, the beehive and the study window.
STAND_INS = {26120: 2650, 26121: 2651, 26110: 2666}

# The spiders' nest and the barrel of flour, whose 377 numbers also stand elsewhere.
SCRIPTED = {26109, 26122}

# The large doors of the mansion and the gates of its grounds.
LEAVES = {25748: "LEFT", 25750: "RIGHT", 26130: "LEFT", 26131: "RIGHT"}

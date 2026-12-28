"""The Rellekka Hunter area (#109)."""
from terrain import block


AREAS = {"rellekka_hunter": block((42, 42), (58, 59))}

# The steps between the peninsula and the upper level, which a script climbs.
SCRIPTED = {19690, 19691}

# Luna has no Hunter skill and nothing for Olaf's Quest or the eagle transport: the fire of Olaf, the
# windswept tree, the boulders, pits, logs, tunnels, holes and snow drifts of the hunters, and the way up to the eyrie
# with its handholds and cave. A pit follows a varbit, so its number is that of the shape a new player sees.
SCENERY = {14170, 18137, 19215, 19227, 19418, 19419, 19420, 19421, 19422, 19423, 19424, 19425, 19426, 19435, 19640,
           19641, 19762, 19846, 19847}

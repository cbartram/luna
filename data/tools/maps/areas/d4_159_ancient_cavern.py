"""The Ancient Cavern below the Baxtorian Falls (#159)."""
from terrain import block


# The cavern with the dragons, and the lower part with the river to the south of it.
AREAS = {"ancient_cavern": block((27, 27), (82, 83))}

# The whirlpool in the Baxtorian Falls, the aged logs that lead out by the river, the rough hewn steps to the dragon
# forge, its anvils, the mithril door, which Dragon Slayer II opens, and the barbarian skeletons to rummage.
SCRIPTED = {25274, 25216, 32211, 32212, 32215, 25341, 25362}

# The rocks of an elite diary, which Luna lacks.
SCENERY = {29034}

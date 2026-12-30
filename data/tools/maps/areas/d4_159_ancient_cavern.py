"""The Ancient Cavern below the Baxtorian Falls (#159)."""
from terrain import block


# The cavern with the dragons, and the lower part with the river to the south of it.
AREAS = {"ancient_cavern": block((27, 27), (82, 83))}

# The whirlpool in the Baxtorian Falls, the aged logs that lead out by the river, the rough hewn steps to the dragon
# forge, its anvils and the mithril door, which Dragon Slayer II opens.
SCRIPTED = {25274, 25216, 32211, 32212, 32215, 25341}

# The barbarian skeletons to rummage and the rocks of an elite diary, which Luna lacks.
SCENERY = {25362, 29034}

"""The mountain west of Trollheim, with the roof garden of the Troll Stronghold (#125)."""
from terrain import block


AREAS = {"west_trollheim": block((44, 44), (57, 57)), "troll_ladder": block((44, 44), (157, 157))}

# Of the stronghold below, only the tile of the ladder up to the roof is new. Everything else there stays.
KEPT = {(44, 157): [(0, 0, 14, 63), (16, 0, 63, 63), (15, 0, 15, 28), (15, 30, 15, 63)]}

# The climbing rocks and the herb patch of the roof, which the server knows by their 377 numbers. The patch shares the
# object of the one in Port Phasmatys.
STAYS_CLASSIC = {16521: 9303, 16522: 9304, 18816: 8153}

# The shortcut rocks up to the roof and the two ends of the ladder down into the stronghold.
SCRIPTED = {16464, 18833, 18834}

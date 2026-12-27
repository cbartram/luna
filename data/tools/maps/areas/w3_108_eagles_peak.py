"""Eagles' Peak, the woods south of it and the west of the Tree Gnome Stronghold (#108)."""
from terrain import block


AREAS = {"eagles_peak": {**block((36, 36), (53, 54)), (37, 53): (37, 53)}}

# The entrance of Brimstail's cave takes over the number of the hollowed rock, which his script names.
STAND_INS = {17209: 194}

# The stairs of the gnome houses and the climbing rocks of Eagles' Peak, which scripts name by their newer number.
SCRIPTED = {16675, 16677, 19849}

# Luna has nothing for these: the outcrop over the eyrie of the quest and the cave of the slayer dungeon.
SCENERY = {19790, 26709}

# The newer flax changes with a varbit and has the number of a nameless 377 object, so every plant is named here.
flax = [(2395, 3424), (2396, 3420), (2400, 3418), (2401, 3424), (2405, 3422), (2406, 3438), (2408, 3442), (2410, 3442),
        (2410, 3445), (2411, 3440), (2419, 3400), (2421, 3404), (2422, 3399), (2422, 3403), (2423, 3397), (2424, 3403),
        (2424, 3405), (2426, 3397), (2426, 3400), (2426, 3401), (2426, 3404), (2426, 3422), (2427, 3426), (2430, 3423)]
REPLACED = {(14909, x, y, 0): 14896 for x, y in flax}

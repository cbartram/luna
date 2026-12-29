"""The Asgarnian Ice Dungeon (#149), with the western cave and the upper area of the skeletal wyverns."""
from terrain import block


# The arena behind the western cave, the western cave and the hobgoblins, the ice and the wyverns.
AREAS = {"asgarnian_ice_dungeon": block((45, 47), (149, 149))}

# The eastern wall of the upper wyverns. The rest of the square is the basement of the Wizards' Tower.
PARTS = {(48, 149): [(0, 0, 20, 63)]}

# The blurite rocks and the icy caverns, which scripts know by their 377 numbers.
STAND_INS = {11378: 10583, 11379: 10584, 10595: 10595, 10596: 10596}

# The closed tunnel to the Royal Titans, the three Agility tunnels and the icy steps to the upper wyverns.
SCRIPTED = {55986, 55988, 55989, 42506, 42507, 53250, 53251, 8729}

# The tunnel out of the closed arena, its scoreboard and the crates of the pirates.
SCENERY = {55987, 56004, 16564, 16565}

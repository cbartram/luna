"""
The ice plateau (#110), with the hole of the God Wars Dungeon and Lucien's camp north of it. Of the square south of it,
only the path from the top of Trollheim up to the boulder is new, without which nobody can reach the hole.
"""
from terrain import block


AREAS = {"ice_plateau": block((45, 45), (57, 59))}

# The whole of the south square except the path.
KEPT = {(45, 57): [(0, 0, 63, 50), (0, 51, 13, 63), (36, 51, 63, 63)]}

SCRIPTED = {
    26415,  # The boulder in front of the hole
    26382,  # The little cracks beside it
    26417,  # The hole without a rope, which stays closed
}

SCENERY = {
    26400, 26401, 26402, 26405,  # Handholds down into the Wilderness, which the squares east of these do not have
    53607, 53608, 53288,  # Ice wall and ledge of Lucien's camp
    53582, 53583,  # Crates of the camp, for the quest While Guthix Sleeps
    33335,  # Old fire pit
}

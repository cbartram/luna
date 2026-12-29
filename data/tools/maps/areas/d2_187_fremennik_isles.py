"""
Neitiznot and Jatizso with the ice troll islands between them, the mine below Jatizso and the cave of the ice trolls
(#187). The islands look as they do after the quest The Fremennik Isles.
"""
from terrain import block, sea


AREAS = {"fremennik_isles": {**block((36, 37), (59, 60)), **block((37, 37), (159, 160)),
                             **sea((35, 59), (35, 60), (35, 61), (36, 61), (37, 61))}}

# The southern end of the pier of Neitiznot, and the western end of the northern pier of Rellekka with the boat, where
# Maria and Mord Gunnars wait.
PARTS = {(36, 58): [(0, 56, 9, 63)], (41, 57): [(13, 59, 20, 63)]}

# The rope bridges stand repaired, as after the quest.
CHOSEN_SHAPES = {21628: 1, 21629: 1, 21630: 1, 21631: 1, 21632: 1, 21633: 1}

# Doors that also stand open on the newer map, the gates of Jatizso and the gate of Neitiznot.
OPEN_FORMS = {21341: 21343, 21399: 21402, 21400: 21401}
LEAVES = {21403: "LEFT", 21405: "RIGHT", 21507: "LEFT", 21505: "RIGHT"}

# The ends of the bridge to the runite rock, which asks for Agility.
SOLID = {21314, 21315}

SCRIPTED = {
    21306, 21307, 21308, 21309, 21310, 21311, 21312, 21313,  # Rope bridges of Neitiznot and of the runite rocks
    21314, 21315,  # The frayed rope bridge to the runite rocks
    21316, 21317, 21318, 21319,  # Rope bridges of the cave
    21584, 21585, 21586, 21597, 21598, 21599, 21560,  # Mouths of the cave, outside and inside
    21592,  # Stone ladder of the cave
    21305,  # Woodcutting stump
    21394,  # Bell of the watchtower of Jatizso
    21299,  # Treasure chest of the king
}

SCENERY = {
    21511,  # The part of the ladder of a watchtower that nobody can reach
    26801, 26809,  # Poll booths
    28946,  # Hiding place of an emote clue
}

# What the guards shout, and the supplies of the quest.
LEFT_OUT_OPTIONS = {"Watch-shouting", "Request-supplies"}

"""The Warriors' Guild (#107), with the cyclops room of its basement."""
from terrain import block


AREAS = {"warriors_guild": {**block((44, 44), (55, 55)), **block((45, 45), (155, 155))}}

# Tenzing's two doors keep their numbers, which their script names.
STAND_INS = {3745: 3745, 3746: 3746}

# The doors into the guild, which have a level to meet, and those of the minigames and the cyclopes, which stay shut.
SCRIPTED = {
    24318,  # The entrance
    24306, 24309, 24312, 24315, 15658, 15660, 10043,
}

# The door at the back gets the look and the rule of the entrance.
REPLACED = {(1535, 2837, 3549, 0): 24318}

SCENERY = {
    10529, 29028, 29047,  # Deposit box and the STASH units of treasure trails
    24908, 24909,  # Scrolls with the rules of the minigames
    23955,  # Magical animators
    15664, 15665, 15669, 15670, 15671, 15672, 15673,  # Shots and kegs
    27062,  # Rockslide
}

LEFT_OUT_OPTIONS = {"Claim-Tokens", "Claim-Shield"}

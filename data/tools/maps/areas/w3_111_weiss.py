"""
Weiss and the ice fields north of the ice plateau (#111). Larry's boat from the Rellekka shore leads there, and the way
from the shore up to the village is the one of Old School RuneScape. Zemouregal's fort and Ghorrock only stand there, and
so do the way into the salt mine and the herb patch.
"""
from terrain import block, sea


# The two squares of open sea keep the shore of the village from ending in nothing, to the west and to the north.
AREAS = {"weiss": block((44, 45), (60, 61)) | sea((43, 61), (44, 62))}

# The tree and the rope that hang over the cliff stand roped, as they do for a player who has climbed it before.
CHOSEN_SHAPES = {33327: 45, 33328: 45}

SCRIPTED = {
    21177,  # Larry's boat, on the Rellekka shore and off Weiss
    33184, 33185, 33191,  # Rockslides of the cliff
    33187, 33188,  # The roped tree and its rope
    33190,  # Ledge
    33192,  # Fallen tree
    33219,  # The broken fence of the village
    33312,  # The little boulder before the herb patch
}

SCENERY = {
    18819,  # Herb patch, which needs the fire of a quest
    19215,  # Deadfall traps that nobody can reach
    33193, 33196, 33214, 33227, 33309,  # Cave entrance, skeleton, goat poo, hole and buckets of the quest
    33234,  # The stairs into the salt mine
    33317,  # Old fire pit
    50503, 50504, 50505, 50509, 50516,  # Stairs and tapestry of Zemouregal's fort, which nobody can reach
    59356,  # Boat shaped ice
}

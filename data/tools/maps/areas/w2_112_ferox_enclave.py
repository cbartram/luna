"""Ferox Enclave (#112)."""
from terrain import block


AREAS = {"ferox enclave": block((48, 49), (56, 57))}

SCRIPTED = {
    39652, 39653,  # The barriers
    39651,  # Pool of Refreshment
    31555, 47141,  # The entrances of the Revenant Caves, which are closed
}

# The big entrance offers no look inside and no price.
OPTIONS = {47141: {31: None, 32: None}}

SCENERY = {
    47346, 30386, 26642, 26645,  # Portals of minigames
    39639, 39640, 39641,  # Barriers of the Clan Wars
    29087, 29063, 29064, 43486, 62533,  # Coffer, reward chest, scoreboard, loot chest and crate of Pete Kayer
    26813, 39637,  # Poll booth and the entrance of Death's Office
    39638, 39647,  # Canoe station and the stairs into the dungeon
    39646, 255,  # Lift of the tower
    46996, 39689,  # Memorial and twisted crate
}

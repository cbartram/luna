"""Sophanem and the Ancient Pyramid north west of it (#121)."""
from terrain import block


AREAS = {"sophanem": {**block((51, 51), (43, 43)), **block((50, 50), (45, 45))}}

# The gate on the bridge to Menaphos, which opens with the unseen wall behind it.
SCRIPTED = {
    20341,  # Gate
}

# The two halves of the north gate of the city.
LEAVES = {44036: "LEFT", 44038: "RIGHT"}

SCENERY = {
    20275,  # The ladder down to the bank, which opens with a quest
    28936,  # A hole for a clue stash that nobody can build
    20974, 20977, 20987, 21253,  # The doors of Pyramid Plunder
    6606,  # The suntrap
    20375,  # A potter's wheel that is only there to look at
}

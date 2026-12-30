"""The Ruins of Camdozaal below Ice Mountain (#168)."""
from terrain import block


# The three squares of the ruins, and the rocks and water north of the fishing lake.
AREAS = {"camdozaal": {**block((45, 47), (90, 90)), **block((45, 45), (91, 91))}}

# The way in below Ice Mountain, which the newer map shows as blocked until its quest is done.
CHOSEN_SHAPES = {41357: 30}

SCRIPTED = {
    41439,  # The entrance on the surface
    41446,  # The way out
}

# Barronite, the fish offerings, the crusher, the barrels and the bag of a quest have nothing behind their options.
SCENERY = {41448, 41545, 41546, 41547, 41548, 41551, 41593}

# The net that lies by the fishing spots, which is an item spawn here.
LEFT_OUT = {(674, 2935, 5779, 0)}

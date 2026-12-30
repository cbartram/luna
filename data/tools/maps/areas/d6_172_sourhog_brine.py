"""The Sourhog Cave east of Draynor Manor and the Brine Rat Cavern near Rellekka (#172)."""
from terrain import block


AREAS = {
    "sourhog_cave": block((49, 49), (151, 151)),
    "brine_rat_cavern": block((42, 42), (158, 158)),
}

# The strange hole, the rope and the blockage of the Sourhog Cave, and the cave out of the Brine Rat Cavern with its
# picture wall, which Olaf's Quest opens.
SCRIPTED = {40308, 40330, 40331, 23158, 23157, 23156}

# The chest of Olaf's Quest, which Luna lacks.
SCENERY = {14197}

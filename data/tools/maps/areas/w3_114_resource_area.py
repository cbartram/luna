"""The Wilderness Resource Area (#114)."""
from terrain import block


AREAS = {"resource_area": block((49, 49), (61, 61))}

# The gate that takes the fee, and the fire that burns for good.
SCRIPTED = {
    26185,  # Fire
    26760,  # Gate
}

# The master clue build spot of the Magic Axe Hut, which Luna has nothing for.
SCENERY = {29056}

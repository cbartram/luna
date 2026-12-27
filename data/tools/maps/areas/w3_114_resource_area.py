"""The Wilderness Resource Area (#114)."""
from terrain import block


AREAS = {"resource_area": block((49, 49), (61, 61))}

# Only the walled area and the ground right around it change. The rest of the square has the lever and the web of the
# Deserted Keep and the chests and locked doors of the Magic Axe Hut, which scripts and doors know by their 377 numbers.
KEPT = {(49, 61): [(0, 0, 63, 15), (0, 43, 63, 63), (0, 16, 35, 42), (62, 16, 63, 42)]}

# The gate that takes the fee, and the fire that burns for good.
SCRIPTED = {
    26185,  # Fire
    26760,  # Gate
}

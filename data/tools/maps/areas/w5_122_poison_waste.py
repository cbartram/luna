"""The Poison Waste, the swamp south of Isafdar (#122)."""
from terrain import block


AREAS = {"poison_waste": block((34, 36), (48, 48))}

# The path from Tyras Camp to the pier of Port Tyras leaves this square through the west edge. The pier belongs to the
# coast square, which stays, so the corner with the path stays too and does not end in the grass.
KEPT = {(34, 48): [(0, 40, 11, 63)]}

SCENERY = {
    49868,  # Sewer entrance to the dungeon of The Path of Glouphrie
    49592,  # The sick spirit tree of The Path of Glouphrie
}

SCRIPTED = {
    11702,  # Telescope of Broken Handz
}

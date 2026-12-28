"""Yanille and the Wizards' Guild (#127)."""
from terrain import block


AREAS = {"yanille": block((39, 40), (48, 48))}

# The western square differs little. Only the house portal with its sign and the trellis on the Watchtower are taken,
# and the rest stays, with the doors, ladders, ropes and quest objects that scripts know by their 377 numbers.
KEPT = {
    (39, 48): [(0, 0, 43, 63), (44, 0, 51, 20), (44, 30, 51, 63), (52, 0, 63, 46), (52, 48, 63, 63), (53, 47, 63, 47)],
    # The webs of the thieves' house, whose newer ones hang on the edge of their tile while slashing knows the 377 ones,
    # and the two town gates that stand open, which close and open again as 377 doors.
    (40, 48): [(9, 46, 10, 46), (5, 52, 5, 52), (14, 52, 14, 52), (1, 26, 1, 27), (12, 26, 12, 27)],
}

# The leaves and the portals of the Magic Guild, the wall and the hole of the tunnel and the climbing rocks at the
# south wall,
# which scripts know by these numbers.
STAND_INS = {
    1732: 1600, 1733: 1601,
    16519: 9301, 16520: 9302,
    23543: 2298,
    2156: 2156, 2157: 2157, 2158: 2158,
}

SCRIPTED = {
    20056,  # The trellis of the Watchtower, a shortcut
}

SCENERY = {
    30172, 37389,  # The house portal and its sign
    16022,  # Inconspicuous rocks, for stash units
    26268, 26270, 26271, 26273, 26277, 26278, 26279, 26280,  # What stands around the Nightmare Zone
}

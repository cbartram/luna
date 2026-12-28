"""The Digsite, the woods and the limestone quarry north of it (#117)."""
from terrain import block


AREAS = {"digsite": block((52, 52), (52, 54))}

# The pottery oven of the Exam Centre stays. The newer map has a fireplace in its place. The north edge east of the
# Wilderness Ditch stays blocked: the newer map has open ground there that leads into the Wilderness without a jump.
KEPT = {(52, 52): [(31, 4, 31, 4)], (52, 54): [(20, 59, 37, 63)]}

# The pot-boiler of the Odd Old Man stays. The newer map has a plain fire in its place.
REPLACED = {(26185, 3360, 3505, 0): 14004}

# The 377 wheel and limestone rocks, which the skills know by number and which shrink in stages.
STAYS_CLASSIC = {
    11382: 4027,  # Limestone rocks
    14887: 2642,  # Potter's wheel of the Exam Centre
}

# STASH units of treasure trails, the winch of Desert Treasure II and the specimen rocks of The Dig Site, none of which
# Luna has.
SCENERY = {
    6657, 16014, 16022, 28940,  # STASH units
    48918,  # Winch
    24557,  # Dig Site specimen rocks
}

# The barge goes nowhere.
LEFT_OUT_OPTIONS = {"Embark"}

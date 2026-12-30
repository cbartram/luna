"""The lairs of the Wilderness bosses (#170). The bosses themselves and their fights are not there."""
from terrain import block


AREAS = {"wilderness_boss_lairs": {
    **block((50, 50), (161, 161)),  # Scorpia
    **block((51, 51), (159, 159)),  # Vet'ion's Rest
    **block((52, 52), (160, 161)),  # The Escape Caves and Callisto's Den
    **block((53, 53), (159, 159)),  # The Silk Chasm
    **block((29, 29), (180, 180)),  # The Skeletal Tomb
    **block((27, 27), (180, 180)),  # Hunter's End
    **block((25, 25), (180, 180)),  # The Web Chasm
    **block((46, 46), (68, 68)),  # The Corporeal Beast
}}

# The cave entrances on the surface that only the newer map has: the Web Chasm, the Silk Chasm and two of the four
# into the Escape Caves.
PARTS = {
    (49, 58): [(44, 29, 50, 35)],
    (51, 59): [(54, 15, 60, 21), (17, 28, 23, 34), (53, 51, 59, 57)],
}

SCRIPTED = {
    26763,  # The crevices out of the cave of Scorpia
    46925, 47000, 47122,  # The exits of the lairs
    47147, 47148, 47149,  # The ways out of the Escape Caves
    677, 679,  # The passage and the exit in the lair of the Corporeal Beast
    46996,  # The memorial over the Skeletal Tomb
    47077, 47078,  # The entrances of the Silk Chasm and the Web Chasm
}

# No look inside and no price at the entrances.
OPTIONS = {
    677: {31: None},
    46996: {31: None, 32: None},
    47077: {31: None, 32: None},
    47078: {31: None, 32: None},
}

# The portal to a private fight with the Corporeal Beast, which is not there.
SCENERY = {9368}

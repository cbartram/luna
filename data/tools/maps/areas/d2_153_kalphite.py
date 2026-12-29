"""The Kalphite Cave and the newer look of the Kalphite Lair (#153)."""
from terrain import block


# The cave, with the square east of it that holds its eastern chambers, and the lair of the queen.
AREAS = {"kalphite_cave": {**block((51, 51), (148, 149)), **block((52, 52), (148, 148))},
         "kalphite_lair": block((54, 54), (148, 148))}

# The mouth of the cave on the surface south east of the Shantay Pass, with the rocks around it.
PARTS = {(51, 48): [(51, 44, 62, 56)]}

# The mouth of the cave and the crevice that leads back out.
SCRIPTED = {30180, 26712}

# The crack in the upper lair that shows the queen's chamber of a private instance.
SCENERY = {29705}

# The ropes back up, the cocoons that hatch the queen's workers, the tunnel down to her, the walls that a diary shortcut would pass and the
# tunnel in the north of the upper lair keep their 377 form, which the scripts know.
STAYS_CLASSIC = {23611: 3833, 23609: 3830, 16465: 3834, 23596: 3836, 3829: 3829, 3832: 3832}

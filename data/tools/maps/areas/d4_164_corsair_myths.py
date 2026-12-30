"""Corsair Cove Dungeon and the basement of the Myths' Guild (#164)."""
from terrain import block

# The basement of the Myths' Guild with its dragons, and the caves below the south coast with the ogresses.
# Their floor is floor 1 of the squares.
AREAS = {"corsair_myths": {**block((29, 32), (140, 140)), **block((29, 30), (141, 141))}}

# The ways in and out: the hole, the two caves and their ways back, the Mythic Statue and the ladder below it, and the
# cave of the Wrath Altar island. Then the barriers and the pillar inside, and the caves to the hunting ground of the
# red chinchompas and to the eagles, which are not open, and the fishing net that can be taken.
SCRIPTED = {31791, 31790, 31766, 31806, 31626, 32205, 31606, 31807, 31617, 31809, 19039, 19753, 674, 2097}

"""The Wilderness God Wars Dungeon (#157), with the cave of the four armies and the empty cavern above it."""
from terrain import block


AREAS = {"wilderness_god_wars": block((47, 47), (158, 158))}

# The mouth of the cave at level 28 on the surface, with the rocks around it.
PARTS = {(47, 58): [(4, 22, 15, 31)]}

# The cave, the crevices and the jutting wall.
SCRIPTED = {26766, 26767, 26768, 26769}

"""The Fremennik Slayer Dungeon (#151), with the kurask cave for a Slayer task above the steps."""
from terrain import block


# The cave of the kurasks for a Slayer task, which is new. Its floor is stored one up, under the bridge mark.
AREAS = {"fremennik_slayer_dungeon": block((42, 42), (155, 155))}

# The opening with the steps towards that cave. The rest of the square, with its crevice, keeps the 377 map.
PARTS = {(42, 156): [(10, 0, 24, 7)]}

# The steps, which a script climbs.
SCRIPTED = {29993}

"""The Taverley Dungeon (#144), with its upper level for slayers."""
from terrain import block


# The square 45,154 keeps the 377 map: the only room that is new there belongs to the quest Grim Tales.
AREAS = {"taverley_dungeon": block((43, 43), (153, 153)) | block((44, 45), (152, 153))}

# The eastern end of the upper level. The rest of the square belongs to the Dwarven Mine.
PARTS = {(46, 153): [(0, 4, 34, 52)]}

# The doors, ladders, shortcuts and rocks that scripts know by their 377 numbers, on ground that is the same.
KEPT = {
    # The magic door of the Entrana dungeon.
    (44, 152): [(58, 22, 58, 22)],
    # The ladder of the western part and the western side of the strange floor.
    (44, 153): [(26, 32, 26, 32), (62, 21, 63, 21)],
    # The mining rocks beside the lava.
    (45, 152): [(36, 28, 49, 37)],
    # The eastern side of the strange floor, the entrance ladder, the obstacle pipe, the doors and the gate.
    (45, 153): [(0, 21, 0, 21), (4, 5, 4, 5), (6, 7, 12, 7), (12, 34, 13, 34), (18, 39, 18, 40)],
}

SCRIPTED = {
    30189, 30190,  # The steps to the upper level
    154, 14106,  # The rocks between the pipe and the upper level
    28849,  # The loose railing
    26567, 26568, 26569,  # The crawl way to the lair of Cerberus
}

"""
The cave of the experiments below Fenkenstrain's castle and the werewolf agility course (#175), which got new cave walls.
"""
from terrain import block

AREAS = {"experiment_cave": {(54, 155): (54, 155)}, "werewolf_course": block((55, 55), (154, 155))}

# The two ladders out of the caves are named by the number that ladders have everywhere, so they stay as they are.
KEPT = {(54, 155): [(48, 50, 48, 50)], (55, 155): [(58, 7, 58, 7)]}

# The ladder, the obstacles and the pieces of the skullball field. The newer map has them under other numbers, and they
# take over the 377 ones that the scripts name.
STAND_INS = {11635: 5130, **{11638 + offset: 5133 + offset for offset in range(23)}}

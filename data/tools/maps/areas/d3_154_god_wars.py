"""The God Wars Dungeon (#154), with the main hall of the four armies and the rooms of their generals."""
from terrain import block


AREAS = {"god_wars_dungeon": block((44, 45), (82, 83))}

# The ropes below the two rocks of Saradomin's side stand there for every player, so that they can climb back up.
CHOSEN_SHAPES = {26371: 1, 26375: 1}

# The rope out, the rocks and the ropes of Saradomin's side, the ice bridge of Zamorak's, the pillar of Armadyl's, the
# door of Bandos', the doors of the generals and the frozen doors of the ancient prison.
SCRIPTED = {26370, 26373, 26377, 26374, 26518, 26380, 26461, 40419, 42840, 42841}

# The altars behind the closed doors, a second rope on the floor above, a second pillar, the crate and the clue stash.
SCENERY = {26363, 26364, 26365, 26366, 26422, 26379, 26519, 28952}

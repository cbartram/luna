"""Canifis (#102)."""
from terrain import block


AREAS = {"canifis": block((54, 54), (54, 54))}

# The trapdoor into the basement of the inn keeps its number, which its scripts name.
STAND_INS = {5055: 5055}

# The crates that two treasure trail clues search.
SCRIPTED = {24344}

# The doors upstairs, which also stand open on the newer map.
OPEN_FORMS = {24369: 24368}

SCENERY = {
    24363,  # An open door whose closed form is nowhere on the map
    24340, 24342,  # Bookshelves
    10529, 26803, 16022,  # Deposit box, poll booth and rocks to build on
    14843, 14844, 14845, 14846, 14847, 14848, 14894, 14897,  # Rooftop agility course
}

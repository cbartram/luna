"""The pirate shipwreck at the east coast of the Wilderness (#116)."""
from terrain import block


AREAS = {"pirate_shipwreck": block((52, 52), (56, 56))}

# Zombie Pirate's Lockers, which the keys of the zombie pirates open.
SCRIPTED = {53222}

# The stairs to the upper deck of the stern, which have no option on the way up either.
SCENERY = {
    22252, 22253, 22254,  # Stairs
}

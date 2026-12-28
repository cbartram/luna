"""The pirate shipwreck at the east coast of the Wilderness (#116)."""
from terrain import block


AREAS = {"pirate_shipwreck": block((52, 52), (56, 56))}

# Zombie Pirate's Lockers, which have no key in Luna, and the stairs to the upper deck of the stern, which have no
# option on the way up either.
SCENERY = {
    53222,  # Zombie Pirate's Locker
    22252, 22253, 22254,  # Stairs
}

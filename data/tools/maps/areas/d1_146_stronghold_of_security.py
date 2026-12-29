"""The Stronghold of Security below Barbarian Village (#146)."""
from terrain import block


# Vault of War, Catacomb of Famine, Pit of Pestilence and Sepulchre of Death.
AREAS = {"stronghold_of_security": {**block((29, 29), (81, 81)), **block((31, 31), (81, 81)),
                                    **block((33, 33), (82, 82)), **block((36, 36), (81, 81))}}

# The entrance in Barbarian Village, in place of one rock of the mine. The mine around it stays.
PARTS = {(48, 53): [(9, 28, 9, 28)]}

SCRIPTED = {
    20790,  # The entrance
    20784, 20785, 19003, 19004, 23732, 23921, 23705, 23703, 23706, 19001, 20782,  # Ladders, ropes, chains, vines
    19206, 19207, 17009, 17100, 23653, 23654, 23727, 23728,  # The doors that ask their questions
    20786, 19005, 23707, 23922,  # The portals to the reward rooms
    20656, 19000, 23709, 23731,  # The chests with the rewards
    20788, 7054,  # The dead explorer and the notice
}

# The ropes and ladders that reach up into the floors above, where nobody walks.
LEFT_OUT_OBJECT_OPTIONS = {20783, 19002, 23704, 23920}

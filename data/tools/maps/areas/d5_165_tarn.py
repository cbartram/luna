"""The lair of Tarn Razorlor and the passage of the Abandoned Mine that leads to it (#165)."""
from terrain import block


AREAS = {"tarn_lair": block((49, 49), (71, 72))}

# Only the new passage in the north of the Abandoned Mine comes from the newer map. The mine itself keeps its 377 ground,
# with its rocks and cart tunnels.
PARTS = {(53, 150): [(31, 40, 44, 50), (22, 51, 44, 63)]}

# The entrance of the lair, which the newer map only shows as open after Haunted Mine.
CHOSEN_SHAPES = {20822: 11}

# The entrance, the passageways and stairs between the rooms, the pillars and ledges to jump on and the passage to Tarn.
SCRIPTED = {
    15771, 15833, 16129, 16130, 16132, 17098, 18308, 18973, 19029, 20482, 20489, 20490, 20491, 20492, 20497,
    20498, 20499, 20500, 20501, 20502, 20503, 20504, 20505, 20506, 20509, 20510, 20511, 20512, 20513, 20514, 20515,
    20516, 20517, 20518, 20519, 20520, 20521, 20522, 20523, 20524, 20525, 20526, 20527, 20528, 20529, 20530, 20531,
    20532, 20533, 20534, 20535, 20536, 20539, 20540, 20541, 20542, 20543, 20544, 20545, 20546, 20547, 20548, 20549,
    20550, 20551, 20552, 20553, 20554, 20555, 20556, 20557, 20558, 20559, 20560, 20561, 20562, 20563, 20564, 20565, 20566,
    20567, 20568, 20569
}

# The floor and wall traps, which do nothing, and the passageways of the rooms that only Tarn's fight uses.
SCENERY = {20583, 20584, 20634, 20636, 20588, 20590, 20594, 20596, 15770, 15772}

# The unseen walls of the wall traps, which would close their corridors.
LEFT_OUT = {
    (3550, 3145, 4600, 0), (3550, 3147, 4556, 0), (3550, 3147, 4589, 1), (3550, 3149, 4596, 0), (3550, 3149, 4604, 1),
    (3550, 3151, 4589, 1), (3550, 3154, 4604, 1), (3550, 3155, 4592, 1), (3550, 3156, 4596, 1)
}

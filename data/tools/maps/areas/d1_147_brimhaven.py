"""The Brimhaven Dungeon (#147), with the cave of the metal dragons for a Slayer task and the passage to the red dragons."""
from terrain import block


# The cave of the metal dragons, which is new, and the squares with the vine, the stepping stones and the passage.
AREAS = {"brimhaven_dungeon": {**block((41, 41), (147, 147)), **block((41, 41), (149, 149)),
                               **block((42, 42), (148, 149))}}

# The crevice in the cave of the iron dragons. The rest of the square keeps the 377 map.
PARTS = {(42, 147): [(8, 28, 8, 28)]}

# The vines, pipes, logs, stepping stones, stairs and the exit, which scripts know by their 377 numbers.
STAND_INS = {
    21731: 5103, 21732: 5104, 21733: 5105, 21734: 5106, 21735: 5107,
    20882: 5088, 20884: 5090,
    21727: 5099, 60840: 5099, 21728: 5100, 60841: 5100,
    21738: 5110, 21739: 5111,
    21722: 5094, 21724: 5096, 21725: 5097, 21726: 5098,
    20878: 5084,
}

# The crevices between the two caves of the metal dragons, the stepping stones to the red dragons and the vine to the
# baby green dragons.
SCRIPTED = {30198, 19040, 26880, 26882}

# The crevice towards Tai Bwo Wannai, where no way down exists.
SCENERY = {30201}

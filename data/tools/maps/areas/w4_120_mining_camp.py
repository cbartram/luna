"""The desert mining camp (#120). The mine below it is not part of it."""
from terrain import block


AREAS = {"mining_camp": block((51, 51), (47, 47))}

# Luna has nothing for these: the footprints, winch, carts, cell window, tables and cliffs of The Tourist Trap.
SCENERY = {
    18869,  # Cell wall window
    18871,  # Rock below the cliffs
    18877, 18878, 18879, 18880, 18881, 18882, 18884, 18885, 18886, 18898, 18899, 18900,  # Footprints
    18888,  # Winch
    18902,  # Table
    18923, 18924,  # Cliffs
    18958,  # Wooden cart
    18960,  # Cart camel
}

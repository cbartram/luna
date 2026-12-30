"""The Kraken Cove north of Piscatoris (#160)."""
from terrain import block

AREAS = {"kraken_cove": block((35, 35), (156, 156))}

# The cave mouth, the way out and the crevices to the lair of the Kraken.
SCRIPTED = {537, 538, 30177, 30178}

# Luna has no private lair and no look into it, and the roped hole of the lair leads nowhere.
OPTIONS = {537: {31: None, 32: None}, 30179: {30: None}}

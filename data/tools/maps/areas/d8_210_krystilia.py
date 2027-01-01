"""Krystilia, the Slayer master of the Wilderness (#210), in the jail of Edgeville, whose square stays as it is, and the
options of the Wilderness weapons that the revenants drop. Her number follows those of all other NPCs, so this file sorts
behind them."""
AREAS = {}
# The weapons are not taken apart for ether, the sceptre has only its own spell, and nothing takes in ether by itself.
LEFT_OUT_ITEM_OPTIONS = {
    21816: (b"Toggle-absorption",),
    21817: (b"Toggle-absorption",),
    22542: (b"Dismantle",),
    22547: (b"Dismantle",),
    22552: (b"Dismantle", b"Swap"),
    22555: (b"Swap",),
}

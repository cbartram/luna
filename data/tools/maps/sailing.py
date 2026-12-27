"""
Objects of Sailing that no area wants, by their newer number. The importer leaves them out of the squares of every area
except those of `areas/w0_base.py`.
"""
SAILING = {
    59769, 59770, 59771, 59772, 59773, 59774, 59775, 59776, 59777, 59778, 59779, 59780, *range(59781, 59828),  # Buoys
    59236, 60149, 60461, 62395, 62396, 63924,  # Buoys and dock buoys
    59720, 59721, 59831, 59832, 59844, 59846,  # Gangplanks to boats
    59722, 59723, 59724,  # Shipyard portal and shipwrights' workbenches
    59699, 59700, 59701, 60462, 60463,  # Salvaging stations
    60312, 60320, 60321, 60327,  # Ledger tables
    60297,  # Notice board for boats
    59292, 59294, 59297, 59356,  # Wrecks and other places that are charted from a boat
}

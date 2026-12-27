"""Writes the list of items that may be traded on the Grand Exchange, with their buy limits.

The list is the one the Old School wiki publishes for the exchange, narrowed to the items that data/dumps/items.json
knows. Items that Luna takes from a newer cache have other ids than on the wiki, which data/tools/maps/items.txt pairs
up. The download names no shared buy limits and no tax exempt goods, so both are written by hand below.

    python -I data/tools/exchange/items.py

A run prints every item whose name on the wiki is new to the list and not the one Luna has, and every listed item that
the wiki has renamed. Check that such an id still stands for the same item.

@author cbartram
"""

import json
import os
import re
import sys
import urllib.request
from pathlib import Path

MAPPING_URL = "https://prices.runescape.wiki/api/v1/osrs/mapping"
USER_AGENT = "exchange-item-list/1.0"

ROOT = Path(__file__).resolve().parents[3]
DUMP = ROOT / "data" / "dumps" / "items.json"
OUTPUT = ROOT / "data" / "game" / "def" / "items" / "exchange.jsonc"
# The items of the newer cache that Luna has, in the order of their ids.
IMPORTED = ROOT / "data" / "tools" / "maps" / "items.txt"
# The id of the first of them. Every id before it is the same in Luna and on the wiki.
FIRST_IMPORTED = 7956

# A download with fewer items than this is cut short or has another shape, and leaves the list as it is.
MINIMUM_ITEMS = 1900

# Ids that stand for another item on the wiki than in Luna. 2203 is an unfinished crunchy here and the rock-climbing
# boots there.
NOT_THE_SAME_ITEM = {2203}

# The doses of one potion share one buy limit. Each row has the ids of 4, 3, 2 and 1 doses, in that order.
POTIONS = {
    "Agility potion": (3032, 3034, 3036, 3038),
    "Antidote+": (5943, 5945, 5947, 5949),
    "Antidote++": (5952, 5954, 5956, 5958),
    "Antifire potion": (2452, 2454, 2456, 2458),
    "Antipoison": (2446, 175, 177, 179),
    "Attack potion": (2428, 121, 123, 125),
    "Compost potion": (6470, 6472, 6474, 6476),
    "Defence potion": (2432, 133, 135, 137),
    "Energy potion": (3008, 3010, 3012, 3014),
    "Fishing potion": (2438, 151, 153, 155),
    "Guthix balance": (7660, 7662, 7664, 7666),
    "Guthix rest": (4417, 4419, 4421, 4423),
    "Magic potion": (3040, 3042, 3044, 3046),
    "Prayer potion": (2434, 139, 141, 143),
    "Ranging potion": (2444, 169, 171, 173),
    "Relicym's balm": (4842, 4844, 4846, 4848),
    "Restore potion": (2430, 127, 129, 131),
    "Saradomin brew": (6685, 6687, 6689, 6691),
    "Serum 207": (3408, 3410, 3412, 3414),
    "Stamina potion": (7985, 7987, 7989, 7991),
    "Strength potion": (113, 115, 117, 119),
    "Super attack": (2436, 145, 147, 149),
    "Super combat potion": (7993, 7995, 7997, 7999),
    "Super defence": (2442, 163, 165, 167),
    "Super energy": (3016, 3018, 3020, 3022),
    "Super restore": (3024, 3026, 3028, 3030),
    "Super strength": (2440, 157, 159, 161),
    "Superantipoison": (2448, 181, 183, 185),
    "Zamorak brew": (2450, 189, 191, 193),
}

# Items that come in doses without being potions. Each dose has its own buy limit.
NOT_POTIONS = {"Olive oil", "Sacred oil"}

# The goods that Old School sells without tax, as far as Luna has them. The names are those of the download.
TAX_FREE = {
    # Energy potion
    3008: "Energy potion(4)",
    3010: "Energy potion(3)",
    3012: "Energy potion(2)",
    3014: "Energy potion(1)",
    # Low level ammunition and runes
    882: "Bronze arrow",
    806: "Bronze dart",
    884: "Iron arrow",
    807: "Iron dart",
    558: "Mind rune",
    886: "Steel arrow",
    808: "Steel dart",
    # Low level food
    365: "Bass",
    2309: "Bread",
    1891: "Cake",
    2140: "Cooked chicken",
    2142: "Cooked meat",
    347: "Herring",
    379: "Lobster",
    355: "Mackerel",
    2327: "Meat pie",
    351: "Pike",
    329: "Salmon",
    315: "Shrimps",
    361: "Tuna",
    # Teleport items
    3853: "Games necklace(8)",
    2552: "Ring of dueling(8)",
    7979: "Varrock teleport (tablet)",
    7980: "Lumbridge teleport (tablet)",
    7981: "Falador teleport (tablet)",
    7982: "Camelot teleport (tablet)",
    7983: "Ardougne teleport (tablet)",
    # Tools
    1755: "Chisel",
    5325: "Gardening trowel",
    1785: "Glassblowing pipe",
    2347: "Hammer",
    1733: "Needle",
    233: "Pestle and mortar",
    5341: "Rake",
    5329: "Secateurs",
    5343: "Seed dibber",
    1735: "Shears",
    952: "Spade",
    5331: "Watering can",
}


def download():
    """Returns the wiki's exchange items, keyed by id."""
    request = urllib.request.Request(MAPPING_URL, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=60) as response:
        return {int(item["id"]): item for item in json.load(response)}


def imported_ids():
    """Returns the id in the newer cache of every item that Luna takes from it, keyed by its id in Luna."""
    lines = (line.split("#")[0].strip() for line in IMPORTED.read_text(encoding="utf-8").splitlines())
    return {FIRST_IMPORTED + index: int(line) for index, line in enumerate(line for line in lines if line)}


def by_luna_id(listed):
    """Returns the wiki's items keyed by the id that Luna has for them."""
    ours = {item_id: item for item_id, item in listed.items() if item_id < FIRST_IMPORTED}
    ours.update({item_id: listed[newer] for item_id, newer in imported_ids().items() if newer in listed})
    return ours


def known_items():
    """Returns the name of every item of Luna that is no bank note, keyed by id."""
    with open(DUMP, encoding="utf-8") as dump:
        return {item["id"]: item["name"] for item in json.load(dump) if item.get("unnoted_id") is None}


def listed_names():
    """Returns the wiki names in the list as it is now, keyed by id."""
    if not OUTPUT.exists():
        return {}
    text = OUTPUT.read_text(encoding="utf-8")
    return {int(item_id): name for item_id, name in re.findall(r'\{"id": (\d+),.*\},? // (.*)', text)}


def spelling(name):
    """Returns a name without case, spaces and punctuation."""
    return re.sub(r"[^a-z0-9]", "", str(name).lower())


def report_names(names, known):
    """Prints the items that may no longer be the item that Luna has under their id."""
    before = listed_names()
    for item_id, name in names.items():
        if item_id in before:
            if before[item_id] != name:
                print(f"Renamed on the wiki: {item_id} was '{before[item_id]}', is '{name}'", file=sys.stderr)
        elif spelling(name) != spelling(known[item_id]):
            print(f"Named differently: {item_id} is '{known[item_id]}' in Luna, '{name}' on the wiki", file=sys.stderr)


def potion_groups(listed):
    """Returns the group of every potion id, after checking each id against its name in the download."""
    groups = {}
    for potion, ids in POTIONS.items():
        for doses, item_id in zip((4, 3, 2, 1), ids, strict=True):
            name = listed.get(item_id, {}).get("name", "")
            if name.replace(" (", "(") != f"{potion}({doses})":
                sys.exit(f"Item {item_id} should be {potion}({doses}), the download has '{name}'.")
            groups[item_id] = potion
        if len({listed[item_id].get("limit") for item_id in ids}) != 1:
            sys.exit(f"The doses of {potion} have different buy limits.")
    return groups


def main():
    listed = by_luna_id(download())
    known = known_items()
    groups = potion_groups(listed)
    for item_id, name in TAX_FREE.items():
        found = listed.get(item_id, {}).get("name")
        if found != name:
            sys.exit(f"Tax free item {item_id} should be {name}, the download has '{found}'.")

    rows = []
    names = {}
    for item_id in sorted((listed.keys() & known.keys()) - NOT_THE_SAME_ITEM):
        item = listed[item_id]
        name = " ".join(item["name"].split())
        limit = item.get("limit")
        if not isinstance(limit, int) or limit < 1:
            print(f"Left out, no buy limit: {item_id} {name}", file=sys.stderr)
            continue
        entry = {"id": item_id, "limit": limit}
        if item_id in groups:
            entry["group"] = groups[item_id]
        elif (doses := re.fullmatch(r"(.+?) ?\([1-3]\)", name)) and doses[1] not in NOT_POTIONS:
            print(f"Has doses but no group: {item_id} {name}", file=sys.stderr)
        if item_id in TAX_FREE:
            entry["tax_free"] = True
        rows.append((json.dumps(entry), name))
        names[item_id] = name

    missing = sorted((groups.keys() | TAX_FREE.keys()) - known.keys())
    if missing:
        sys.exit(f"Items written by hand that Luna does not have: {missing}")

    if len(rows) < MINIMUM_ITEMS:
        sys.exit(f"Only {len(rows)} items of the download have a buy limit and are in Luna, expected at least "
                 f"{MINIMUM_ITEMS}. The download is cut short or has another shape. Nothing was written.")
    report_names(names, known)

    lines = [
        "/*",
        "  The items that may be traded on the Grand Exchange. Written by data/tools/exchange/items.py, do not edit.",
        "",
        "  limit is how many can be bought in 4 hours. Items with the same group share one limit.",
        "  tax_free items are sold without sales tax. An item also has to be tradeable.",
        "*/",
        "[",
    ]
    for index, (entry, name) in enumerate(rows):
        comma = "," if index < len(rows) - 1 else ""
        lines.append(f"  {entry}{comma} // {name}")
    lines.append("]")
    # Written beside the list and moved over it, so that a run that stops half way leaves the old list.
    partial = OUTPUT.with_name(OUTPUT.name + ".tmp")
    try:
        with open(partial, "w", encoding="utf-8", newline="\n") as output:
            output.write("\n".join(lines) + "\n")
        os.replace(partial, OUTPUT)
    finally:
        partial.unlink(missing_ok=True)
    print(f"Wrote {len(rows)} items to {OUTPUT.relative_to(ROOT).as_posix()}.")


if __name__ == "__main__":
    main()

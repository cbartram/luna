"""Writes the list of items that are untradeable in Old School.

The list is checked in as data/game/def/items/untradeable.jsonc, and ItemTradeabilityTest compares the flags of
items.jsonc with it. Every item of data/dumps/items.json is looked up by id in the item boxes of the Old School wiki,
and an item of the exchange list counts as tradeable. An id that the wiki does not know keeps what the list says now.

    python -I data/tools/tradeability/items.py

A run prints every item that changes, with the name the wiki has for the id. Check that it still stands for the same
item, change its flag in items.jsonc, or name it with a reason in tradeable_exceptions.jsonc.

@author cbartram
"""

import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

WIKI_URL = "https://oldschool.runescape.wiki/api.php"
MAPPING_URL = "https://prices.runescape.wiki/api/v1/osrs/mapping"
USER_AGENT = "item-tradeability-list/1.0"

ROOT = Path(__file__).resolve().parents[3]
DUMP = ROOT / "data" / "dumps" / "items.json"
OUTPUT = ROOT / "data" / "game" / "def" / "items" / "untradeable.jsonc"

PAGE = 5000
# A download with fewer item boxes than this is cut short or has another shape, and leaves the list as it is.
MINIMUM_BOXES = 15000


def download(url):
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response)


def boxes():
    rows = []
    while True:
        query = "bucket('infobox_item').select('item_name','item_id','tradeable').limit(%d).offset(%d).run()" % (
            PAGE, len(rows))
        page = download(WIKI_URL + "?" + urllib.parse.urlencode(
            {"action": "bucket", "format": "json", "query": query}))["bucket"]
        rows += page
        if len(page) < PAGE:
            return rows
        time.sleep(3)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    items = {item["id"]: item["name"] for item in json.loads(DUMP.read_text(encoding="utf-8"))
             if item.get("unnoted_id") is None and item["name"] != "null"}
    old = set()
    if OUTPUT.exists():
        text = re.sub(r"(?m)//.*$", "", re.sub(r"/\*.*?\*/", "", OUTPUT.read_text(encoding="utf-8"), flags=re.S))
        old = set(json.loads(text))

    rows = boxes()
    if len(rows) < MINIMUM_BOXES:
        sys.exit("Only %d item boxes, the list is left as it is." % len(rows))
    exchange = {int(entry["id"]) for entry in download(MAPPING_URL)}

    flags, names = {}, {}
    for row in rows:
        for value in row.get("item_id", []):
            if value.isdigit():
                # The wiki leaves the field out of an untradeable item's box.
                flags.setdefault(int(value), set()).add("tradeable" in row)
                names.setdefault(int(value), row.get("item_name"))

    untradeable = []
    for item, name in sorted(items.items()):
        found = flags.get(item, set())
        if item in exchange:
            banned = False
        elif len(found) == 1:
            banned = not next(iter(found))
        else:
            banned = item in old
        if banned:
            untradeable.append(item)
        if old and banned != (item in old):
            print("%d %s is now %s (wiki: %s)" % (item, name, "untradeable" if banned else "tradeable",
                                                  names.get(item)))

    lines = ["  %d%s // %s" % (item, "," if item != untradeable[-1] else "", items[item]) for item in untradeable]
    OUTPUT.write_text("/*\n  Items that are untradeable in Old School, written by data/tools/tradeability/items.py.\n"
                      "  Luna's own differences are in tradeable_exceptions.jsonc.\n*/\n[\n" + "\n".join(lines) +
                      "\n]\n", encoding="utf-8", newline="\n")
    print("%d untradeable items of %d" % (len(untradeable), len(items)))


if __name__ == "__main__":
    main()

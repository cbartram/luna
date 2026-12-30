"""
Adds the screens and sprite sheets of `screens.py` to a revision 377 cache, and writes the numbers of the widgets. It
also adds the list of the items of the Grand Exchange, which the client searches.

    python -I data/tools/interfaces/pack.py --cache luna-cache.zip --newer cache/ --numbers data/game/world --out out.zip

`--test` adds the test screens too. A widget keeps the number that `imported_widgets.json` has for its name. Neither
input is changed, unless --out names one. See README.md in this folder.

@author cbartram
"""
import argparse
import json
import re
import sys
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "maps")]

import layout  # noqa: E402
import screens  # noqa: E402
import sprites  # noqa: E402
import widgets  # noqa: E402
from cache_files import ClassicCache, NewerCache, name_hash, read_archive, write_archive  # noqa: E402

NUMBERS_FILE = "imported_widgets.json"
# The committed numbers, which every build keeps.
KNOWN = HERE.parents[1] / "game" / "world" / NUMBERS_FILE
# A name behind this belongs to a widget that no screen has any more. Its number stays taken.
REMOVED = "-"
# The 377 cache declares the ids below this one.
FIRST_ID = 18_786
# The client's own drawn buttons begin at 20001.
LAST_ID = 19_999
# The ids from here on are for screens that fix their first number. The others are numbered below.
FIXED_FROM = 19_900
# The largest file that the client reads from its cache, `FileStore.MOST_BYTES` in luna-client.
MOST_BYTES = 2_000_000
CONFIG, INTERFACES, MEDIA = 2, 3, 4
# The colour that partly see-through pixels are blended onto: the middle tone of the window background.
BACKGROUND = 0x494034
# The list of the exchange for the item search of the client, a file of the interface archive: the number of the widget
# that says to type an item's id, the number of items and their ids, all in two bytes.
LIST_FILE = "exchange_items.dat"
HINT = "exchange_offers.detail.hint"
DEFINITIONS = HERE.parents[1] / "game" / "def"


def read_jsonc(path):
    """A JSON file of the server with comments."""
    text = path.read_text("utf-8")
    # Texts are matched too, so that what looks like a comment inside one stays.
    return json.loads(re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', lambda found: found[1] or "", text, flags=re.S))


def exchange_items(definitions=DEFINITIONS):
    """The ids of the items that the exchange takes: those of its list that are tradeable, as the server has it."""
    tradeable = {item["id"] for item in read_jsonc(definitions / "items.jsonc") if item.get("tradeable")}
    return sorted(item["id"] for item in read_jsonc(definitions / "items" / "exchange.jsonc") if item["id"] in tradeable)


def check_items(cache, items):
    """Stops at an id that the item index of the cache does not have."""
    count = int.from_bytes(read_archive(cache.read(0, CONFIG))[name_hash("obj.idx")][:2], "big")
    unknown = [item for item in items if not 0 <= item < count]
    if unknown:
        raise SystemExit(f"the cache has {count} items and none of the listed ids {unknown[:10]}")


def item_list(items, interfaces):
    """The content of the list file, for the ids and the interfaces as `number_screens` returns them."""
    hints = [widget_id for numbered in interfaces for name, widget_id, _ in numbered if name == HINT]
    if not hints:
        raise SystemExit(f"no screen has {HINT}, which the item list names")
    return b"".join(number.to_bytes(2, "big") for number in [hints[0], len(items), *items])


def widgets_of(interface):
    """
    The widgets of an interface by name, each with its place among them as its number. The interface itself comes first,
    then every part in order, and behind a part with `over` the hidden layer and the sprite that it shows.
    """
    result = []

    def add(name, widget):
        result.append((name, widget))
        return len(result) - 1

    def layer(name, width, height, parts, hidden=False, scroll=0):
        widget = {"type": widgets.LAYER, "width": width, "height": height, "hidden": hidden, "scroll": scroll,
                  "children": []}
        number = add(name, widget)
        for part in parts:
            add_part(part, widget["children"])
        return number

    def add_part(part, siblings):
        if not part.name:
            raise SystemExit(f"a part of {interface.name} has no name, which its number is kept under")
        name = f"{interface.name}.{part.name}"
        if part.option and part.close:
            raise SystemExit(f"{name} has an option and close, a widget can only be one of them")
        if isinstance(part, layout.Layer):
            if part.option or part.close:
                raise SystemExit(f"{name} is a layer, which cannot be a button. Put a part inside it")
            number = layer(name, part.width, part.height, part.parts, part.hidden, part.scroll)
            siblings.append((number, part.x, part.y))
            return
        if isinstance(part, layout.Options):
            listed = isinstance(part.options, (tuple, list))
            if part.close or part.option or not listed or not part.options or not all(part.options):
                raise SystemExit(f"{name} takes a list of options, and no option or close of its own")
            # The client lists the last of the buttons on one spot first, and a left click takes it.
            for index in range(len(part.options), 0, -1):
                button = layout.Text(f"{part.name}.{index}", 0, 0, part.width, part.height,
                                     option=part.options[index - 1])
                siblings.append((layer(f"{name}.{index}.layer", part.width, part.height, [button]), part.x, part.y))
            return
        if isinstance(part, layout.Items) and len(part.options) > 5:
            raise SystemExit(f"{name} has {len(part.options)} options, an item grid holds 5")
        widget = {"width": part.width, "height": part.height}
        if part.close:
            widget["action"] = widgets.CLOSE
        elif part.option:
            widget.update(action=widgets.BUTTON, option=part.option)
        if isinstance(part, layout.Rect):
            widget.update(type=widgets.RECTANGLE, filled=part.filled, colour=part.colour, alpha=part.alpha,
                          over_colour=part.over_colour)
        elif isinstance(part, layout.Text):
            widget.update(type=widgets.TEXT, text=part.text, font=part.font, colour=part.colour, centred=part.centred,
                          shadow=part.shadow, over_colour=part.over_colour)
        elif isinstance(part, layout.Sprite):
            widget.update(type=widgets.SPRITE, sprite=part.sprite)
        elif isinstance(part, layout.Frame):
            widget.update(type=widgets.SPRITE, sprite=f"{sprites.FRAME_SHEET}{part.width}x{part.height},0")
        elif isinstance(part, layout.Items):
            widget.update(type=widgets.INVENTORY, options=part.options, pad_x=part.pad_x, pad_y=part.pad_y)
        else:
            raise SystemExit(f"{name} is no kind of part")
        siblings.append((add(name, widget), part.x, part.y))
        if isinstance(part, layout.Sprite) and part.over:
            over = layout.Sprite("over_sprite", 0, 0, part.width, part.height, sprite=part.over)
            over.name = f"{part.name}.over_sprite"
            # The client draws a hidden layer while the mouse points at a widget that names it.
            widget["hover"] = layer(f"{name}.over", part.width, part.height, [over], hidden=True)
            siblings.append((widget["hover"], part.x, part.y))

    result[layer(interface.name, interface.width, interface.height, interface.parts)][1]["into"] = interface.into
    return result


def read_numbers(path):
    """
    The number of every name of a numbers file, removed widgets included. Stops when the file cannot be read or has a name
    or a number twice.
    """
    try:
        entries = json.loads(path.read_text("utf-8"), object_pairs_hook=list)
    except (OSError, ValueError) as error:
        raise SystemExit(f"cannot read the numbers in {path}: {error}. --renumber numbers all screens anew")
    numbers, ids = {}, set()
    for key, widget_id in entries:
        name = key[len(REMOVED):] if key.startswith(REMOVED) else key
        if name in numbers or widget_id in ids:
            raise SystemExit(f"{path} has {name} or its number {widget_id} twice")
        if not isinstance(widget_id, int) or not FIRST_ID <= widget_id <= LAST_ID:
            raise SystemExit(f"{path} gives {name} the number {widget_id}, the free ids are {FIRST_ID} to {LAST_ID}")
        numbers[name] = widget_id
        ids.add(widget_id)
    return numbers


def number_screens(screen_list, known=None):
    """
    Gives every widget its id: the one that `known` has for its name, or else the next free one. Returns the interfaces as
    lists of (name, id, widget), with ids in place of the places of children, and stops when a name or an id is used twice,
    an id is outside its range, or a known number does not fit its screen.
    """
    known = known or {}
    names, used, result = set(), set(known.values()), []
    for interface in screen_list:
        fixed = interface.first is not None
        low, high = (interface.first, LAST_ID) if fixed else (FIRST_ID, FIXED_FROM - 1)
        if fixed and not FIXED_FROM <= interface.first <= LAST_ID:
            raise SystemExit(f"{interface.name} fixes its first id at {interface.first}, which has to be {FIXED_FROM} "
                             f"to {LAST_ID}")
        listed = widgets_of(interface)
        ids = []
        for name, _ in listed:
            if name in names:
                raise SystemExit(f"the name {name} is used twice")
            names.add(name)
            widget_id = known.get(name)
            if widget_id is None:
                if fixed:
                    taken = [number for other, number in known.items() if other.split(".")[0] == interface.name]
                    taken += ids
                else:
                    taken = [number for number in used if number <= high]
                widget_id = max([low - 1] + [number for number in taken if number is not None]) + 1
                if widget_id > high:
                    raise SystemExit(f"{name} would get id {widget_id}, the free ids of {interface.name} end at {high}. "
                                     f"The client's own buttons begin at 20001")
                if widget_id in used:
                    raise SystemExit(f"id {widget_id} is used twice, {name} cannot have it")
                used.add(widget_id)
            elif not low <= widget_id <= high:
                raise SystemExit(f"the numbers file gives {name} the id {widget_id}, but its screen takes {low} to "
                                 f"{high}. --renumber numbers all screens anew")
            ids.append(widget_id)
        numbered = []
        for (name, widget), widget_id in zip(listed, ids):
            if "children" in widget:
                widget["children"] = [(ids[child], x, y) for child, x, y in widget["children"]]
            if widget.get("hover") is not None:
                widget["hover"] = ids[widget["hover"]]
            numbered.append((name, widget_id, widget))
        result.append(numbered)
    return result


def add_widgets(data, interfaces):
    """
    The widget data with the interfaces behind the ones it has. Those stay as they are, but for the ones that an interface
    goes `into`.
    """
    count, existing = widgets.decode(data)
    for numbered in interfaces:
        _, root, widget = numbered[0]
        if widget.get("into"):
            layer, x, y = widget["into"]
            data = widgets.add_child(data, layer, root, x, y)
    out = bytearray(data[2:])
    for numbered in interfaces:
        _, root, widget = numbered[0]
        # The server takes a click on a widget when the interface that it belongs to is open.
        owner = widget["into"][0] if widget.get("into") else root
        out += b"\xff\xff" + owner.to_bytes(2, "big")
        for name, widget_id, widget in numbered:
            if widget_id in existing:
                raise SystemExit(f"id {widget_id} of {name} is used twice, the cache already has it")
            out += widget_id.to_bytes(2, "big") + widgets.encode(widget)
    ids = [widget_id for numbered in interfaces for _, widget_id, _ in numbered]
    return max([count] + [widget_id + 1 for widget_id in ids]).to_bytes(2, "big") + bytes(out)


def write_archive_checked(cache, file, files):
    archive = write_archive(files)
    if len(archive) > MOST_BYTES:
        raise SystemExit(f"archive {file} is too large for the client: {len(archive)} of {MOST_BYTES} bytes")
    cache.write(0, file, archive)
    return len(archive)


def drawn_sheets(interfaces):
    """The names of the sheets that the packer draws itself and the interfaces show, each once."""
    starts = (sprites.FRAME_SHEET, sprites.SLOT_SHEET, sprites.CUT_SHEET, sprites.STONE_SHEET,
              sprites.PANEL_SHEET, sprites.ROWS_SHEET)
    names = (widget.get("sprite", "").split(",")[0] for numbered in interfaces for _, _, widget in numbered)
    return sorted({name for name in names if name.startswith(starts)})


def pack(cache, newer, sheets, interfaces, items=None):
    """
    Changes the cache in memory, with the interfaces as `number_screens` returns them. Adds the sheets, and one for each
    drawn sheet that an interface shows. `items` are the ids of the exchange, which go into the interface archive.
    Returns the sizes of the archives that it wrote, by their number.
    """
    media = read_archive(cache.read(0, MEDIA))
    for name, numbers in sheets.items():
        frames, width, height = [], 0, 0
        for number in numbers:
            content = newer.files(sprites.SPRITE_INDEX, number)
            if not content:
                raise SystemExit(f"the newer cache has no sprite {number}")
            w, h, listed = sprites.read_newer(content[0])
            width, height = max(width, w), max(height, h)
            frames.extend(listed)
        sprites.add_sheet(media, name, width, height, frames, BACKGROUND, name_hash)
    for name in drawn_sheets(interfaces):
        width, height, frame = sprites.generated(newer, name)
        sprites.add_sheet(media, name, width, height, [frame], BACKGROUND, name_hash)
    sizes = {MEDIA: write_archive_checked(cache, MEDIA, media)}
    if interfaces:
        archive = read_archive(cache.read(0, INTERFACES))
        data = name_hash("data")
        archive[data] = add_widgets(archive[data], interfaces)
        if items is not None:
            check_items(cache, items)
            archive[name_hash(LIST_FILE)] = item_list(items, interfaces)
        sizes[INTERFACES] = write_archive_checked(cache, INTERFACES, archive)
    return sizes


def write_numbers(folder, interfaces, known):
    """Writes the numbers of the interfaces, and those that `known` has for widgets which are gone."""
    numbers = {name: widget_id for numbered in interfaces for name, widget_id, _ in numbered}
    numbers.update({REMOVED + name: widget_id for name, widget_id in known.items() if name not in numbers})
    lines = ",\n".join(f"  {json.dumps(name)}: {widget_id}"
                       for name, widget_id in sorted(numbers.items(), key=lambda entry: entry[1]))
    (folder / NUMBERS_FILE).write_text(f"{{\n{lines}\n}}\n" if lines else "{}\n", encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--cache", type=Path, required=True, help="a 377 cache, as a zip or a folder")
    parser.add_argument("--newer", type=Path, required=True, help="a folder with the newer cache")
    parser.add_argument("--numbers", type=Path, required=True, help="the folder for " + NUMBERS_FILE)
    parser.add_argument("--out", type=Path, required=True, help="the zip to write")
    numbering = parser.add_mutually_exclusive_group()
    numbering.add_argument("--known", type=Path, default=KNOWN, help="the numbers to keep, by default the committed file")
    numbering.add_argument("--renumber", action="store_true",
                           help="number all screens anew, only while no released client has them")
    parser.add_argument("--test", action="store_true", help="add the test screens, which players do not get")
    arguments = parser.parse_args()
    known = {} if arguments.renumber else read_numbers(arguments.known)
    cache = ClassicCache(arguments.cache)
    # All screens are numbered, so that the file is the same with and without --test. This also checks that they fit.
    interfaces = number_screens(screens.SCREENS + screens.TEST_SCREENS, known)
    packed = interfaces if arguments.test else interfaces[:len(screens.SCREENS)]
    items = exchange_items()
    sizes = pack(cache, NewerCache(arguments.newer), screens.SHEETS, packed, items)
    cache.write_zip(arguments.out)
    write_numbers(arguments.numbers, interfaces, known)
    print(f"added {len(screens.SHEETS) + len(drawn_sheets(packed))} sprite sheets, {len(packed)} interfaces and a list "
          f"of {len(items)} exchange items in {LIST_FILE}, "
          + ", ".join(f"archive {file} has {size} of {MOST_BYTES} bytes" for file, size in sorted(sizes.items())))


if __name__ == "__main__":
    main()

"""
What the importer takes from the newer map: the names of all files `w<wave>_<name>.py` and `d<wave>_<name>.py` in this
folder, merged. The files of the surface start with w, those of the dungeons with d and come behind them. Within each the
order is that of the names, and it gives the numbers in the cache. README.md of the maps folder says what a file has.
"""
import importlib
import re
from pathlib import Path

FOLDER = Path(__file__).resolve().parent
# The file of the first areas. Those of all others also leave the objects of `sailing.py` out.
BASE = "w0_base"

# Names whose values are dictionaries. Two files may give the same key only the same value.
_TABLES = ("COASTS", "KEPT", "CLOSEST_ICONS", "CHOSEN_SHAPES", "SIZES", "REPLACED", "STAND_INS", "STAYS_CLASSIC",
           "TURNED", "OPEN_FORMS", "GATES", "LEAVES", "LEFT_OUT_ITEM_OPTIONS")
# Names whose values are dictionaries of dictionaries or sets, which are joined for each key.
_NESTED = ("OPTIONS", "KEPT_OBJECT_OPTIONS", "KEPT_NPC_OPTIONS")
_SETS = ("KEPT_ICONS", "LEFT_OUT", "LEFT_OUT_KINDS", "SCENERY", "SOLID", "LEFT_OUT_OBJECT_OPTIONS", "SCRIPTED",
         "LEFT_OUT_OPTIONS", "WALLS_WITH_FLOOR", "SPAWNED")


def _is_dungeon(file):
    return file.startswith("d")


def _add(table, key, value, name, file):
    if table.setdefault(key, value) != value:
        raise SystemExit(f"{file}.py gives {name}[{key!r}] another value than an earlier file")


def _load():
    merged = {name: {} for name in ("AREAS",) + _TABLES + _NESTED}
    merged.update((name, set()) for name in _SETS)
    files, squares, parts = {}, {}, {}
    for path in sorted(FOLDER.glob("*.py"), key=lambda path: (_is_dungeon(path.stem), path.stem)):
        file = path.stem
        if file == "__init__":
            continue
        if not re.fullmatch(r"[wd]\d_\w+", file):
            raise SystemExit(f"{path.name} has to be called w<wave>_<name>.py or d<wave>_<name>.py, "
                             "or it has no place in the order")
        module = importlib.import_module(f"{__name__}.{file}")
        names = [name for name in vars(module) if re.fullmatch(r"[A-Z][A-Z_]+", name) and name != "OPEN_SEA"]
        unknown = [name for name in names if name not in merged and name != "PARTS"]
        if unknown:
            raise SystemExit(f"{path.name} has unknown names: {', '.join(unknown)}")
        for area, placed in getattr(module, "AREAS", {}).items():
            for square in placed:
                if squares.setdefault(square, area) != area:
                    raise SystemExit(f"square {square} is in the areas {squares[square]} and {area}")
        parts[file] = getattr(module, "PARTS", {})
        for square, rectangles in parts[file].items():
            for rectangle in rectangles:
                west, south, east, north = rectangle
                if not (0 <= west <= east <= 63 and 0 <= south <= north <= 63):
                    raise SystemExit(f"{path.name}: {rectangle} is no rectangle within square {square}, "
                                     "give tiles modulo 64")
        for name in [name for name in names if name != "PARTS"]:
            value = getattr(module, name)
            if name == "AREAS":
                for square in (square for placed in value.values() for square in placed):
                    if any(square in rectangles for rectangles in parts.values() if rectangles is not parts[file]):
                        raise SystemExit(f"{path.name} takes square {square} whole and would drop the part that an "
                                         "earlier file takes of it")
                for area, placed in value.items():
                    if area in merged[name]:
                        raise SystemExit(f"the area {area} is in two files")
                    merged[name][area] = placed
            elif name in _TABLES:
                for key, entry in value.items():
                    _add(merged[name], key, entry, name, file)
            elif name in _NESTED:
                for key, entry in value.items():
                    if isinstance(entry, dict):
                        for inner, text in entry.items():
                            _add(merged[name].setdefault(key, {}), inner, text, f"{name}[{key!r}]", file)
                    else:
                        merged[name].setdefault(key, set()).update(entry)
            else:
                merged[name] |= set(value)
        files[file] = tuple(getattr(module, "AREAS", {}))
    return merged, files, parts


_MERGED, _FILES, _PARTS = _load()
AREAS = _MERGED["AREAS"]
COASTS, KEPT = _MERGED["COASTS"], _MERGED["KEPT"]
CLOSEST_ICONS, KEPT_ICONS = _MERGED["CLOSEST_ICONS"], _MERGED["KEPT_ICONS"]
CHOSEN_SHAPES, SIZES, OPTIONS = _MERGED["CHOSEN_SHAPES"], _MERGED["SIZES"], _MERGED["OPTIONS"]
LEFT_OUT, LEFT_OUT_KINDS, REPLACED = _MERGED["LEFT_OUT"], _MERGED["LEFT_OUT_KINDS"], _MERGED["REPLACED"]
STAND_INS, STAYS_CLASSIC = _MERGED["STAND_INS"], _MERGED["STAYS_CLASSIC"]
TURNED = _MERGED["TURNED"]
SCENERY, SCRIPTED, SOLID = _MERGED["SCENERY"], _MERGED["SCRIPTED"], _MERGED["SOLID"]
OPEN_FORMS, GATES, LEAVES = _MERGED["OPEN_FORMS"], _MERGED["GATES"], _MERGED["LEAVES"]
WALLS_WITH_FLOOR, SPAWNED = _MERGED["WALLS_WITH_FLOOR"], _MERGED["SPAWNED"]
LEFT_OUT_OPTIONS, LEFT_OUT_OBJECT_OPTIONS = _MERGED["LEFT_OUT_OPTIONS"], _MERGED["LEFT_OUT_OBJECT_OPTIONS"]
LEFT_OUT_ITEM_OPTIONS = _MERGED["LEFT_OUT_ITEM_OPTIONS"]
KEPT_OBJECT_OPTIONS, KEPT_NPC_OPTIONS = _MERGED["KEPT_OBJECT_OPTIONS"], _MERGED["KEPT_NPC_OPTIONS"]
BASE_AREAS = _FILES[BASE]


def jobs(areas, dungeons):
    """
    What to import of the surface or of the dungeons, in the order of the files: the areas of each file, followed by the rectangles that it takes out of
    single squares (`PARTS`). Gives the name of an area or file, its squares, and whether they are rectangles.
    """
    for file, own in _FILES.items():
        if _is_dungeon(file) != dungeons:
            continue
        chosen = [area for area in own if area in areas]
        for area in chosen:
            yield area, AREAS[area], False
        if _PARTS[file] and (chosen or not own):
            yield file, _PARTS[file], True


def area_lists(kind, areas, dungeons):
    """
    The files `<file of an area>.<kind>.txt` of the given areas of the surface or of the dungeons, in the order of the
    areas. Those of a file that has no
    squares of its own always count.
    """
    for path in FOLDER.glob(f"*.{kind}.txt"):
        if path.name.split(".")[0] not in _FILES:
            raise SystemExit(f"{path.name} has no {path.name.split('.')[0]}.py beside it")
    paths = [FOLDER / f"{file}.{kind}.txt" for file, own in _FILES.items()
             if _is_dungeon(file) == dungeons and (not own or set(own) & set(areas))]
    return [path for path in paths if path.is_file()]

"""
What the importer takes from the newer map: the names of all files `w<wave>_<name>.py` in this folder, merged. The order of
the files is that of their names, and it gives the numbers in the cache. README.md of the maps folder says what a file has.
"""
import importlib
import re
from pathlib import Path

FOLDER = Path(__file__).resolve().parent
# The file of the first areas. Those of all others also leave the objects of `sailing.py` out.
BASE = "w0_base"

# Names whose values are dictionaries. Two files may give the same key only the same value.
_TABLES = ("COASTS", "KEPT", "CLOSEST_ICONS", "CHOSEN_SHAPES", "SIZES", "REPLACED", "STAND_INS", "STAYS_CLASSIC",
           "OPEN_FORMS", "GATES", "LEAVES", "LEFT_OUT_ITEM_OPTIONS")
# Names whose values are dictionaries of dictionaries or sets, which are joined for each key.
_NESTED = ("OPTIONS", "KEPT_OBJECT_OPTIONS", "KEPT_NPC_OPTIONS")
_SETS = ("KEPT_ICONS", "LEFT_OUT", "LEFT_OUT_KINDS", "SCENERY", "LEFT_OUT_OBJECT_OPTIONS", "SCRIPTED",
         "LEFT_OUT_OPTIONS", "WALLS_WITH_FLOOR")


def _add(table, key, value, name, file):
    if table.setdefault(key, value) != value:
        raise SystemExit(f"{file}.py gives {name}[{key!r}] another value than an earlier file")


def _load():
    merged = {name: {} for name in ("AREAS",) + _TABLES + _NESTED}
    merged.update((name, set()) for name in _SETS)
    files, squares = {}, {}
    for path in sorted(FOLDER.glob("*.py")):
        file = path.stem
        if file == "__init__":
            continue
        if not re.fullmatch(r"w\d_\w+", file):
            raise SystemExit(f"{path.name} has to be called w<wave>_<name>.py, or it has no place in the order")
        module = importlib.import_module(f"{__name__}.{file}")
        names = [name for name in vars(module) if re.fullmatch(r"[A-Z][A-Z_]+", name) and name != "OPEN_SEA"]
        unknown = [name for name in names if name not in merged]
        if unknown:
            raise SystemExit(f"{path.name} has unknown names: {', '.join(unknown)}")
        for area, placed in getattr(module, "AREAS", {}).items():
            for square in placed:
                if squares.setdefault(square, area) != area:
                    raise SystemExit(f"square {square} is in the areas {squares[square]} and {area}")
        for name in names:
            value = getattr(module, name)
            if name == "AREAS":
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
    return merged, files


_MERGED, _FILES = _load()
AREAS = _MERGED["AREAS"]
COASTS, KEPT = _MERGED["COASTS"], _MERGED["KEPT"]
CLOSEST_ICONS, KEPT_ICONS = _MERGED["CLOSEST_ICONS"], _MERGED["KEPT_ICONS"]
CHOSEN_SHAPES, SIZES, OPTIONS = _MERGED["CHOSEN_SHAPES"], _MERGED["SIZES"], _MERGED["OPTIONS"]
LEFT_OUT, LEFT_OUT_KINDS, REPLACED = _MERGED["LEFT_OUT"], _MERGED["LEFT_OUT_KINDS"], _MERGED["REPLACED"]
STAND_INS, STAYS_CLASSIC = _MERGED["STAND_INS"], _MERGED["STAYS_CLASSIC"]
SCENERY, SCRIPTED = _MERGED["SCENERY"], _MERGED["SCRIPTED"]
OPEN_FORMS, GATES, LEAVES = _MERGED["OPEN_FORMS"], _MERGED["GATES"], _MERGED["LEAVES"]
WALLS_WITH_FLOOR = _MERGED["WALLS_WITH_FLOOR"]
LEFT_OUT_OPTIONS, LEFT_OUT_OBJECT_OPTIONS = _MERGED["LEFT_OUT_OPTIONS"], _MERGED["LEFT_OUT_OBJECT_OPTIONS"]
LEFT_OUT_ITEM_OPTIONS = _MERGED["LEFT_OUT_ITEM_OPTIONS"]
KEPT_OBJECT_OPTIONS, KEPT_NPC_OPTIONS = _MERGED["KEPT_OBJECT_OPTIONS"], _MERGED["KEPT_NPC_OPTIONS"]
BASE_AREAS = _FILES[BASE]


def area_lists(kind, areas):
    """
    The files `<file of an area>.<kind>.txt` of the given areas, in the order of the areas. Those of a file that has no
    squares of its own always count.
    """
    for path in FOLDER.glob(f"*.{kind}.txt"):
        if path.name.split(".")[0] not in _FILES:
            raise SystemExit(f"{path.name} has no {path.name.split('.')[0]}.py beside it")
    paths = [FOLDER / f"{file}.{kind}.txt" for file, own in _FILES.items() if not own or set(own) & set(areas)]
    return [path for path in paths if path.is_file()]

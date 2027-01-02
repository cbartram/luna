"""
Adds map squares, NPCs, graphics and animations of a newer Old School cache to a revision 377 cache, for the server and the client alike.

    python -I data/tools/maps/import_maps.py --classic luna-cache.zip --newer cache/ --out luna-cache-maps.zip

Neither input is changed. See README.md in this folder.
"""
import argparse
import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))

from areas import (AREAS, BASE_AREAS, CHOSEN_SHAPES, CLOSEST_ICONS, COASTS, GATES, KEPT, KEPT_ICONS,  # noqa: E402
                   KEPT_NPC_OPTIONS, KEPT_OBJECT_OPTIONS, LEAVES, LEFT_OUT, LEFT_OUT_ITEM_OPTIONS, LEFT_OUT_KINDS,
                   LEFT_OUT_OBJECT_OPTIONS, LEFT_OUT_OPTIONS, OPEN_FORMS, OPTIONS, REPLACED, SCENERY, SCRIPTED, SIZES,
                   SOLID, SPAWNED, STAND_INS, STAYS_CLASSIC, TURNED, WALLS_WITH_FLOOR, area_lists, jobs)
from cache_files import ClassicCache, NewerCache, VersionList, name_hash, read_archive, u16, write_archive  # noqa: E402
from definitions import Animations, Floors, Graphics, Items, Npcs, Objects, add_collect  # noqa: E402
from models import convert  # noqa: E402
from sailing import SAILING  # noqa: E402
from sounds import Sounds  # noqa: E402
from terrain import (BLOCKED, BRIDGE, OPEN_SEA, open_sea, read_ground, read_objects, write_ground,  # noqa: E402
                     write_objects)

# The client unpacks a file into a buffer of this many bytes.
MOST_BYTES = 65000
# The NPCs that keep a bank without being called a banker: Emerald Benedict, TzHaar-Ket-Zuh, Gundai of the Mage Arena, and
# Yusuf of Corsair Cove and Magnus Gram of Jatizso, who are newer ones.
#
# Others whose scripts open the bank get no "Collect":
# * Fadli (958), the open chest of the Duel Arena (3194), the Culinaromancer's chest (12309) and Arnold Lydspor (3824)
#   have "Buy", "Shut", "Buy-items" and "Bank" in its place.
# * Cornelius (3569) and Shantay (836) have no "Collect" in Old School either.
CLASSIC_BANKERS, NEWER_BANKERS = (2271, 2619, 902), (7994, 6512)
# The largest file that the client reads from its cache, `FileStore` in its client.java.
MOST_CONFIG_BYTES = 2_000_000
# The newer NPC that marks a death, whose look and options the grave of a player gets as an object.
GRAVE_NPC = 9856
# The 377 items that get the look of the newer game: the Phoenix crossbow and the Crossbow. The newer animations of
# crossbows hold the newer models upright and the 377 one on its side.
RESTYLED_ITEMS = (767, 837)
GROUND_DECORATION = 22
STRAIGHT_WALL, DIAGONAL_WALL = 0, 9


def convert_ground(tiles, floors, classic=None, within=None):
    """
    Changes newer tiles to 377 ones. Boats sail on the newer sea, so its tiles are not marked as blocked there, and a
    player would walk on the water. A tile under a bridge or a pier stays as it is, because the walkable one is above.
    So does the edge of a bank that is open on the 377 map too, whose tiles are given for a replaced square.
    Only the tiles of the rectangles in within are changed, if it is given.
    """
    for (plane, x, y), tile in tiles.items():
        if within is not None and not inside(within, x, y):
            continue
        bridged = plane == 0 and tiles[1, x, y].flags & BRIDGE
        bank = classic is not None and not (tile.flags | classic[plane, x, y].flags) & BLOCKED
        if floors.is_water(tile.overlay) and not bridged and not bank:
            tile.flags |= BLOCKED
        tile.overlay = floors.overlay(tile.overlay)
        tile.underlay = floors.underlay(tile.underlay)


def lay_floor_in_walls(tiles):
    """Gives ground without a floor the one of the storey above it, unless that is a bridge."""
    for (plane, x, y), tile in tiles.items():
        above = tiles[1, x, y]
        if plane == 0 and not tile.overlay and not tile.underlay and above.overlay and not above.flags & BRIDGE:
            tile.overlay, tile.shape = above.overlay, above.shape


def inside(rectangles, x, y):
    return any(west <= x <= east and south <= y <= north for west, south, east, north in rectangles)


def write_numbers(folder, objects, doors, scripted):
    """
    Writes the 377 numbers that the server needs: the new doors in the form of its own door files, and the objects that
    its scripts name by their newer numbers.
    """
    lists = {"imported_doors.json": [], "imported_double_doors.json": [], "imported_gates.json": []}
    for newer, closed in sorted(doors.items()):
        door = {"closed": closed, "open": objects.open_door(newer)}
        if newer in GATES:
            door.update(side=GATES[newer], open_sound="GATE_OPEN", close_sound="GATE_CLOSE")
            lists["imported_gates.json"].append(door)
        elif newer in LEAVES:
            door["side"] = LEAVES[newer]
            lists["imported_double_doors.json"].append(door)
        else:
            lists["imported_doors.json"].append(door)
    for name, entries in lists.items():
        lines = ",\n".join("  " + json.dumps(entry) for entry in entries)
        (folder / "doors" / name).write_text(f"[\n{lines}\n]\n" if lines else "[]\n", encoding="utf-8", newline="\n")
    write_json(folder / "imported_objects.json", scripted)


def write_json(path, numbers):
    lines = ",\n".join(f'  "{newer}": {number}' for newer, number in sorted(numbers.items()))
    path.write_text(f"{{\n{lines}\n}}\n", encoding="utf-8", newline="\n")


def import_npcs(paths, npcs, listed):
    """
    Adds the NPCs of the lists, in their order. A line has the newer number of an NPC and then those of the animations
    that the server plays for it. shape=, stand= and walk= override what the definition says, without= takes an option off
    it and less= a model. The rest behind # is a remark. Two lists may have the same line, which adds the NPC once, also
    over several calls with the same listed.
    """
    for path in paths:
        own = set()
        for line in path.read_text(encoding="utf-8").splitlines():
            words = line.split("#")[0].split()
            if not words:
                continue
            choices = {name: int(value) for name, value in (word.split("=") for word in words if "=" in word)}
            newer, *extra = (int(word) for word in words if "=" not in word)
            if newer in own:
                raise SystemExit(f"NPC {newer} is in {path.name} twice")
            own.add(newer)
            if newer in listed:
                if listed[newer] != (extra, choices):
                    raise SystemExit(f"NPC {newer} has another line in {path.name} than in an earlier list")
                continue
            listed[newer] = extra, dict(choices)
            if newer not in npcs.newer:
                raise SystemExit(f"the newer cache has no NPC {newer}")
            npcs.add(newer, extra, choices.pop("shape", None), choices.pop("stand", None), choices.pop("walk", None),
                     choices.pop("without", None), choices.pop("less", None))
            if choices:
                raise SystemExit(f"NPC {newer} in {path.name} has unknown words: {', '.join(choices)}")


def read_list(path):
    """The numbers of a list, in its order. A line has the newer number, and a remark behind #."""
    lines = path.read_text(encoding="utf-8").splitlines()
    listed = [int(word) for line in lines for word in line.split("#")[0].split()]
    if len(listed) != len(set(listed)):
        raise SystemExit(f"{path.name} has a number twice")
    return listed


def read_graphics(path):
    """
    The graphics of a list, as those before and those behind the player animations. A line that ends with "late" belongs
    to the second ones, whose animations are numbered behind those of the players. Only the last lines can have it.
    """
    lines = [line.split("#")[0].split() for line in path.read_text(encoding="utf-8").splitlines()]
    words = [line for line in lines if line]
    late = [len(line) > 1 and line[1] == "late" for line in words]
    listed = [int(line[0]) for line in words]
    if len(listed) != len(set(listed)) or late != sorted(late):
        raise SystemExit(f"{path.name} has a number twice, or a line without \"late\" behind one with it")
    first = late.count(False)
    return listed[:first], listed[first:]


def joined(lists):
    """The numbers of several lists, in their order, each of them once."""
    return list(dict.fromkeys(number for numbers in lists for number in numbers))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--classic", required=True, help="the 377 cache, a zip or a folder")
    parser.add_argument("--newer", required=True, help="folder with main_file_cache.dat2 of the newer cache")
    parser.add_argument("--out", required=True, help="the zip to write")
    parser.add_argument("--numbers", default=Path(__file__).resolve().parents[2] / "game" / "world", type=Path,
                        help="folder for the numbers that the server needs, data/game/world by default")
    parser.add_argument("--npcs", default=Path(__file__).resolve().parent / "npcs.txt", type=Path,
                        help="the list of NPCs to add, npcs.txt in this folder by default")
    parser.add_argument("--graphics", default=Path(__file__).resolve().parent / "graphics.txt", type=Path,
                        help="the list of graphics to add, graphics.txt in this folder by default")
    parser.add_argument("--animations", default=Path(__file__).resolve().parent / "animations.txt", type=Path,
                        help="the list of player animations to add, animations.txt in this folder by default")
    parser.add_argument("--items", default=Path(__file__).resolve().parent / "items.txt", type=Path,
                        help="the list of items that players can own, items.txt in this folder by default")
    parser.add_argument("--sounds", default=Path(__file__).resolve().parent / "sounds.txt", type=Path,
                        help="list of the newer sounds to add")
    parser.add_argument("--only", nargs="*", choices=AREAS, help="areas to add, all of them by default")
    parser.add_argument("--without-exchange", action="store_true",
                        help="leave out the options of the Grand Exchange, as the versions of the cache before 3.1 do")
    parser.add_argument("--without-items", action="store_true",
                        help="leave out the items of items.txt, as the 2.0 versions of the cache do")
    parser.add_argument("--without-charge-options", action="store_true",
                        help="leave out the options Check and Uncharge of items, as the versions of the cache before 4.0.1 do")
    parser.add_argument("--without-new-looks", action="store_true",
                        help="keep the look of all 377 items and leave the mark of item models out, as the versions of "
                             "the cache before 15.0 do")
    parser.add_argument("--without-grave", action="store_true",
                        help="leave out the grave of players, as the versions of the cache before 4.1 do")
    arguments = parser.parse_args()
    if arguments.only and arguments.numbers == parser.get_default("numbers"):
        parser.error("--only needs --numbers, because the server does not start with the numbers of only some areas")

    classic, newer = ClassicCache(arguments.classic), NewerCache(arguments.newer)
    versions = VersionList(classic)
    config = read_archive(classic.read(0, 2))
    present = versions.squares()

    used = set()
    for terrain, _ in present.values():
        for tile in read_ground(classic.unpacked(classic.MAPS, terrain), 1).values():
            used |= {tile.overlay, tile.underlay}
    # A texture definition holds its average colour in the form that faces have theirs in.
    colours = {texture: u16(content, 2) for texture, content in newer.files(9, 0).items()}
    floors = Floors(config[name_hash("flo.dat")], used, newer, colours)
    animations = Animations(config[name_hash("seq.dat")], newer, versions)
    objects = Objects(config, newer, animations, versions, convert, colours, CLOSEST_ICONS, SIZES, OPTIONS, STAND_INS,
                      SCENERY, LEFT_OUT_OBJECT_OPTIONS, OPEN_FORMS,
                      {} if arguments.without_exchange else KEPT_OBJECT_OPTIONS, SOLID)

    placed, doors, scripted = 0, {}, {}
    # The 377 objects on the map that keep their look, on the parts that stay as they are and on the new ones.
    kept_numbers = set()
    dropped, kinds, icons = Counter(), Counter(), Counter()
    replacing = set()
    # A line of the report for each area.
    costs = []

    def convert_objects(things, square_x, square_y, area, wanted):
        """The newer objects of a square that wanted accepts by their tile, as those to write."""
        standing = []
        for number, dx, dy, plane, kind, rotation in things:
            if not wanted(dx, dy):
                continue
            x, y = square_x << 6 | dx, square_y << 6 | dy
            if (number, x, y, plane) in LEFT_OUT or number in LEFT_OUT_KINDS:
                continue
            if number in SAILING and area not in BASE_AREAS:
                continue
            if number in STAYS_CLASSIC:
                standing.append((STAYS_CLASSIC[number], dx, dy, plane, kind, rotation))
                kept_numbers.add(STAYS_CLASSIC[number])
                continue
            chosen = objects.standing(number, CHOSEN_SHAPES)
            if chosen is None:
                dropped[number] += 1
                continue
            added = objects.number(chosen, kind == GROUND_DECORATION)
            if added is None:
                dropped[number] += 1
                continue
            element = None if objects.keeps_classic(chosen) else objects.shape(chosen).icon
            if element is not None and objects.icons.number(element) is None:
                icons[objects.icons.pictures.get(element)] += 1
            new_look = not objects.keeps_classic(chosen) and chosen not in STAND_INS
            if new_look and chosen not in SCRIPTED and objects.shape(chosen).is_closed_door(kind):
                # The server swings straight walls, and diagonal ones if they are single doors.
                if kind != STRAIGHT_WALL and (kind != DIAGONAL_WALL or chosen in LEAVES):
                    raise SystemExit(f"the server cannot open door {chosen} of type {kind}")
                doors[chosen] = added
            if chosen in SCRIPTED and scripted.setdefault(chosen, added) != added:
                raise SystemExit(f"object {chosen} has two numbers")
            place = number, x, y, plane
            rotation = (rotation + TURNED.get(number, 0)) & 3
            if place in REPLACED:
                replacing.add(place)
                if REPLACED[place] is None:
                    continue
                added = objects.number(REPLACED[place], kind == GROUND_DECORATION)
            standing.append((added, dx, dy, plane, kind, rotation))
            if added < objects.classic_count and chosen not in STAND_INS:
                kept_numbers.add(added)
        return standing

    def keep_icons(standing, replaced, wanted):
        """Puts the quest icons of the 377 square back, on the tiles that wanted accepts."""
        marks = [thing for thing in read_objects(classic.unpacked(classic.MAPS, replaced[1]))
                 if objects.classic_shape(thing[0]).icon in KEPT_ICONS and wanted(*thing[1:3])]
        places = {thing[1:5] for thing in marks}
        kept_numbers.update(thing[0] for thing in marks)
        return [thing for thing in standing if thing[1:5] not in places] + marks

    npcs = Npcs(config, newer, animations, objects.model, LEFT_OUT_OPTIONS,
                {} if arguments.without_exchange else KEPT_NPC_OPTIONS)
    graphics = Graphics(config[name_hash("spotanim.dat")], newer, animations, objects.model)
    items = Items(config, newer, objects.model, Items.CHARGE_OPTIONS if arguments.without_charge_options else (),
                  LEFT_OUT_ITEM_OPTIONS)
    areas = arguments.only or AREAS
    listed, held = {}, set()
    # The surface first and the dungeons behind it, each with everything that gets a number: objects with their open
    # doors, NPCs, graphics and animations. So a new dungeon changes none of the numbers of the surface.
    for dungeons in (False, True):
        for area, squares, partial in jobs(areas, dungeons):
            before = objects.count, len(objects.data), floors.added, len(objects.models), placed
            largest = 0
            for (x, y), source in squares.items():
                square = x << 8 | y
                if partial:
                    # Only the rectangles come from the newer map, into the square as it is by now.
                    files, replaced, current = newer.files(5, square), present.get(square), versions.squares().get(square)
                    if not files or not current:
                        raise SystemExit(f"{area}: a part needs square {x},{y} on both maps, else it is a whole square")
                    ground = read_ground(files[0], 2)
                    convert_ground(ground, floors, replaced and read_ground(classic.unpacked(classic.MAPS, replaced[0]), 1),
                                   source)
                    base = read_ground(classic.unpacked(classic.MAPS, current[0]), 1)
                    base.update((at, tile) for at, tile in ground.items() if inside(source, *at[1:]))
                    ground = base
                    standing = [thing for thing in read_objects(classic.unpacked(classic.MAPS, current[1]))
                                if not inside(source, *thing[1:3])]
                    if current == replaced:
                        kept_numbers.update(number for number, *_ in standing)
                    standing += convert_objects(read_objects(files[1]), x, y, area, lambda dx, dy: inside(source, dx, dy))
                    if replaced:
                        standing = keep_icons(standing, replaced, lambda dx, dy: inside(source, dx, dy))
                elif source is OPEN_SEA:
                    ground, standing, replaced = open_sea(floors.water), [], present.get(square)
                else:
                    files = newer.files(5, source[0] << 8 | source[1])
                    if not files:
                        raise SystemExit(f"the newer cache has no square {source}")
                    ground, replaced = read_ground(files[0], 2), present.get(square)
                    convert_ground(ground, floors, replaced and read_ground(classic.unpacked(classic.MAPS, replaced[0]), 1))
                    if area in WALLS_WITH_FLOOR:
                        lay_floor_in_walls(ground)
                    coast, kept = COASTS.get((x, y), [(0, 0, 63, 63)]), KEPT.get((x, y), [])
                    if (x, y) in COASTS:
                        water = open_sea(floors.water)
                        for plane, tile_x, tile_y in ground:
                            if not inside(coast, tile_x, tile_y):
                                ground[plane, tile_x, tile_y] = water[plane, tile_x, tile_y]
                    standing = []
                    if kept:
                        terrain, scenery = (classic.unpacked(classic.MAPS, file) for file in present[square])
                        ground.update((at, tile) for at, tile in read_ground(terrain, 1).items() if inside(kept, *at[1:]))
                        standing = [thing for thing in read_objects(scenery) if inside(kept, *thing[1:3])]
                        kept_numbers.update(number for number, *_ in standing)
                    standing += convert_objects(read_objects(files[1]), x, y, area,
                                                lambda dx, dy: inside(coast, dx, dy) and not inside(kept, dx, dy))
                    if replaced:
                        standing = keep_icons(standing, replaced, lambda dx, dy: not inside(kept, dx, dy))
                ground, scenery = write_ground(ground), write_objects(standing)
                largest = max(largest, len(ground), len(scenery))
                if max(len(ground), len(scenery)) > MOST_BYTES:
                    raise SystemExit(f"square {x},{y} is too large for the client: {len(ground)} and {len(scenery)} bytes")
                versions.set_square(square, versions.add(classic.MAPS, ground), versions.add(classic.MAPS, scenery))
                placed += len(standing)
                kinds["part" if partial else "replaced" if square in present else "added"] += 1
            costs.append(f"{area}: {len(squares)} {'parts' if partial else 'squares'}, {placed - before[4]} objects placed, "
                         f"{objects.count - before[0]} object definitions of {len(objects.data) - before[1]} bytes, "
                         f"{floors.added - before[2]} floors, {len(objects.models) - before[3]} models, "
                         f"largest square file {largest} bytes")

        for newer_door in sorted(doors):
            objects.open_door(newer_door)
        first = [] if dungeons else [arguments.npcs]
        import_npcs(first + area_lists("npcs", areas, dungeons), npcs, listed)
        area_graphics = joined(sum(read_graphics(path), []) for path in area_lists("graphics", areas, dungeons))
        player_animations = [read_list(path) for path in area_lists("animations", areas, dungeons)]
        if dungeons:
            graphics.add([number for number in area_graphics if number not in graphics.numbers])
        else:
            grave = {} if arguments.without_grave else {GRAVE_NPC: objects.grave(GRAVE_NPC)}
            early_graphics, late_graphics = read_graphics(arguments.graphics)
            late_graphics += [number for number in area_graphics if number not in early_graphics + late_graphics]
            graphics.add(early_graphics)
            if not arguments.without_items:
                items.own(read_list(arguments.items))
                items.show_stacks()
            if not arguments.without_new_looks:
                items.restyle(RESTYLED_ITEMS)
                versions.show_on_interfaces(items.pictures)
            player_animations.insert(0, read_list(arguments.animations))
        # A dungeon may list an animation that the surface has for players already.
        for animation in joined(player_animations):
            if animation not in held:
                animations.player(animation, items.number)
                held.add(animation)
        if not dungeons:
            graphics.add(late_graphics)

    untouched = [files[1] for square, files in versions.squares().items() if present.get(square) == files]
    for scenery in untouched:
        kept_numbers.update(number for number, *_ in read_objects(classic.unpacked(classic.MAPS, scenery)))
    if spread := kept_numbers & objects.taken_over.keys():
        raise SystemExit(f"377 numbers in STAND_INS are still on other parts of the map: {sorted(spread)}")
    for spawned in sorted(SPAWNED):
        scripted[spawned] = objects.number(spawned, False)
        if scripted[spawned] is None:
            raise SystemExit(f"the client cannot draw object {spawned}")
    missing = SCRIPTED - scripted.keys()
    if missing and not arguments.only:
        raise SystemExit(f"scripts need objects that are not on the map: {sorted(missing)}")
    unfound = REPLACED.keys() - replacing
    if unfound and not arguments.only:
        raise SystemExit(f"objects to replace are not on the map: {sorted(unfound)}")
    write_numbers(arguments.numbers, objects, doors, scripted)
    write_json(arguments.numbers / "imported_npcs.json", npcs.numbers)
    write_json(arguments.numbers / "imported_grave.json", grave)
    write_json(arguments.numbers / "imported_graphics.json", graphics.numbers)
    write_json(arguments.numbers / "imported_animations.json",
               {key[0]: number for key, number in animations.numbers.items()
                if isinstance(key, tuple) and number is not None})

    config[name_hash("seq.dat")] = animations.write()
    config[name_hash("spotanim.dat")] = graphics.write()
    config[name_hash("flo.dat")] = floors.write()
    config[name_hash("loc.dat")], config[name_hash("loc.idx")] = objects.write()
    config[name_hash("obj.dat")], config[name_hash("obj.idx")] = bytes(items.data), bytes(items.index)
    config[name_hash("npc.dat")], config[name_hash("npc.idx")] = bytes(npcs.data), bytes(npcs.index)
    if not arguments.without_exchange:
        bankers = CLASSIC_BANKERS + tuple(npcs.numbers[banker] for banker in NEWER_BANKERS if banker in npcs.numbers)
        for kind, people in (("loc", False), ("npc", True)):
            data, index = name_hash(kind + ".dat"), name_hash(kind + ".idx")
            config[data], config[index] = add_collect(config[data], config[index], people, bankers)
    config_archive = write_archive(config)
    if len(config_archive) > MOST_CONFIG_BYTES:
        raise SystemExit(f"the definitions are too large for the client: {len(config_archive)} bytes")
    classic.write(0, 2, config_archive)
    sounds = Sounds(classic, newer)
    sounds.add(read_list(arguments.sounds))
    sounds.save()
    versions.save()
    classic.write_zip(arguments.out)

    print(f"{kinds['added']} squares added, {kinds['replaced']} replaced and {kinds['part']} changed in part, "
          f"with {placed} objects")
    print(f"new definitions: {objects.count - objects.classic_count} objects, {len(objects.models) - len(objects.too_large)} models, "
          f"{sum(value is not None for value in animations.numbers.values())} of {len(animations.numbers)} animations, "
          f"{floors.added} floors")
    print(f"{sum(dropped.values())} objects left out: nothing to see for a new player, no model, or one of the "
          f"{len(objects.too_large)} models that are too large for the client")
    print(f"{sum(icons.values())} minimap icons left out, because Luna has nothing like them. By sprite: "
          + ", ".join(f"{sprite} x{count}" for sprite, count in sorted(icons.items(), key=str)))
    print(f"{len(doors)} kinds of new doors and {len(scripted)} objects with scripts, numbers in {arguments.numbers}")
    print(f"{len(npcs.numbers)} NPCs added, from number {npcs.classic_count} on, {len(graphics.numbers)} graphics, and "
          f"{len(items.numbers)} item(s) for players and their hands")
    for models, skin in animations.skins.values():
        print(f"models {models} moved by bones: {skin.total / max(1, skin.measured):.1f} units from their place on "
              f"average and {skin.furthest:.0f} at most")
    for problem in npcs.problems:
        print("  " + problem)
    print(f"{objects.count} object numbers of {objects.LIMIT}, {len(floors.floors)} floors of {floors.LIMIT}, "
          f"{npcs.count} NPC numbers of {npcs.LIMIT}")
    for line in costs:
        print("  " + line)
    print(f"the definitions take {len(config_archive)} of the {MOST_CONFIG_BYTES} bytes that the client reads")
    print("sha256", hashlib.sha256(Path(arguments.out).read_bytes()).hexdigest(), arguments.out)


if __name__ == "__main__":
    main()

"""
Draws one floor of a rectangle of the map from built caches side by side, by default the 377 cache on the left and the
trial cache on the right. It reads what the player gets, with the stand-ins and the parts that are kept.

    python -I data/tools/maps/render.py out.png 43,153                    one square
    python -I data/tools/maps/render.py out.png 43,152,45,154             the squares from the first to the last
    python -I data/tools/maps/render.py out.png 2880,9760,2943,9823       the tiles of a rectangle
    python -I data/tools/maps/render.py out.png 27,82 --plane 1
    python -I data/tools/maps/render.py out.png 43,153 --cache a.zip b.zip c.zip

Walls are white, and red if they have an option. Other objects with options have a yellow frame, the rest a black one.
A floor without a colour of its own shows its minimap colour, and black ground has no floor.
"""
import argparse
import struct
import sys
import zlib
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))

from cache_files import ClassicCache, VersionList, name_hash, read_archive, u16  # noqa: E402
from definitions import Floors, Reader, read_classic_object  # noqa: E402
from terrain import BRIDGE, read_ground, read_objects  # noqa: E402

ROOT = Path(__file__).resolve().parents[3]
CACHES = [ROOT / "build" / "cache-inputs" / "classic.zip", ROOT / "build" / "luna-cache-trial.zip"]
EMPTY, BETWEEN = (20, 20, 30), (255, 0, 0)
WHITE, RED, YELLOW, BLACK = (255, 255, 255), (255, 60, 60), (255, 220, 60), (0, 0, 0)
NO_COLOUR = 0xff00ff


class Map:
    """The floors, objects and squares of a cache in the 377 format."""

    def __init__(self, path):
        self.cache = ClassicCache(path)
        config = read_archive(self.cache.read(0, 2))
        self.squares = VersionList(self.cache).squares()
        data = config[name_hash("flo.dat")]
        reader = Reader(data)
        self.floors = [Floors._read(reader, b"\n") for _ in range(reader.take(2))]
        self.data, index = config[name_hash("loc.dat")], config[name_hash("loc.idx")]
        self.offsets, at = [], 2
        for i in range(u16(index, 0)):
            self.offsets.append(at)
            at += u16(index, 2 + i * 2)
        self.offsets.append(at)
        self.shapes = {}

    def shape(self, number):
        if number not in self.shapes:
            self.shapes[number] = read_classic_object(self.data[self.offsets[number]:self.offsets[number + 1]])
        return self.shapes[number]

    def colour(self, number):
        floor = self.floors[number - 1]
        if floor["texture"] == Floors.WATER:
            return 60, 90, 170
        colour = floor["colour"]
        if colour == NO_COLOUR:
            colour = floor["map"]
        if colour is None:
            return None
        return colour >> 16, colour >> 8 & 255, colour & 255


class Picture:
    def __init__(self, width, height, pixels):
        self.width, self.height, self.pixels = width, height, pixels
        self.rows = [bytearray(bytes(EMPTY) * width * pixels) for _ in range(height * pixels)]

    def fill(self, left, top, right, bottom, colour):
        """The pixels from the first corner to the last, both included."""
        left, right = max(left, 0), min(right, self.width * self.pixels - 1)
        if right < left:
            return
        for row in self.rows[max(top, 0):bottom + 1]:
            row[left * 3:right * 3 + 3] = bytes(colour) * (right - left + 1)


def draw(world, west, south, east, north, plane, pixels):
    picture = Picture(east - west + 1, north - south + 1, pixels)
    last = pixels - 1
    for square_x in range(west >> 6, (east >> 6) + 1):
        for square_y in range(south >> 6, (north >> 6) + 1):
            files = world.squares.get(square_x << 8 | square_y)
            if not files:
                continue
            ground, objects = (world.cache.unpacked(world.cache.MAPS, file) for file in files)
            tiles = read_ground(ground, 1)

            def corner(x, y):
                """The top left pixel of a tile of the square, or None outside of the rectangle."""
                tile_x, tile_y = square_x * 64 + x, square_y * 64 + y
                if west <= tile_x <= east and south <= tile_y <= north:
                    return (tile_x - west) * pixels, (north - tile_y) * pixels
                return None

            def stored(x, y):
                """The plane whose ground and objects show on the drawn floor, one up under a bridge."""
                return min(plane + 1, 3) if tiles[1, x, y].flags & BRIDGE else plane

            for x in range(64):
                for y in range(64):
                    at, tile = corner(x, y), tiles[stored(x, y), x, y]
                    if at is None:
                        continue
                    colour = tile.overlay and world.colour(tile.overlay) or tile.underlay and world.colour(tile.underlay)
                    if colour:
                        picture.fill(at[0], at[1], at[0] + last, at[1] + last, colour)
            for number, x, y, level, kind, rotation in read_objects(objects):
                at = corner(x, y)
                if at is None or level != stored(x, y):
                    continue
                shape, (left, top) = world.shape(number), at
                right, bottom = left + last, top + last
                if kind in (0, 2):
                    colour = RED if shape.options else WHITE
                    sides = [(left, top, left, bottom), (left, top, right, top), (right, top, right, bottom),
                             (left, bottom, right, bottom)]
                    for side in [rotation] if kind == 0 else [rotation, (rotation + 1) % 4]:
                        picture.fill(*sides[side], colour)
                elif kind == 9:
                    for step in range(pixels):
                        down = last - step if rotation % 2 == 0 else step
                        picture.fill(left + step, top + down, left + step, top + down, WHITE)
                elif kind in (10, 11):
                    width, length = (shape.width, shape.length) if rotation % 2 == 0 else (shape.length, shape.width)
                    colour = YELLOW if shape.options else BLACK
                    x1, y1 = left + 1, top - (length - 1) * pixels + 1
                    x2, y2 = left + width * pixels - 2, bottom - 1
                    for side in ((x1, y1, x2, y1), (x1, y2, x2, y2), (x1, y1, x1, y2), (x2, y1, x2, y2)):
                        picture.fill(*side, colour)
    return picture.rows


def write_png(path, rows):
    def chunk(name, content):
        return struct.pack(">I", len(content)) + name + content + struct.pack(">I", zlib.crc32(name + content))

    header = struct.pack(">IIBBBBB", len(rows[0]) // 3, len(rows), 8, 2, 0, 0, 0)
    body = zlib.compress(b"".join(b"\0" + bytes(row) for row in rows), 6)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", body) + chunk(b"IEND", b""))


def rectangle(text):
    """West, south, east and north in tiles. Numbers below 256 are squares."""
    numbers = [int(word) for word in text.split(",")]
    if len(numbers) == 2:
        numbers *= 2
    if len(numbers) != 4:
        raise argparse.ArgumentTypeError("give x,y of a square, or west,south,east,north")
    west, south, east, north = numbers
    if max(numbers) < 256:
        west, south, east, north = west * 64, south * 64, east * 64 + 63, north * 64 + 63
    if west > east or south > north:
        raise argparse.ArgumentTypeError("the first corner is the south west one")
    return west, south, east, north


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("out", type=Path, help="the PNG to write")
    parser.add_argument("rectangle", type=rectangle, help="x,y of a square, or two corners in squares or tiles")
    parser.add_argument("--plane", type=int, default=0, choices=range(4), help="the floor to draw, 0 by default")
    parser.add_argument("--cache", nargs="+", type=Path, default=CACHES, help="built caches, from left to right")
    parser.add_argument("--pixels", type=int, help="pixels of a tile, as many as fit into 2,000 across by default")
    arguments = parser.parse_args()
    west, south, east, north = arguments.rectangle
    across = (east - west + 1) * len(arguments.cache)
    pixels = arguments.pixels or max(1, min(12, 2000 // across))
    pictures = [draw(Map(cache), west, south, east, north, arguments.plane, pixels) for cache in arguments.cache]
    gap = bytes(BETWEEN) * pixels * 2
    write_png(arguments.out, [gap.join(rows) for rows in zip(*pictures)])


if __name__ == "__main__":
    main()

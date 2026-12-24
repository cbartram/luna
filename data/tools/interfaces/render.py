"""
Draws a packed interface of a revision 377 cache to a PNG, without a client.

    python -I data/tools/interfaces/render.py --cache out.zip exchange_test preview.png
    python -I data/tools/interfaces/render.py --cache out.zip 5292 bank.png --scale 2

The interface is a number, or a name of `imported_widgets.json`. It shows what the cache holds: no text or item that the
server sends, and an empty frame for every item slot. --hover shows what appears while the mouse points at a part.

@author cbartram
"""
import argparse
import json
import re
import struct
import sys
import zlib
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "maps")]

import sprites  # noqa: E402
import widgets  # noqa: E402
from cache_files import ClassicCache, name_hash, read_archive  # noqa: E402

FONTS = ("p11_full", "p12_full", "b12_full", "q8_full")
NUMBERS = HERE.parents[1] / "game" / "world" / "imported_widgets.json"


class Canvas:
    def __init__(self, width, height):
        self.width, self.height = width, height
        self.pixels = [0] * (width * height)
        self.clip = (0, 0, width, height)

    def dot(self, x, y, colour, opacity=256):
        left, top, right, bottom = self.clip
        if not (left <= x < right and top <= y < bottom):
            return
        place = x + y * self.width
        if opacity < 256:
            back = self.pixels[place]
            colour = sum((((colour >> shift & 0xff) * opacity + (back >> shift & 0xff) * (256 - opacity)) >> 8) << shift
                         for shift in (16, 8, 0))
        self.pixels[place] = colour

    def box(self, x, y, width, height, colour, filled, opacity):
        for j in range(height):
            for i in range(width):
                if filled or i in (0, width - 1) or j in (0, height - 1):
                    self.dot(x + i, y + j, colour, opacity)

    def png(self, scale):
        rows = bytearray()
        for y in range(self.height):
            row = b"".join(self.pixels[x + y * self.width].to_bytes(3, "big") * scale for x in range(self.width))
            rows += (b"\0" + row) * scale

        def chunk(kind, data):
            return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

        header = struct.pack(">IIBBBBB", self.width * scale, self.height * scale, 8, 2, 0, 0, 0)
        return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) \
            + chunk(b"IEND", b"")


class Font:
    """A font of the title archive, measured and drawn as `JagFont` of the client does."""

    def __init__(self, title, name):
        data, index = title[name_hash(name + ".dat")], title[name_hash("index.dat")]
        at = int.from_bytes(data[:2], "big") + 4
        at += 1 + 3 * max(index[at] - 1, 0)
        start = 2
        self.glyphs, self.line = [], 0
        for code in range(256):
            offset_y = index[at + 1]
            width, height = (int.from_bytes(index[at + i:at + i + 2], "big") for i in (2, 4))
            by_column = index[at + 6]
            at += 7
            raw = data[start:start + width * height]
            start += width * height
            if by_column:
                raw = bytes(raw[x * height + y] for y in range(height) for x in range(width))
            if height > self.line and code < 128:
                self.line = height

            def thin(column):
                return sum(int.from_bytes(raw[column + y * width:column + y * width + 1], "big", signed=True)
                           for y in range(height // 7, height)) <= height // 7

            offset_x, advance = 1, width + 2
            if width and height:
                if thin(0):
                    offset_x, advance = 0, advance - 1
                if thin(width - 1):
                    advance -= 1
            self.glyphs.append((offset_x, offset_y, width, height, raw, advance))
        space = self.glyphs[32]
        self.glyphs[32] = space[:5] + (self.glyphs[ord("i")][5],)

    def width(self, text):
        return sum(self.glyphs[ord(char)][5] for char in text)

    def draw(self, canvas, text, x, y, colour):
        for char in text:
            offset_x, offset_y, width, height, raw, advance = self.glyphs[ord(char)]
            if char != " ":
                for j in range(height):
                    for i in range(width):
                        if raw[i + j * width]:
                            canvas.dot(x + offset_x + i, y + offset_y + j, colour)
            x += advance


class Renderer:
    def __init__(self, cache):
        interfaces = read_archive(cache.read(0, 3))
        self.widgets = widgets.decode(interfaces[name_hash("data")])[1]
        self.media = read_archive(cache.read(0, 4))
        title = read_archive(cache.read(0, 1))
        self.fonts = [Font(title, name) for name in FONTS]

    def draw(self, canvas, widget_id, x, y, hovered):
        widget = self.widgets[widget_id]
        kind, width, height = widget["type"], widget["width"], widget["height"]
        pointed = widget_id == hovered
        if kind == widgets.LAYER:
            if widget["hidden"] and widget_id != hovered and not self.shown_by(widget_id, hovered):
                return
            before = canvas.clip
            canvas.clip = (max(before[0], x), max(before[1], y),
                           min(before[2], x + width), min(before[3], y + height))
            for child, child_x, child_y in widget["children"]:
                self.draw(canvas, child, x + child_x, y + child_y, hovered)
            canvas.clip = before
        elif kind == widgets.RECTANGLE:
            colour = pointed and widget["over_colour"] or widget["colour"]
            opacity = 256 - widget["alpha"] if widget["alpha"] else 256
            canvas.box(x, y, width, height, colour, widget["filled"], opacity)
        elif kind == widgets.TEXT:
            self.text(canvas, widget, x, y, pointed and widget["over_colour"] or widget["colour"])
        elif kind == widgets.SPRITE and widget["sprite"]:
            name, frame = widget["sprite"].rsplit(",", 1)
            sprite = sprites.read_sheet(self.media, name, int(frame), name_hash)[2]
            for place, pixel in enumerate(sprite["pixels"]):
                if pixel:
                    canvas.dot(x + sprite["x"] + place % sprite["width"], y + sprite["y"] + place // sprite["width"],
                               pixel[0])
        elif kind == widgets.INVENTORY:
            for row in range(height):
                for column in range(width):
                    canvas.box(x + column * (32 + widget["pad_x"]), y + row * (32 + widget["pad_y"]), 32, 32,
                               0x808080, False, 128)

    def shown_by(self, layer, hovered):
        return hovered is not None and self.widgets[hovered]["hover"] == layer

    def text(self, canvas, widget, x, y, colour):
        font = self.fonts[widget["font"]]
        line_y = y
        for line in widget["text"].split("\\n"):
            line = re.sub(r"@\w{3}@", "", line)
            line_x = x + widget["width"] // 2 - font.width(line) // 2 if widget["centred"] else x
            if widget["shadow"]:
                font.draw(canvas, line, line_x + 1, line_y + 1, 0)
            font.draw(canvas, line, line_x, line_y, colour)
            line_y += font.line

    def render(self, root, hovered=None):
        widget = self.widgets[root]
        canvas = Canvas(widget["width"], widget["height"])
        self.draw(canvas, root, 0, 0, hovered)
        return canvas


def number_of(name):
    if name.isdigit():
        return int(name)
    numbers = json.loads(NUMBERS.read_text("utf-8"))
    if name not in numbers:
        raise SystemExit(f"{NUMBERS} has no widget {name}")
    return numbers[name]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--cache", type=Path, required=True, help="a 377 cache, as a zip or a folder")
    parser.add_argument("interface", help="the number or name of an interface")
    parser.add_argument("out", type=Path, help="the PNG to write")
    parser.add_argument("--hover", help="the number or name of the part that the mouse points at")
    parser.add_argument("--scale", type=int, default=1)
    arguments = parser.parse_args()
    renderer = Renderer(ClassicCache(arguments.cache))
    root = number_of(arguments.interface)
    if root not in renderer.widgets:
        raise SystemExit(f"the cache has no widget {root}")
    hovered = number_of(arguments.hover) if arguments.hover else None
    arguments.out.write_bytes(renderer.render(root, hovered).png(arguments.scale))


if __name__ == "__main__":
    main()

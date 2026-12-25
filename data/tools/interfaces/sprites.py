"""
Sprites of the newer cache, and the sheets of the revision 377 media archive that they become.

A sheet is `<name>.dat`, the pixels of its frames, and a header in `index.dat`, which all sheets share. The pixels are
numbers of a palette of the sheet, where 0 is see-through. `RgbSprite` in luna-client reads them.

@author cbartram
"""

SPRITE_INDEX = 8
# Sheets that the packer draws itself. Each name is followed by the width and height, such as `ge_frame_484x304`.
FRAME_SHEET = "ge_frame_"
SLOT_SHEET = "ge_slot_"
# The name of a sheet of a narrowed button has the number of the sprite before the size, such as `ge_cut_812_47x20`.
CUT_SHEET = "ge_cut_"
STONE_SHEET = "ge_stone_"
PANEL_SHEET = "ge_panel_"
# A sheet with this name is the background of the rows of a list: `ge_rows_46_448x1840` for rows of 46 pixels.
ROWS_SHEET = "ge_rows_"
# How solid the background of every other row is, and the colour of the line between two rows.
ROW_FADE, ROW_LINE = 130, 0x5a5245
# The count of a palette is one byte and includes the see-through entry.
MOST_COLOURS = 254


def read_newer(data):
    """
    The size and the frames of a sprite of the newer cache. A frame has its offset, its size, and its pixels row by row
    as (colour, alpha), or None where it is see-through.
    """
    count = int.from_bytes(data[-2:], "big")
    at = len(data) - 7 - count * 8

    def shorts(start, amount):
        return [int.from_bytes(data[start + 2 * i:start + 2 * i + 2], "big") for i in range(amount)]

    width, height = shorts(at, 2)
    colours = data[at + 4] + 1
    xs, ys, widths, heights = (shorts(at + 5 + 2 * count * i, count) for i in range(4))
    start = at - (colours - 1) * 3
    # Colour 0 means see-through, so a black pixel is the darkest blue.
    palette = [0] + [int.from_bytes(data[start + 3 * i:start + 3 * i + 3], "big") or 1 for i in range(colours - 1)]
    frames, at = [], 0
    for frame in range(count):
        w, h = widths[frame], heights[frame]
        flags = data[at]
        at += 1
        # Stored by columns when the first bit is set.
        order = [x + y * w for x in range(w) for y in range(h)] if flags & 1 else range(w * h)

        def plane():
            nonlocal at
            out = bytearray(w * h)
            for place in order:
                out[place] = data[at]
                at += 1
            return out

        indexes = plane()
        alphas = plane() if flags & 2 else None
        if alphas and not any(alphas):
            alphas = None  # a frame whose alpha bytes are all 0 does not use them, as in OsrsSprite of luna-client
        pixels = [None if not index else (palette[index], alphas[i] if alphas else 255)
                  for i, index in enumerate(indexes)]
        frames.append({"x": xs[frame], "y": ys[frame], "width": w, "height": h, "pixels": pixels})
    return width, height, frames


def newer_frame(newer, number):
    """The size and the first frame of a sprite of the newer cache."""
    content = newer.files(SPRITE_INDEX, number)
    if not content:
        raise SystemExit(f"the newer cache has no sprite {number}")
    width, height, frames = read_newer(content[0])
    return width, height, frames[0]


def canvas(newer, width, height):
    """An empty picture, and a function that tiles a sprite of the newer cache over a box of it."""
    pixels = [None] * (width * height)

    def tile(number, left, top, box_width, box_height):
        sprite_width, sprite_height, frame = newer_frame(newer, number)
        for y in range(max(top, 0), min(top + box_height, height)):
            row = (y - top) % sprite_height - frame["y"]
            if not 0 <= row < frame["height"]:
                continue
            for x in range(max(left, 0), min(left + box_width, width)):
                column = (x - left) % sprite_width - frame["x"]
                if 0 <= column < frame["width"]:
                    pixel = frame["pixels"][row * frame["width"] + column]
                    if pixel is not None and pixel[1]:
                        pixels[y * width + x] = pixel

    return pixels, tile


def slot_frame(newer, width, height):
    """
    The border of an offer slot of Old School with the line under its title, which is 25 pixels down, as one frame that
    is see-through inside, as client script 770 of the newer cache puts it together.
    """
    if width < 64 or height < 64:
        raise SystemExit(f"a slot of {width}x{height} is too small for its corners, it needs 64x64")
    pixels, tile = canvas(newer, width, height)
    border(tile, width, height)
    tile(995, 0, 5, width, 32)
    tile(996, 0, 7, 32, 32)
    tile(997, width - 32, 7, 32, 32)
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def panel_frame(newer, width, height):
    """
    A box of the collection box of Old School as one frame: the darker background with the border of an offer slot around
    it, without a line under a title.
    """
    if width < 64 or height < 64:
        raise SystemExit(f"a box of {width}x{height} is too small for its corners, it needs 64x64")
    pixels, tile = canvas(newer, width, height)
    tile(1040, 0, 0, width, height)
    border(tile, width, height)
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def border(tile, width, height):
    """The four edges and corners of a box, as client script 770 of the newer cache puts them together."""
    tile(987, 16, -13, width - 32, 32)
    tile(989, 16, height - 20, width - 32, 32)
    tile(988, -14, 16, 32, height - 32)
    tile(990, width - 20, 16, 32, height - 32)
    for number, right, bottom in ((991, 0, 0), (992, 1, 0), (993, 0, 1), (994, 1, 1)):
        tile(number, right * (width - 32), bottom * (height - 32), 32, 32)


def cut_button(newer, number, width, height):
    """
    A button of the newer cache at a smaller size: as much of its left and of its right as fits, and of its top and its
    bottom. The see-through edge around the button is left out.
    """
    _, _, frame = newer_frame(newer, number)
    if width > frame["width"] or height > frame["height"]:
        raise SystemExit(f"sprite {number} is {frame['width']}x{frame['height']}, it cannot be cut to {width}x{height}")

    def kept(size, full):
        return [*range((size + 1) // 2), *range(full - size // 2, full)]

    columns = kept(width, frame["width"])
    pixels = [frame["pixels"][row * frame["width"] + column]
              for row in kept(height, frame["height"]) for column in columns]
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def stone_button(newer, fill, width, height):
    """
    A stone button of Old School at any size: the sprite `fill` tiled inside, the four edges 917 to 920 and the four
    riveted corners 913 to 916, each of 9 by 9 pixels.
    """
    if width < 18 or height < 18:
        raise SystemExit(f"a button of {width}x{height} is too small for its corners, it needs 18x18")
    pixels, tile = canvas(newer, width, height)
    tile(fill, 1, 1, width - 2, height - 2)
    tile(917, 0, 0, 9, height)
    tile(918, 0, 0, width, 9)
    tile(919, width - 9, 0, 9, height)
    tile(920, 0, height - 9, width, 9)
    for number, right, bottom in ((913, 0, 0), (914, 1, 0), (915, 0, 1), (916, 1, 1)):
        tile(number, right * (width - 9), bottom * (height - 9), 9, 9)
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def list_rows(newer, row_height, width, height):
    """
    The background of the rows of a list as one frame: the darker background behind every other row, more than half
    see-through behind the rows between them, and a dividing line under each row, as client script 1645 of the newer
    cache puts a trade history together.
    """
    if row_height < 2 or height % row_height:
        raise SystemExit(f"a height of {height} does not hold whole rows of {row_height}")
    pixels, tile = canvas(newer, width, height)
    tile(1040, 0, 0, width, height)
    for row in range(height // row_height):
        start, line = row * row_height * width, ((row + 1) * row_height - 1) * width
        if row % 2:
            pixels[start:line] = [pixel and (pixel[0], ROW_FADE) for pixel in pixels[start:line]]
        pixels[line:line + width] = [(ROW_LINE, 255)] * width
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def generated(newer, name):
    """The size and the frame of a sheet that the packer draws itself, or `None` for any other name."""
    for start, draw in ((FRAME_SHEET, window_frame), (SLOT_SHEET, slot_frame), (CUT_SHEET, cut_button),
                        (STONE_SHEET, stone_button), (PANEL_SHEET, panel_frame), (ROWS_SHEET, list_rows)):
        if name.startswith(start):
            *numbers, size = name[len(start):].split("_")
            width, height = (int(number) for number in size.split("x"))
            return width, height, draw(newer, *(int(number) for number in numbers), width, height)
    return None


def window_frame(newer, width, height):
    """
    A window of Old School as one frame: the background, the four corners, the four edges and the line under the title,
    each tiled from the top left of its box, as client script 228 of the newer cache puts them together.
    """
    if width < 50 or height < 60:
        raise SystemExit(f"a window of {width}x{height} is too small for its corners, it needs 50x60")
    pixels, tile = canvas(newer, width, height)

    tile(297, 1, 1, width - 2, height - 2)
    for number, right, bottom in ((310, 0, 0), (311, 1, 0), (312, 0, 1), (313, 1, 1)):
        tile(number, right * (width - 25), bottom * (height - 30), 25, 30)
    # The edges are 36 wide boxes around a line of 6 pixels, so they reach 15 past the window.
    tile(172, -15, 30, 36, height - 60)
    tile(315, width - 21, 30, 36, height - 60)
    tile(314, 25, -15, width - 50, 36)
    tile(173, 25, height - 21, width - 50, 36)
    tile(2546, 5, 14, width - 10, 26)
    return {"x": 0, "y": 0, "width": width, "height": height, "pixels": pixels}


def blend(colour, alpha, background):
    """The solid colour that a partly see-through one has in front of a background."""
    mixed = 0
    for shift in (16, 8, 0):
        front, back = colour >> shift & 0xff, background >> shift & 0xff
        mixed |= (front * alpha + back * (255 - alpha) + 127) // 255 << shift
    return mixed or 1


def add_sheet(media, name, width, height, frames, background, name_hash):
    """Adds a sheet to the files of a media archive. Partly see-through pixels are blended onto `background`."""
    data_name, index_name = name_hash(name + ".dat"), name_hash("index.dat")
    if data_name in media:
        raise SystemExit(f"the cache already has a sprite sheet {name}")
    index = bytearray(media[index_name])
    if len(index) > 0xffff:
        raise SystemExit(f"index.dat is too large for another sheet: {len(index)} bytes")
    solid = [[None if pixel is None or not pixel[1] else blend(pixel[0], pixel[1], background)
              for pixel in frame["pixels"]] for frame in frames]
    palette = list(dict.fromkeys(colour for pixels in solid for colour in pixels if colour is not None))
    if len(palette) > MOST_COLOURS:
        raise SystemExit(f"sheet {name} has {len(palette)} colours, {MOST_COLOURS} fit. Split it up")
    numbers = {colour: number for number, colour in enumerate(palette, 1)}
    numbers[None] = 0
    data = bytearray(len(index).to_bytes(2, "big"))
    index += width.to_bytes(2, "big") + height.to_bytes(2, "big") + bytes([len(palette) + 1])
    for colour in palette:
        index += colour.to_bytes(3, "big")
    for frame, pixels in zip(frames, solid):
        if frame["x"] > 255 or frame["y"] > 255:
            raise SystemExit(f"a frame of sheet {name} starts more than 255 pixels in")
        index += bytes([frame["x"], frame["y"]]) + frame["width"].to_bytes(2, "big")
        index += frame["height"].to_bytes(2, "big") + b"\0"  # row by row
        data += bytes(numbers[colour] for colour in pixels)
    media[data_name] = bytes(data)
    media[index_name] = bytes(index)


def read_sheet(media, name, frame, name_hash):
    """One frame of a sheet of the media archive, in the form of `read_newer`, with solid pixels."""
    data = media[name_hash(name + ".dat")]
    index = media[name_hash("index.dat")]
    at = int.from_bytes(data[:2], "big")

    def number(size):
        nonlocal at
        value = int.from_bytes(index[at:at + size], "big")
        at += size
        return value

    width, height = number(2), number(2)
    palette = [0] + [number(3) or 1 for _ in range(number(1) - 1)]
    start = 2
    for _ in range(frame):
        number(2)
        start += number(2) * number(2)
        number(1)
    x, y, w, h, by_column = number(1), number(1), number(2), number(2), number(1)
    pixels = [None] * (w * h)
    order = [i + j * w for i in range(w) for j in range(h)] if by_column else range(w * h)
    for place in order:
        value = data[start]
        start += 1
        pixels[place] = (palette[value], 255) if value else None
    return width, height, {"x": x, "y": y, "width": w, "height": h, "pixels": pixels}

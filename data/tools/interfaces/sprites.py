"""
Sprites of the newer cache, and the sheets of the revision 377 media archive that they become.

A sheet is `<name>.dat`, the pixels of its frames, and a header in `index.dat`, which all sheets share. The pixels are
numbers of a palette of the sheet, where 0 is see-through. `RgbSprite` in luna-client reads them.

@author cbartram
"""

SPRITE_INDEX = 8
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

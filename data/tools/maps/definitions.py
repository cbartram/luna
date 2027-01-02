"""Object, NPC, floor and animation definitions of both caches."""
import colorsys
import re
from copy import copy

from cache_files import name_hash, number, u16
from models import has_texture, skin, textures_of
from skeletal import Motion, Rig, Skin

NONE = 0xffff
WALLS = {0, 1, 2, 3, 9}
SHADED_WITH_NEIGHBOURS = 22
TAGS = re.compile(rb"<[^>]*>")


class Reader:
    def __init__(self, data, at=0):
        self.data, self.at = data, at

    def take(self, size):
        self.at += size
        if self.at > len(self.data):
            raise ValueError("definition is cut short")
        return number(self.data, self.at - size, size)

    def text(self, end):
        start = self.at
        self.at = self.data.index(end, start) + 1
        return self.data[start:self.at - 1]


class ObjectShape:
    """What an object looks like and how it blocks. Attributes without a 377 counterpart are left out."""

    def __init__(self):
        self.name = b""
        self.models = None
        self.types = None
        self.width = self.length = 1
        # Attributes that are only present or absent, by their 377 number.
        self.marks = set()
        # Attributes that are copied as they are: number of bytes and value.
        self.values = {}
        self.options = {}
        self.colours = []
        self.textures = []
        self.shapes = None
        # The icon on the minimap: a picture of `mapfunction` in the 377 cache, a map element in the newer one.
        self.icon = None
        # Blocks the tile when it lies on the ground (type 22).
        self.blocks_as_decoration = False

    def set_models(self, models, types):
        if models and self.models is None:
            self.models, self.types = models, types

    @property
    def animation(self):
        value = self.values.get(24, (2, NONE))[1]
        return None if value == NONE else value

    @property
    def interactive(self):
        chosen = self.values.get(19)
        if chosen:
            return chosen[1] == 1
        return bool(self.options) or self.models is not None and (self.types is None or self.types[0] == 10)

    def is_closed_door(self, kind):
        """Whether it is a wall (types 0 to 3 and 9) that a player has to open first."""
        return kind in WALLS and 17 not in self.marks and any(text.lower() == b"open" for text in self.options.values())

    def footprint(self):
        """
        What has to be equal for an object of one cache to stand in for the same one of the other. Numbers of objects
        without a name are used for something else now and then, which only shows in their models.
        """
        models = tuple(self.models or ()) if self.name in (b"", b"null") else self.models is None
        return (self.name.lower(), self.width, self.length, tuple(self.types or ()), models,
                17 in self.marks, 18 in self.marks, 74 in self.marks)


COPIED_BYTES = {19: 1, 28: 1, 29: 1, 39: 1, 69: 1, 75: 1, 24: 2, 65: 2, 66: 2, 67: 2, 68: 2, 70: 2, 71: 2, 72: 2}
MARKS = {17, 18, 21, 22, 23, 62, 64, 73, 74}


def _shared_attribute(shape, attribute, reader, text_end):
    """Reads an attribute both caches have. False if it is not one of those."""
    if attribute == 1:
        pairs = [(reader.take(2), reader.take(1)) for _ in range(reader.take(1))]
        shape.set_models([model for model, _ in pairs], [kind for _, kind in pairs])
    elif attribute == 2:
        shape.name = reader.text(text_end)
    elif attribute == 5:
        shape.set_models([reader.take(2) for _ in range(reader.take(1))], None)
    elif attribute == 14:
        shape.width = reader.take(1)
    elif attribute == 15:
        shape.length = reader.take(1)
    elif attribute in MARKS:
        shape.marks.add(attribute)
    elif attribute in COPIED_BYTES:
        shape.values[attribute] = COPIED_BYTES[attribute], reader.take(COPIED_BYTES[attribute])
    elif 30 <= attribute < 35:
        shape.options[attribute] = reader.text(text_end)
    elif attribute == 40:
        shape.colours = [(reader.take(2), reader.take(2)) for _ in range(reader.take(1))]
    else:
        return False
    return True


def read_classic_object(data):
    shape, reader = ObjectShape(), Reader(data)
    while attribute := reader.take(1):
        if _shared_attribute(shape, attribute, reader, b"\n"):
            continue
        if attribute == 3 or 35 <= attribute < 39:
            reader.text(b"\n")
        elif attribute == 60:
            shape.icon = reader.take(2)
        elif attribute == 77:
            reader.take(4)
            shape.shapes = [reader.take(2) for _ in range(reader.take(1) + 1)]
        else:
            raise ValueError(f"unknown attribute {attribute}")
    return shape


def read_newer_object(data):
    shape, reader = ObjectShape(), Reader(data)
    while attribute := reader.take(1):
        if _shared_attribute(shape, attribute, reader, b"\0"):
            continue
        if attribute == 6:
            pairs = [(reader.take(4), reader.take(1)) for _ in range(reader.take(1))]
            shape.set_models([model for model, _ in pairs], [kind for _, kind in pairs])
        elif attribute == 7:
            shape.set_models([reader.take(4) for _ in range(reader.take(1))], None)
        elif attribute == 27:
            shape.blocks_as_decoration = True
        elif attribute == 41:
            shape.textures = [(reader.take(2), reader.take(2)) for _ in range(reader.take(1))]
        elif attribute in (77, 92, 97, 98):
            size = 2 if attribute < 97 else 3
            none = (1 << 8 * size) - 1
            reader.take(4)
            other = reader.take(size) if attribute in (92, 98) else none
            shape.shapes = [reader.take(size) for _ in range(reader.take(1) + 1)] + [other]
            shape.shapes = [None if value == none else value for value in shape.shapes]
        elif attribute == 81:
            reader.take(1)
            shape.marks.add(21)
        elif attribute in (3, 35, 36, 37, 38):
            reader.text(b"\0")
        elif attribute == 42:
            reader.take(reader.take(1))
        elif attribute == 78:
            reader.take(4)
        elif attribute == 79:
            reader.take(6)
            reader.take(2 * reader.take(1))
        elif attribute == 100:
            reader.take(2)
            reader.text(b"\0")
        elif attribute == 101:
            reader.take(13)
            reader.text(b"\0")
        elif attribute == 102:
            reader.take(15)
            reader.text(b"\0")
        elif attribute == 249:
            for _ in range(reader.take(1)):
                text = reader.take(1)
                reader.take(3)
                if text:
                    reader.text(b"\0")
                else:
                    reader.take(4)
        elif attribute in (89, 90, 94):
            pass
        elif attribute in (91, 95, 96):
            reader.take(1)
        elif attribute == 82:
            shape.icon = reader.take(2)
        elif attribute in (60, 61):
            reader.take(2)
        elif attribute == 93:
            reader.take(6)
        else:
            raise ValueError(f"unknown attribute {attribute}")
    if reader.at != len(data):
        raise ValueError("definition has bytes left over")
    if 69 in shape.values:
        # The sides it cannot be used from are four bits. The newer game has a fifth that would block the others once a
        # 377 client or server turns them with the object.
        shape.values[69] = 1, shape.values[69][1] & 0xf
    # The 377 client would show the newer colour tags as text.
    shape.name = TAGS.sub(b"", shape.name)
    shape.options = {attribute: TAGS.sub(b"", text) for attribute, text in shape.options.items()}
    return shape


def write_object(shape, models, animation, colours, marks, values):
    """A 377 definition. Models, animation, colours, marks and values are passed because they change on the way."""
    out = bytearray()
    if models:
        if shape.types is None:
            out += bytes([5, len(models)]) + b"".join(model.to_bytes(2, "big") for model in models)
        else:
            out += bytes([1, len(models)])
            out += b"".join(model.to_bytes(2, "big") + bytes([kind]) for model, kind in zip(models, shape.types))
    if shape.name and shape.name != b"null":
        out += b"\x02" + shape.name + b"\n"
    out += bytes([14, shape.width, 15, shape.length])
    out += bytes(sorted(marks))
    for attribute, (size, value) in sorted(values.items()):
        out += bytes([attribute]) + value.to_bytes(size, "big")
    if animation is not None:
        out += b"\x18" + animation.to_bytes(2, "big")
    for attribute, text in sorted(shape.options.items()):
        out += bytes([attribute]) + text + b"\n"
    if colours:
        out += bytes([40, len(colours)])
        out += b"".join(old.to_bytes(2, "big") + new.to_bytes(2, "big") for old, new in colours)
    return bytes(out + b"\0")


def rgb(colour):
    """The 24 bit colour of a face colour, which has 6 bits of hue, 3 of saturation and 7 of lightness."""
    parts = colorsys.hls_to_rgb((colour >> 10) / 64, (colour & 127) / 128, (colour >> 7 & 7) / 8)
    return int.from_bytes(bytes(round(part * 255) for part in parts), "big")


def read_classic_npc(data):
    """The name and the options of a 377 NPC, the latter by their attribute."""
    name, options, reader = b"", {}, Reader(data)
    while attribute := reader.take(1):
        if attribute == 2:
            name = reader.text(b"\n")
        elif attribute == 3:
            reader.text(b"\n")
        elif 30 <= attribute < 40:
            options[attribute] = reader.text(b"\n")
        elif attribute in (1, 60):
            reader.take(2 * reader.take(1))
        elif attribute == 40:
            reader.take(4 * reader.take(1))
        elif attribute == 106:
            reader.take(4)
            reader.take(2 * (reader.take(1) + 1))
        elif attribute == 17:
            reader.take(8)
        elif attribute in (13, 14, 90, 91, 92, 95, 97, 98, 102, 103):
            reader.take(2)
        elif attribute in (12, 100, 101):
            reader.take(1)
        elif attribute not in (93, 99, 107):
            raise ValueError(f"unknown attribute {attribute}")
    return name, options


# "Collect" is the third option in the menu of a bank, as in Old School. The menu of an NPC has one more option before it,
# because its second one is that of an attack.
OBJECT_COLLECT, NPC_COLLECT = 32, 33
SHANTAY_CHEST = 2693


def _object_bank(number, content):
    """If an object is a bank that a player can use, by the rules of `Banking` in the server."""
    shape = read_classic_object(content)
    name, options = shape.name.lower(), set(shape.options.values())
    named = name in (b"bank booth", b"bank chest", b"grand exchange booth") or number == SHANTAY_CHEST
    usable = options & {b"Open", b"Use", b"Use-quickly"} or shape.options.get(31) == b"Bank"
    return shape.options if named and usable else None


def add_collect(data, index, npcs, bankers=()):
    """
    Gives every banker, or every bank object, the option "Collect" where no other option is in its place. Returns the
    definitions and their index.

    :param npcs: if these are NPCs, and not objects.
    :param bankers: the NPCs that keep a bank without being called a banker.
    """
    attribute = NPC_COLLECT if npcs else OBJECT_COLLECT
    offset, out, lengths = 2, bytearray(data[:2]), bytearray(index[:2])
    for defined in range(u16(index, 0)):
        length = u16(index, 2 + defined * 2)
        content = bytes(data[offset:offset + length])
        offset += length
        if npcs:
            name, options = read_classic_npc(content)
            if b"banker" not in name.lower() and defined not in bankers:
                options = None
        else:
            options = _object_bank(defined, content)
        if options is not None and attribute not in options:
            content = content[:-1] + bytes([attribute]) + b"Collect\n\0"
        out += content
        lengths += len(content).to_bytes(2, "big")
    return bytes(out + data[offset:]), bytes(lengths)


class Floors:
    """
    Gives newer floors a number in flo.dat, where underlays and overlays share one list.

    A tile has one byte for its overlay, and an underlay shares its byte with other things, so an underlay cannot have
    a number above 174. New ones take slots that no square of the 377 map uses.
    """

    UNDERLAYS = 174
    LIMIT = 255
    WATER = 1
    # There is no slot left for the underlays of these colours, so each of them gets the closest underlay that exists.
    UNDERLAY_STAND_INS = {
        0x282820: 0x2e2920,
        0x828b9f: 0x888888,
        0xe6e6eb: 0xeeeeee,
        0x280505: 0x2d0000,
        0x584828: 0x5e461c,
        0x003838: 0x111e1a,
        0x08242c: 0x111e1a,
        0x083245: 0x282848,
        0x102d36: 0x111e1a,
        0x0a1122: 0x111e1a,
        0x1b1222: 0x191919,
        0x19353d: 0x304040,
        0x1b2233: 0x282828,
        0x243c43: 0x304040,
        0x2d4a53: 0x304040,
        0x352a3d: 0x333333,
        0x38422f: 0x383830,
        0x484038: 0x464034,
        0x4e2c2a: 0x4e2f2c,
        0x54534d: 0x505050,
        0x5f6a4a: 0x746949,
        0x666547: 0x746949,
        0x716f6a: 0x787060,
        0x78875e: 0x788868,
        0x7d7d57: 0x787060,
        0x873968: 0x995566,
        0x8f8e4d: 0x90754b,
        0xb09058: 0xae9062,
        0xb7d49a: 0xb8b098,
        0xfe0000: 0x993333,
    }
    # The list of floors is full, so each of these overlays, without a texture, becomes one that looks alike. Both sides
    # are the colour, whether the floor occludes, and the minimap colour.
    OVERLAY_STAND_INS = {
        (0x131111, True, None): (0x181818, True, None),
        (0x1c1919, True, None): (0x191919, True, None),
        (0x212a3e, True, None): (0x282848, True, None),
        (0x241a19, False, None): (0x282018, True, None),
        (0x282820, True, 0x000000): (0x282820, True, None),
        (0x32363d, False, None): (0x383838, True, None),
        (0x422402, True, None): (0x3d2b0b, True, None),
        (0x4b4b34, True, None): (0x544d37, True, None),
        (0x6d2b28, False, None): (0x752222, True, None),
        (0x788868, False, None): (0x788868, True, None),
        (0x7d7d57, True, None): (0x787060, True, None),
        (0xa98632, False, None): (0xb19a3d, True, None),
        (0xcaa13c, False, None): (0xc4ac4e, True, None),
        (0xfdfefe, True, None): (0xfffff5, True, None),
    }

    def __init__(self, data, used, newer, texture_colours):
        self.texture_colours = texture_colours
        self.floors = []
        reader = Reader(data)
        for _ in range(reader.take(2)):
            start = reader.at
            floor = self._read(reader, b"\n")
            self.floors.append((floor, data[start:reader.at]))
        self.free = [i for i in range(1, len(self.floors) + 1) if i not in used]
        self.underlays = {file: number(content, 1, 3) if content[0] == 1 else 0
                          for file, content in newer.files(2, 1).items()}
        self.overlays = {file: self._read(Reader(content), b"\0") for file, content in newer.files(2, 4).items()}
        self.numbers = {}
        water = [i for i, (floor, _) in enumerate(self.floors, 1) if floor["texture"] == self.WATER]
        self.water = water[0]
        self.added = 0

    @staticmethod
    def _read(reader, text_end):
        floor = dict(colour=0, texture=-1, hides=True, map=None)
        while attribute := reader.take(1):
            if attribute == 1:
                floor["colour"] = reader.take(3)
            elif attribute == 2:
                floor["texture"] = reader.take(1)
            elif attribute == 5:
                floor["hides"] = False
            elif attribute == 6:
                reader.text(text_end)
            elif attribute == 7:
                floor["map"] = reader.take(3)
            elif attribute != 3:
                raise ValueError(f"unknown floor attribute {attribute}")
        return floor

    def is_water(self, overlay):
        """Whether a newer overlay is a river or the sea. Textures from 130 on are shades of sea."""
        texture = self.overlays[overlay - 1]["texture"] if overlay else -1
        return texture == self.WATER or texture >= 130

    def overlay(self, newer):
        if newer == 0:
            return 0
        if self.is_water(newer):
            return self.water
        floor = self.overlays[newer - 1]
        if floor["texture"] >= 0 and not has_texture(floor["texture"]):
            floor = dict(floor, colour=rgb(self.texture_colours[floor["texture"]]), texture=-1)
        if floor["texture"] < 0:
            look = floor["colour"], floor["hides"], floor["map"]
            colour, hides, minimap = self.OVERLAY_STAND_INS.get(look, look)
            floor = dict(floor, colour=colour, hides=hides, map=minimap)
        return self._number(("overlay", newer), floor)

    def underlay(self, newer):
        if newer == 0:
            return 0
        colour = self.underlays[newer - 1]
        colour = self.UNDERLAY_STAND_INS.get(colour, colour)
        return self._number(("underlay", newer), dict(colour=colour, texture=-1, hides=True, map=None))

    def _number(self, key, floor):
        if key in self.numbers:
            return self.numbers[key]
        under = key[0] == "underlay"
        for i, (known, _) in enumerate(self.floors, 1):
            same_colour = (known["colour"], known["texture"], known["map"]) == (floor["colour"], -1, None)
            if (same_colour and i <= self.UNDERLAYS) if under else known == floor:
                self.numbers[key] = i
                if i in self.free:
                    self.free.remove(i)
                return i
        content = bytearray(b"\x01" + floor["colour"].to_bytes(3, "big"))
        if floor["texture"] >= 0:
            content += bytes([2, floor["texture"]])
        if not floor["hides"]:
            content.append(5)
        if floor["map"] is not None:
            content += b"\x07" + floor["map"].to_bytes(3, "big")
        entry = floor, bytes(content + b"\0")
        if under or len(self.floors) >= self.LIMIT:
            if not self.free:
                raise ValueError(f"no room for another {key[0]} in flo.dat")
            slot = self.free.pop(0)
            self.floors[slot - 1] = entry
        else:
            self.floors.append(entry)
            slot = len(self.floors)
        self.added += 1
        self.numbers[key] = slot
        return slot

    def write(self):
        return len(self.floors).to_bytes(2, "big") + b"".join(content for _, content in self.floors)


class Animations:
    """
    Adds newer animations behind the 377 ones. Those that move bones instead of labels only play on models that were
    given to `skin` before, and are left out otherwise.
    """

    MOST_FRAMES = 255
    # What a hand holds is the number of the item plus this one.
    FIRST_ITEM = 512
    # The client unpacks a file into a buffer of 65,000 bytes.
    MOST_BYTES = 60000

    def __init__(self, data, newer, versions):
        self.data = bytearray(data)
        self.count = u16(data, 0)
        self.newer, self.versions = newer, versions
        self.sequences = newer.files(2, 12)
        self.groups = {}
        self.numbers = {}
        self.frame_numbers = {}
        # The frames that wait to be written, by rig.
        self.waiting = {}
        # The models that hang together on the bones of a rig, with the skin made from them, by the rig and the models.
        self.skins = {}
        # The skin that each animation was fitted for, as its key in `skins`.
        self.fitted = {}
        self.motions, self.bones = {}, {}

    def number(self, newer, rules=False):
        """
        The 377 number of a newer animation, or None if the client cannot play it. With rules it also keeps which
        animation goes first and whether it stops a walk, which matter for NPCs and not for objects.
        """
        key = (newer, "rules") if rules else newer
        if key not in self.numbers:
            self.numbers[key] = self._add(self.sequences[newer], rules) if newer in self.sequences else None
        return self.numbers[key]

    def player(self, newer, held):
        """
        Adds an animation that players play, with its rules and with what it puts into their hands.

        :param held: gives the 377 number of a newer item.
        """
        key = (newer, "rules")
        if key in self.numbers:
            raise SystemExit(f"animation {newer} is listed twice, or an NPC already plays it")
        self.numbers[key] = self._add(self.sequences[newer], True, held) if newer in self.sequences else None
        if self.numbers[key] is None:
            raise SystemExit(f"the client cannot play animation {newer}")

    def _motion(self, file):
        if file not in self.motions:
            self.motions[file] = Motion(self.newer.files(22, file >> 16)[file & 0xffff])
        return self.motions[file]

    def skin(self, models, animations):
        """
        Fits models that move together to the bones of the first of the given newer animations. Other models can hang on
        the same bones, as the two forms of Vet'ion do, as long as they play animations of their own.

        :param models: the numbers of the newer models.
        :param animations: all that they will play, because the fit is made for these.
        :return: the labels of the vertices of every model, or None for each if the first animation does not move bones.
        """
        known = [self._read(self.sequences[animation])[4] for animation in animations if animation in self.sequences]
        if not known or known[0] is None:
            return [None] * len(models)
        if None in known:
            raise SystemExit(f"only some of the animations {animations} move the bones of models {models}")
        rig = self._motion(known[0][0]).rig
        known = [bones for bones in dict.fromkeys(known) if self._motion(bones[0]).rig == rig]
        key = rig, tuple(models)
        if key not in self.skins:
            taken = [self.skins[self.fitted[bones]][0] for bones in known if bones in self.fitted]
            if taken:
                raise SystemExit(f"models {models} and {taken[0]} play the same animation, which fits only one of them")
            if rig not in self.bones:
                self.bones[rig] = Rig(self.newer.group(1, rig))
            parts = [skin(self.newer.group(7, model)) for model in models]
            if None in parts:
                raise SystemExit(f"not all models of {models} hang on the bones that their animations move")
            poses = [self._motion(file).pose(self.bones[rig], start + (end - start) * third // 3)
                     for file, start, end in known for third in (1, 2)]
            fades = self.bones[rig].fades([self._motion(file) for file, _, _ in known])
            self.skins[key] = models, Skin(parts, poses, fades)
            self.fitted.update(dict.fromkeys(known, key))
        if any(self.fitted.get(bones) != key for bones in known):
            raise SystemExit(f"models {models} are used twice. Give all their animations to the first one")
        return self.skins[key][1].labels

    def _bake(self, bones):
        """The numbers of the frames made for an animation of bones, and how long each is shown."""
        file, start, end = bones
        rig = self._motion(file).rig
        key = self.fitted.get(bones)
        if key is None:
            return [], []
        frames, durations = self.skins[key][1].bake(self._motion(file), self.bones[rig], start, end)
        # A frame of the cache has the number of its rig in front.
        return [self._new_frame(("bones", key), b"\0\0" + frame) for frame in frames], durations

    def _new_frame(self, rig, content):
        added = len(self.versions["anim_index"]) // 2
        self.versions["anim_index"].extend(b"\0\0")
        self.waiting.setdefault(rig, []).append((added, content))
        return added

    def _add(self, data, rules, held=None):
        frames, durations, loop, kept, bones, hands = self._read(data)
        try:
            numbers = [self._frame(frame) for frame in frames[:self.MOST_FRAMES]]
        except KeyError:
            return None
        if bones is not None:
            numbers, durations = self._bake(bones)
        if not numbers:
            return None
        self.data += bytes([1, len(numbers)])
        for frame, duration in zip(numbers, durations):
            self.data += frame.to_bytes(2, "big") + b"\xff\xff" + max(1, duration).to_bytes(2, "big")
        if loop is not None:
            self.data += b"\x02" + loop.to_bytes(2, "big")
        if rules:
            self.data += kept
        if held is not None:
            for attribute, item in hands.items():
                # The number 0 is an empty hand.
                item = item and held(item - self.FIRST_ITEM) + self.FIRST_ITEM
                self.data += bytes([attribute]) + item.to_bytes(2, "big")
        self.data += b"\0"
        self.count += 1
        return self.count - 1

    @staticmethod
    def _read(data):
        """
        The frames, how long each is shown, how many are repeated, the attributes about priority as they are stored, for
        one that moves bones its file with the first and the last cycle, and what is in each hand by its attribute.
        Stops at the first attribute after them.
        """
        reader, hands = Reader(data), {}
        frames, durations, loop, kept, file, bones = [], [], None, bytearray(), None, None
        while attribute := reader.take(1):
            if attribute == 1:
                count = reader.take(2)
                durations = [reader.take(2) for _ in range(count)]
                low = [reader.take(2) for _ in range(count)]
                frames = [value | reader.take(2) << 16 for value in low]
            elif attribute == 2:
                loop = reader.take(2)
            elif attribute in (6, 7):
                hands[attribute] = reader.take(2)
            elif attribute in (5, 8, 9, 10, 11):
                kept += bytes([attribute, reader.take(1)])
            elif attribute == 16:
                reader.take(1)
            elif attribute == 3:
                reader.take(reader.take(1))
            elif attribute == 4:
                kept.append(attribute)
            elif attribute == 13:
                file = reader.take(4)
            elif attribute == 14 and file is not None:
                # The sounds, which the 377 client does not have.
                reader.take(8 * reader.take(2))
            elif attribute == 15 and file is not None:
                bones = file, reader.take(2), reader.take(2)
            else:
                break
        return frames, durations, loop, bytes(kept), bones, hands

    def _frame(self, frame):
        if frame not in self.frame_numbers:
            group = frame >> 16
            if group not in self.groups:
                self.groups[group] = self.newer.files(0, group)
            content = self.groups[group][frame & 0xffff]
            self.frame_numbers[frame] = self._new_frame(u16(content, 0), content)
        return self.frame_numbers[frame]

    def _rig(self, rig):
        """Newer rigs store the sizes of all label lists before the lists, 377 rigs each size in front of its list."""
        if isinstance(rig, tuple):
            return self.skins[rig[1]][1].rig()
        data = self.newer.group(1, rig)
        steps = data[0]
        out = bytearray(data[:1 + steps])
        at = 1 + steps * 2
        for size in data[1 + steps:1 + steps * 2]:
            out += bytes([size]) + data[at:at + size]
            at += size
        return bytes(out)

    def write(self):
        for rig, frames in self.waiting.items():
            skeleton = self._rig(rig)
            batch, size = [], len(skeleton)
            for frame in frames + [None]:
                if batch and (frame is None or size + len(frame[1]) + 8 > self.MOST_BYTES):
                    self._write_file(skeleton, batch)
                    batch, size = [], len(skeleton)
                if frame:
                    batch.append(frame)
                    size += len(frame[1]) + 8
        self.waiting = {}
        self.data[:2] = self.count.to_bytes(2, "big")
        return bytes(self.data)

    def _write_file(self, skeleton, frames):
        heads, flags, amounts = bytearray(), bytearray(), bytearray()
        for frame, content in frames:
            steps = content[2]
            heads += frame.to_bytes(2, "big") + bytes([steps])
            flags += content[3:3 + steps]
            amounts += content[3 + steps:]
        durations = b"\x01" * len(frames)
        lengths = b"".join(len(part).to_bytes(2, "big") for part in (heads, flags, amounts, durations))
        file = self.versions.add(self.versions.cache.ANIMATIONS,
                                 len(frames).to_bytes(2, "big") + bytes(heads + flags + amounts) + durations + skeleton
                                 + lengths)
        for frame, _ in frames:
            self.versions["anim_index"][frame * 2:frame * 2 + 2] = file.to_bytes(2, "big")


class Icons:
    """
    Finds the 377 minimap icon for a map element of the newer cache.

    Both caches have the marker objects of the 377 icons under the same numbers, which tells the picture that each icon
    became. Several elements share a picture, so they are compared by that.
    """

    def __init__(self, newer, classic_shapes, newer_shapes, closest):
        self.pictures = {element: self._picture(content) for element, content in newer.files(2, 35).items()}
        self.icons = dict(closest)
        for classic, other in zip(classic_shapes, newer_shapes):
            picture = self.pictures.get(other.icon) if other is not None else None
            if classic.icon is not None and picture is not None:
                self.icons[picture] = classic.icon

    @staticmethod
    def _picture(content):
        """The sprite of an element, or None if it only has a text. Only the category can come before it."""
        reader = Reader(content)
        attribute = reader.take(1)
        if attribute == 19:
            reader.take(2)
            attribute = reader.take(1)
        if attribute != 1:
            return None
        # A number above 32,767 takes four bytes, and the first bit tells which it is.
        high = reader.take(2)
        return (high & 0x7fff) << 16 | reader.take(2) if high & 0x8000 else high

    def number(self, element):
        """The 377 icon of an element, or None if that cache has nothing like it."""
        picture = self.pictures.get(element)
        return None if picture is None else self.icons.get(picture)


class Objects:
    """Gives newer objects a 377 number. One that is the same in both caches keeps the 377 definition."""

    # The scene of the client has 15 bits for the number of an object.
    LIMIT = 0x7fff
    # The client has this many map scenery pictures.
    MAP_PICTURES = 72
    # The most vertices or faces of a model, and bytes of its file, that the client has buffers for.
    MOST_CORNERS = 4096
    MOST_BYTES = 65000

    def __init__(self, archive, newer, animations, versions, convert_model, texture_colours, closest_icons, sizes,
                 options, stand_ins, scenery, left_out, open_forms, kept_options, solid=()):
        """
        :param stand_ins: the 377 number that a newer object takes over, for some.
        :param scenery: the newer objects that lose their options.
        :param solid: the newer objects that block their tile, although the client may walk over them there.
        :param left_out: the options that Luna has nothing for.
        :param open_forms: the newer number of the open form, for some closed doors.
        :param kept_options: the options of left_out that some newer objects keep, by their number.
        """
        data, index = archive[name_hash("loc.dat")], archive[name_hash("loc.idx")]
        self.classic_count = u16(index, 0)
        self.data, self.index = bytearray(data), bytearray(index)
        self.classic = {}
        self.offsets = []
        at = 2
        for i in range(self.classic_count):
            self.offsets.append(at)
            at += u16(index, 2 + i * 2)
        self.offsets.append(at)
        self.newer = newer.files(2, 6)
        self.cache = newer
        self.animations, self.versions = animations, versions
        self.convert_model, self.texture_colours = convert_model, texture_colours
        self.shapes, self.numbers, self.models = {}, {}, {}
        # The labels that each model got for its bones, or None.
        self.labels = {}
        self.too_large = set()
        self.sizes, self.options = sizes, options
        self.stand_ins, self.scenery, self.left_out, self.open_forms = stand_ins, scenery, left_out, open_forms
        self.kept_options, self.solid = kept_options, solid
        # The new definitions of 377 numbers that were taken over.
        self.taken_over = {}
        self.icons = Icons(newer, [self.classic_shape(i) for i in range(self.classic_count)],
                           [self.shape(i) if i in self.newer else None for i in range(self.classic_count)],
                           closest_icons)

    @property
    def count(self):
        return u16(self.index, 0)

    def shape(self, newer):
        if newer not in self.shapes:
            shape = self.shapes[newer] = read_newer_object(self.newer[newer])
            shape.width, shape.length = self.sizes.get(newer, (shape.width, shape.length))
            shape.options.update(self.options.get(newer, {}))
            if newer in self.solid:
                shape.marks -= {17, 74}
                shape.blocks_as_decoration = True
            kept = self.kept_options.get(newer, ())
            shape.options = {attribute: text for attribute, text in shape.options.items()
                             if text and newer not in self.scenery
                             and (text.decode("latin-1") not in self.left_out or text.decode("latin-1") in kept)}
        return self.shapes[newer]

    def classic_shape(self, classic):
        if classic not in self.classic:
            content = bytes(self.data[self.offsets[classic]:self.offsets[classic + 1]])
            self.classic[classic] = read_classic_object(content)
        return self.classic[classic]

    def keeps_classic(self, newer):
        return newer < self.classic_count and newer not in self.stand_ins and self.classic_shape(newer).footprint() == self.shape(newer).footprint()

    def standing(self, newer, chosen):
        """
        The object that stands on the map for one whose shape depends on a varbit, or None for nothing.

        The 377 game has none of the newer varbits, so the shape is settled here: the one in chosen, or else the one a
        new player sees.
        """
        while newer is not None and self.shape(newer).shapes and not self.keeps_classic(newer):
            newer = self.shape(newer).shapes[chosen.get(newer, 0)]
        return newer

    def number(self, newer, decoration):
        """
        The 377 number of an object, or None if the client cannot draw it. Ground decorations block by other rules, so
        they get their own definition.
        """
        if self.keeps_classic(newer):
            return newer
        shape = self.shape(newer)
        decoration = decoration and (shape.interactive and 17 not in shape.marks) != shape.blocks_as_decoration
        key = newer, decoration
        if key not in self.numbers:
            self.numbers[key] = self._add(newer, shape, decoration)
        return self.numbers[key]

    def grave(self, newer):
        """
        Adds an object that looks like the grave of the newer NPC newer, and returns its 377 number. The newer game
        marks a death with an NPC, but an object can be shown to its owner alone and never moves. It blocks nothing.
        """
        npc = read_newer_npc(self.cache.files(2, 9)[newer])
        shape = ObjectShape()
        shape.name, shape.models, shape.colours = npc.name, npc.models, npc.colours
        shape.options = {30 + index: text for index, (_, text) in enumerate(sorted(npc.options.items()))}
        # Not solid and no obstacle for projectiles, with options, at the size of the NPC.
        shape.marks = {17, 18}
        shape.textures = npc.textures
        width, height = npc.values.get(97, (2, 128))[1], npc.values.get(98, (2, 128))[1]
        shape.values = {19: (1, 1), 65: (2, width), 66: (2, height), 67: (2, width)}
        number = self._add(newer, shape, False)
        if number is None:
            raise SystemExit(f"the client cannot draw the model of NPC {newer}")
        return number

    def open_door(self, newer):
        """
        The 377 number of a new closed door when it stands open, or None if the client cannot draw it. The open form
        looks the same and has another option.
        """
        key = newer, "open"
        if newer in self.open_forms:
            return self.number(self.open_forms[newer], False)
        if key not in self.numbers:
            shape = copy(self.shape(newer))
            shape.options = {attribute: b"Close" if text.lower() == b"open" else text
                             for attribute, text in shape.options.items()}
            self.numbers[key] = self._add(newer, shape, False)
        return self.numbers[key]

    def _add(self, newer, shape, decoration):
        marks, values = set(shape.marks), dict(shape.values)
        values.pop(24, None)
        if values.get(68, (2, 0))[1] >= self.MAP_PICTURES:
            del values[68]
        if decoration:
            if shape.blocks_as_decoration:
                marks.discard(17)
                values[19] = 1, 1
            else:
                marks.add(17)
        if shape.icon is not None:
            icon = self.icons.number(shape.icon)
            if icon is not None:
                values[60] = 2, icon
        models = [self.model(model, textures=shape.textures) for model in shape.models or []]
        if not models or None in models:
            return None
        animation = None if shape.animation is None else self.animations.number(shape.animation)
        if animation is not None:
            # The client shades objects with this mark together with their neighbours, once for the whole scene. It never
            # does so for those that move, which would stay black.
            marks.discard(SHADED_WITH_NEIGHBOURS)
        content = write_object(shape, models, animation, shape.colours, marks, values)
        if newer in self.stand_ins:
            classic = self.stand_ins[newer]
            if self.taken_over.setdefault(classic, content) != content:
                raise SystemExit(f"two objects take over the 377 number {classic}")
            return classic
        added = self.count
        if added > self.LIMIT:
            raise ValueError("no room for another object")
        self.data += content
        self.index += len(content).to_bytes(2, "big")
        self.index[:2] = (added + 1).to_bytes(2, "big")
        return added

    def write(self):
        """The definitions and their index, with those that were taken over in their old places."""
        data, index = bytearray(self.data[:2]), bytearray(self.index)
        for classic in range(self.classic_count):
            content = self.taken_over.get(classic, self.data[self.offsets[classic]:self.offsets[classic + 1]])
            index[2 + classic * 2:4 + classic * 2] = len(content).to_bytes(2, "big")
            data += content
        return bytes(data + self.data[self.offsets[self.classic_count]:]), bytes(index)

    def model(self, model, labels=None, textures=()):
        """
        The 377 number of a newer model, or None if it is too large for the client. NPCs and graphics share them.

        :param labels: those that `Animations.skin` made for it.
        :param textures: pairs of a texture and the one that a definition shows in its place.
        """
        if self.labels.setdefault(model, labels) != labels:
            raise SystemExit(f"model {model} is used with and without bones, which is not supported")
        data = self.cache.group(7, model) if textures or model not in self.models else None
        present = textures_of(data) if textures else ()
        swaps = tuple(pair for pair in textures if pair[0] in present and pair[1] in self.texture_colours)
        key = (model, swaps) if swaps else model
        if key not in self.models:
            content, vertices, faces = self.convert_model(data, self.texture_colours, labels, swaps)
            if max(vertices, faces) > self.MOST_CORNERS or len(content) > self.MOST_BYTES:
                self.too_large.add(key)
                self.models[key] = None
            else:
                self.models[key] = self.versions.add(self.versions.cache.MODELS, content)
        return self.models[key]


class NpcShape:
    """What an NPC looks like and what a player can do with it."""

    def __init__(self):
        self.name = b""
        self.models, self.heads = [], []
        self.size = 1
        self.stand = None
        # Walk ahead, turn around, and walk to the right and to the left. Only the first one if the others are None.
        self.walk = [None] * 4
        self.options = {}
        self.colours, self.textures = [], []
        # Attributes that are only present or absent, and those that are copied with their number of bytes.
        self.marks, self.values = set(), {}
        # The NPCs it can take the shape of, with the one for every other value of the varbit at the end.
        self.shapes = None


NPC_MARKS = {93, 99, 107}
NPC_VALUES = {95: 2, 97: 2, 98: 2, 100: 1, 101: 1, 103: 2}


def read_newer_npc(data):
    shape, reader = NpcShape(), Reader(data)

    def animation():
        value = reader.take(2)
        return None if value == NONE else value

    while attribute := reader.take(1):
        if attribute in (1, 61):
            shape.models = [reader.take(2 if attribute == 1 else 4) for _ in range(reader.take(1))]
        elif attribute in (60, 62):
            shape.heads = [reader.take(2 if attribute == 60 else 4) for _ in range(reader.take(1))]
        elif attribute == 2:
            shape.name = reader.text(b"\0")
        elif attribute == 12:
            shape.size = reader.take(1)
        elif attribute == 13:
            shape.stand = animation()
        elif attribute == 14:
            shape.walk[0] = animation()
        elif attribute == 17:
            shape.walk = [animation() for _ in range(4)]
        elif 30 <= attribute < 35:
            text = TAGS.sub(b"", reader.text(b"\0"))
            if text.lower() != b"hidden":
                shape.options[attribute] = text
        elif attribute in (40, 41):
            pairs = [(reader.take(2), reader.take(2)) for _ in range(reader.take(1))]
            if attribute == 40:
                shape.colours = pairs
            else:
                shape.textures = pairs
        elif attribute in NPC_MARKS:
            shape.marks.add(attribute)
        elif attribute in NPC_VALUES:
            shape.values[attribute] = NPC_VALUES[attribute], reader.take(NPC_VALUES[attribute])
        elif attribute in (106, 118):
            reader.take(4)
            other = reader.take(2) if attribute == 118 else NONE
            shape.shapes = [reader.take(2) for _ in range(reader.take(1) + 1)] + [other]
            shape.shapes = [None if value == NONE else value for value in shape.shapes]
        elif attribute == 102:
            icons = reader.take(1)
            for bit in range(8):
                if icons >> bit & 1:
                    reader.take(4 if reader.data[reader.at] & 0x80 else 2)
                    reader.take(2 if reader.data[reader.at] & 0x80 else 1)
        elif attribute == 249:
            for _ in range(reader.take(1)):
                text = reader.take(1)
                reader.take(3)
                if text:
                    reader.text(b"\0")
                else:
                    reader.take(4)
        elif attribute in (109, 111, 122, 123, 129, 130, 145, 147):
            pass
        elif attribute in (15, 16, 18, 74, 75, 76, 77, 78, 79, 114, 116, 124, 126, 146):
            reader.take(2)
        elif attribute in (115, 117):
            reader.take(8)
        elif attribute in (251, 252):
            reader.take(2 if attribute == 251 else 13)
            reader.text(b"\0")
        else:
            raise ValueError(f"unknown attribute {attribute}")
    if reader.at != len(data):
        raise ValueError("definition has bytes left over")
    shape.name = TAGS.sub(b"", shape.name)
    return shape


class Npcs:
    """Adds newer NPCs behind the 377 ones, which stay as they are."""

    # An NPC has 13 bits in the packet that shows it to players, and all of them set would end the list.
    LIMIT = 0x1ffe

    def __init__(self, archive, newer, animations, model, left_out, kept_options):
        """
        :param left_out: the options that Luna has nothing for.
        :param kept_options: the options of left_out that some newer NPCs keep, by their number.
        """
        self.left_out, self.kept_options = left_out, kept_options
        self.data, self.index = bytearray(archive[name_hash("npc.dat")]), bytearray(archive[name_hash("npc.idx")])
        self.classic_count = self.count
        self.newer = newer.files(2, 9)
        self.animations, self.model = animations, model
        self.numbers = {}
        # What the client cannot draw or play, as lines for the report.
        self.problems = []

    @property
    def count(self):
        return u16(self.index, 0)

    def standing(self, newer, chosen):
        """The NPC that a new player sees for one that changes with a varbit, or the shape with the number in chosen."""
        shape = own = read_newer_npc(self.newer[newer])
        while shape.shapes:
            following = shape.shapes[chosen or 0]
            if following is None:
                raise SystemExit(f"NPC {newer} has nothing to show. Choose one of its shapes: {shape.shapes}")
            chosen = None
            shape = read_newer_npc(self.newer[following])
        # The newer client moves it the way of the NPC that it stands in for.
        shape.stand = shape.stand if own.stand is None else own.stand
        shape.walk = shape.walk if own.walk[0] is None else own.walk
        return shape

    def _animation(self, newer, animation, use):
        """The 377 number of an animation of an NPC, which is reported if the client cannot play it."""
        number = None if animation is None else self.animations.number(animation, True)
        if animation is not None and number is None:
            self.problems.append(f"NPC {newer} cannot play {use} {animation}, which needs a skeleton file or is missing")
        return number

    def add(self, newer, extra=(), chosen=None, stand=None, walk=None, without=None, less=None):
        """
        Adds an NPC and returns its 377 number.

        :param extra: animations that the server plays, such as those of a fight.
        :param chosen: which of its shapes to take, for one that changes with a varbit.
        :param stand: an animation to stand with in place of its own.
        :param walk: an animation to walk with in place of its own.
        :param without: the slot of an option that this NPC does not get, from 1 to 5.
        :param less: a model that it does not wear, such as the hat of an event.
        """
        shape = self.standing(newer, chosen)
        if less is not None and less not in shape.models:
            raise SystemExit(f"NPC {newer} has no model {less} to leave out. It has {shape.models}")
        worn = [model for model in shape.models if model != less]
        plays = [shape.stand if stand is None else stand, *(shape.walk if walk is None else [walk]), *extra]
        models = [self.model(model, labels, shape.textures)
                  for model, labels in zip(worn, self.animations.skin(worn, plays))]
        heads = [self.model(model, textures=shape.textures) for model in shape.heads]
        if not models or None in models:
            raise SystemExit(f"NPC {newer} has no model that the client can draw")
        if None in heads:
            self.problems.append(f"NPC {newer} has no chat head, because a model of it is too large")
            heads = []
        colours = shape.colours
        # One animation for all directions if the turns cannot be played.
        ways = [walk] * 4 if walk is not None else shape.walk
        ways = [self._animation(newer, way, "walk") for way in ways]
        ways = [ways[0] if way is None else way for way in ways]
        standing = self._animation(newer, shape.stand if stand is None else stand, "stand")
        for animation in extra:
            self._animation(newer, animation, "animation")

        numbers = lambda values: b"".join(value.to_bytes(2, "big") for value in values)
        out = bytearray([1, len(models)]) + numbers(models)
        if shape.name and shape.name != b"null":
            out += b"\x02" + shape.name + b"\n"
        out += bytes([12, shape.size])
        if standing is not None:
            out += b"\x0d" + numbers([standing])
        if ways[0] is not None:
            out += b"\x11" + numbers(ways)
        kept = self.kept_options.get(newer, ())
        for attribute, text in sorted(shape.options.items()):
            option = text.decode("latin-1")
            if attribute - 29 != without and (option not in self.left_out or option in kept):
                out += bytes([attribute]) + text + b"\n"
        if colours:
            out += bytes([40, len(colours)]) + b"".join(numbers(pair) for pair in colours)
        if heads:
            out += bytes([60, len(heads)]) + numbers(heads)
        out += bytes(sorted(shape.marks))
        for attribute, (size, value) in sorted(shape.values.items()):
            out += bytes([attribute]) + value.to_bytes(size, "big")
        out.append(0)

        added = self.count
        if added > self.LIMIT:
            raise ValueError("no room for another NPC")
        self.data += out
        self.index += len(out).to_bytes(2, "big")
        self.index[:2] = (added + 1).to_bytes(2, "big")
        self.numbers[newer] = added
        return added


class Graphics:
    """Adds newer graphics behind the 377 ones: those on an NPC or a tile for a moment, and projectiles."""

    MOST_COLOURS = 6

    def __init__(self, data, newer, animations, model):
        self.data, self.count = bytearray(data), u16(data, 0)
        self.newer = newer.files(2, 13)
        self.animations, self.model = animations, model
        self.numbers = {}

    @staticmethod
    def _read(data):
        reader, model, animation, kept = Reader(data), None, None, bytearray()
        while attribute := reader.take(1):
            if attribute in (1, 3):
                model = reader.take(2 if attribute == 1 else 4)
            elif attribute == 2:
                animation = reader.take(2)
            elif attribute in (4, 5, 6, 7, 8):
                # The size, the turn and the light.
                size = 2 if attribute < 7 else 1
                kept += bytes([attribute]) + reader.take(size).to_bytes(size, "big")
            elif attribute == 40:
                # The client has an attribute for each old colour, from 40 on, and one for each new colour, from 50 on.
                count = reader.take(1)
                if count > Graphics.MOST_COLOURS:
                    raise ValueError(f"{count} colours change, but the client has room for {Graphics.MOST_COLOURS}")
                for index in range(count):
                    for first in (40, 50):
                        kept += bytes([first + index]) + reader.take(2).to_bytes(2, "big")
            else:
                raise ValueError(f"unknown attribute {attribute}")
        return model, animation, bytes(kept)

    def add(self, listed):
        """Adds graphics in their order."""
        shapes = {newer: self._read(self.newer[newer]) for newer in listed}
        for newer, (model, animation, kept) in shapes.items():
            # Graphics with the same model share it, so it has to fit the animations of all of them.
            plays = [other for shape, other, _ in shapes.values() if shape == model and other is not None]
            number = self.model(model, self.animations.skin([model], plays)[0])
            moves = None if animation is None else self.animations.number(animation)
            if number is None or animation is not None and moves is None:
                raise SystemExit(f"the client cannot show graphic {newer}")
            self.data += b"\x01" + number.to_bytes(2, "big")
            if moves is not None:
                self.data += b"\x02" + moves.to_bytes(2, "big")
            self.data += kept + b"\0"
            self.numbers[newer] = self.count
            self.count += 1

    def write(self):
        self.data[:2] = self.count.to_bytes(2, "big")
        return bytes(self.data)


class Items:
    """
    Adds newer items behind the 377 ones: first those that players can own, and then those that animations put into a hand,
    which the server gives to nobody.
    """

    # The attributes that nothing needs, with their sizes: where an item is worn, trade, weight, category and placeholder.
    LEFT_OUT = {13: 1, 14: 1, 15: 0, 27: 1, 65: 0, 75: 2, 94: 2, 148: 2, 160: 0, 251: 0}
    # Each names an item that only has the picture of a stack, and the amount from which on a stack looks like it.
    STACKS = range(100, 110)
    # The newer numbers of the attributes that name a model, with the 377 ones: what is worn over the sleeves and what
    # is worn third, for a man and a woman, and the heads that are shown when talking.
    MODELS = {46: 24, 47: 78, 49: 26, 50: 79, 51: 90, 52: 92, 53: 91, 54: 93}
    # The attributes that the 377 cache has in the same form, with their sizes: how far an item is tilted in its picture,
    # stretching, light and team.
    COPIED = {95: 2, 110: 2, 111: 2, 112: 2, 113: 1, 114: 1, 115: 1}
    OPTIONS = range(30, 40)
    # The options of weapons that hold charges.
    CHARGE_OPTIONS = (b"Check", b"Uncharge")

    def __init__(self, archive, newer, model, left_out=(), left_out_of=None):
        """
        :param left_out: the options that items which players own do not get.
        :param left_out_of: more such options, by the newer number of the item.
        """
        self.data, self.index = bytearray(archive[name_hash("obj.dat")]), bytearray(archive[name_hash("obj.idx")])
        self.newer = newer.files(2, 10)
        self.model = model
        self.left_out = left_out
        self.left_out_of = left_out_of or {}
        self.numbers = {}
        # The 377 numbers of the models that items show in the inventory and on interfaces.
        self.pictures = set()
        # The attributes, newer items and amounts of the stacks of each item that players own, by its newer number.
        self.stacks = {}

    def own(self, listed):
        """Adds the items that players can own. They come first, so that their numbers never change."""
        if self.numbers:
            raise SystemExit("items that players own have to be added before those of animations")
        for newer in listed:
            self.numbers[newer] = self._add(newer, True)

    def show_stacks(self):
        """
        Gives the items that players own the pictures of their stacks. Those are items of their own and come behind all
        that players own, so that they change none of their numbers.
        """
        for newer, stacks in self.stacks.items():
            self._append(self.numbers[newer], b"".join(
                bytes([attribute]) + self.number(picture).to_bytes(2, "big") + amount.to_bytes(2, "big")
                for attribute, picture, amount in stacks))

    def number(self, newer):
        """The 377 number of a newer item."""
        if newer not in self.numbers:
            self.numbers[newer] = self._add(newer)
        return self.numbers[newer]

    def _add(self, newer, owned=False):
        reader, out = Reader(self.newer[newer]), bytearray()
        # A note names the item that it stands for and the paper that it looks like. Such an item names its note too,
        # which the 377 cache has no place for.
        link = paper = None
        while attribute := reader.take(1):
            if attribute == 44:
                out += b"\x01" + self._picture(newer, reader)
            elif attribute in self.MODELS:
                out += bytes([self.MODELS[attribute]]) + self._shape(newer, reader)
            elif attribute in (45, 48):
                # In the hand of a man or a woman, with how much higher it is held.
                out += bytes([23 if attribute == 45 else 25]) + self._shape(newer, reader) + bytes([reader.take(1)])
            elif attribute in (4, 5, 6, 7, 8):
                out += bytes([attribute]) + reader.take(2).to_bytes(2, "big")
            elif attribute in (2, 3):
                out += bytes([attribute]) + reader.text(0) + b"\n"
            elif attribute in self.OPTIONS:
                option = reader.text(0)
                if owned and option not in self.left_out and option not in self.left_out_of.get(newer, ()):
                    out += bytes([attribute]) + option + b"\n"
            elif attribute == 12:
                value = reader.take(4)
                if owned:
                    out += b"\x0c" + value.to_bytes(4, "big")
            elif attribute == 11:
                out += b"\x0b"
            elif attribute == 97:
                link = reader.take(2)
            elif attribute == 98:
                paper = reader.take(2)
            elif attribute in self.COPIED:
                size = self.COPIED[attribute]
                out += bytes([attribute]) + reader.take(size).to_bytes(size, "big")
            elif attribute == 16:
                # Only for members, which has no value of its own.
                out += b"\x10" if owned else b""
            elif attribute == 40:
                pairs = reader.take(1)
                out += bytes([40, pairs]) + b"".join(reader.take(2).to_bytes(2, "big") for _ in range(2 * pairs))
            elif attribute == 249:
                self._skip_parameters(reader)
            elif attribute in self.STACKS:
                stack = attribute, reader.take(2), reader.take(2)
                if owned:
                    self.stacks.setdefault(newer, []).append(stack)
            elif attribute in self.LEFT_OUT:
                reader.take(self.LEFT_OUT[attribute])
            else:
                raise SystemExit(f"item {newer} has the unknown attribute {attribute}")
        if paper is not None:
            if link not in self.numbers:
                raise SystemExit(f"item {newer} is the note of {link}, which has to be listed before it")
            out += b"\x61" + self.numbers[link].to_bytes(2, "big") + b"\x62" + paper.to_bytes(2, "big")
        out += b"\0"
        added = u16(self.index, 0)
        self.data += out
        self.index += len(out).to_bytes(2, "big")
        self.index[:2] = (added + 1).to_bytes(2, "big")
        self.data[:2] = self.index[:2]
        return added

    def restyle(self, listed):
        """
        Gives 377 items the models, colours and view that they have in the newer game, where they have the same numbers.
        Their name, options and value stay.
        """
        for item in listed:
            self._append(item, self._look(item))

    def _append(self, item, attributes):
        """Puts attributes behind those of an item that is there already. The last value of an attribute counts."""
        start = 2 + sum(u16(self.index, 2 + 2 * before) for before in range(item))
        size = u16(self.index, 2 + 2 * item)
        new = bytes(self.data[start:start + size])[:-1] + attributes + b"\0"
        self.data[start:start + size] = new
        self.index[2 + 2 * item:4 + 2 * item] = len(new).to_bytes(2, "big")

    def _look(self, item):
        reader, out = Reader(self.newer[item]), bytearray()
        # How far the item is turned and moved in its picture, which the newer game leaves out when it is 0.
        view = dict.fromkeys((5, 6, 7, 8, 95), 0)
        while attribute := reader.take(1):
            if attribute == 44:
                out += b"\x01" + self._picture(item, reader)
            elif attribute in self.MODELS:
                out += bytes([self.MODELS[attribute]]) + self._shape(item, reader)
            elif attribute in (45, 48):
                out += bytes([23 if attribute == 45 else 25]) + self._shape(item, reader) + bytes([reader.take(1)])
            elif attribute in (4, 5, 6, 7, 8, 95):
                view[attribute] = reader.take(2)
            elif attribute == 40:
                pairs = reader.take(1)
                out += bytes([40, pairs]) + b"".join(reader.take(2).to_bytes(2, "big") for _ in range(2 * pairs))
            elif attribute in (2, 3) or attribute in self.OPTIONS:
                reader.text(0)
            elif attribute == 12:
                reader.take(4)
            elif attribute in (97, 98):
                reader.take(2)
            elif attribute == 249:
                self._skip_parameters(reader)
            elif attribute in self.STACKS:
                reader.take(4)
            elif attribute in self.LEFT_OUT:
                reader.take(self.LEFT_OUT[attribute])
            elif attribute not in (11, 16):
                raise SystemExit(f"item {item} has the attribute {attribute}, which its look cannot have")
        return bytes(out) + b"".join(bytes([part]) + value.to_bytes(2, "big") for part, value in view.items())

    @staticmethod
    def _skip_parameters(reader):
        """What the scripts of the newer game know about an item, such as its bonuses."""
        for _ in range(reader.take(1)):
            is_text = reader.take(1)
            reader.take(3)
            if is_text:
                reader.text(0)
            else:
                reader.take(4)

    def _picture(self, newer, reader):
        number = self._shape(newer, reader)
        self.pictures.add(int.from_bytes(number, "big"))
        return number

    def _shape(self, newer, reader):
        number = self.model(reader.take(4))
        if number is None:
            raise SystemExit(f"a model of item {newer} is too large for the client")
        return number.to_bytes(2, "big")

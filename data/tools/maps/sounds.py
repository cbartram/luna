"""
Adds sounds of the newer cache to the sounds of the 377 one. Both games store them the same way, as instructions for a
synthesizer, so a sound moves over unchanged and keeps its Old School number.
"""
from cache_files import name_hash, read_archive, u16, write_archive

SOUNDS = 4
SOUND_ARCHIVE = 8
END = 0xffff


class SoundReader:
    """Walks over a sound the way the 377 client does, to find where it ends."""

    INSTRUMENTS, OSCILLATORS = 10, 10

    def __init__(self, data, at=0):
        self.data, self.at = data, at

    def skip(self, size):
        self.at += size
        if self.at > len(self.data):
            raise ValueError("it ends too early")

    def byte(self):
        self.skip(1)
        return self.data[self.at - 1]

    def short(self):
        self.skip(2)
        return u16(self.data, self.at - 2)

    def smart(self):
        first = self.byte()
        return first if first < 128 else (first << 8 | self.byte()) - 0x8000

    def present(self):
        """Whether an optional part follows. Its first byte belongs to it, a missing one is a single 0."""
        if self.byte():
            self.at -= 1
            return True
        return False

    def segments(self):
        self.skip(self.byte() * 4)

    def envelope(self):
        self.skip(9)
        self.segments()

    def filter(self):
        pairs = self.byte()
        if not pairs:
            return
        directions = pairs >> 4, pairs & 15
        first, second, changing = self.short(), self.short(), self.byte()
        self.skip(sum(directions) * 4)
        for direction, count in enumerate(directions):
            self.skip(4 * sum(changing >> direction * 4 + pair & 1 for pair in range(count)))
        if changing or first != second:
            self.segments()

    def instrument(self):
        self.envelope()
        self.envelope()
        for _ in range(3):
            if self.present():
                self.envelope()
                self.envelope()
        for _ in range(self.OSCILLATORS):
            if not self.smart():
                break
            self.smart()
            self.smart()
        self.smart()
        self.smart()
        self.skip(4)
        self.filter()

    def sound(self):
        for _ in range(self.INSTRUMENTS):
            if self.present():
                self.instrument()
        self.skip(4)


class Sounds:
    # The client keeps its sounds in an array of this size.
    LIMIT = 5000

    def __init__(self, classic, newer):
        self.classic, self.newer = classic, newer
        self.archive = read_archive(classic.read(0, SOUND_ARCHIVE))
        self.data = bytearray(self.archive[name_hash("sounds.dat")])
        self.numbers = set()
        reader = SoundReader(self.data)
        while (number := reader.short()) != END:
            self.numbers.add(number)
            reader.sound()
        if reader.at != len(self.data):
            raise SystemExit("the 377 sounds do not end where they should")

    def add(self, numbers):
        for number in numbers:
            if number in self.numbers:
                raise SystemExit(f"the cache has a sound {number} already")
            if number >= self.LIMIT:
                raise SystemExit(f"the client has no room for sound {number}")
            files = list(self.newer.files(SOUNDS, number).values())
            if len(files) != 1:
                raise SystemExit(f"the newer cache has no sound {number}")
            reader = SoundReader(files[0])
            try:
                reader.sound()
            except ValueError as problem:
                raise SystemExit(f"the client cannot read sound {number}: {problem}")
            if reader.at != len(files[0]):
                raise SystemExit(f"the client cannot read sound {number}: {len(files[0]) - reader.at} bytes are left")
            self.data[-2:] = number.to_bytes(2, "big") + files[0] + END.to_bytes(2, "big")
            self.numbers.add(number)

    def save(self):
        self.archive[name_hash("sounds.dat")] = bytes(self.data)
        self.classic.write(0, SOUND_ARCHIVE, write_archive(self.archive))

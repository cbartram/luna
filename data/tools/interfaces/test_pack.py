"""
Tests of the packer that need no cache: python -I data/tools/interfaces/test_pack.py

@author cbartram
"""
import os
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))

import pack  # noqa: E402
import screens  # noqa: E402
import sprites  # noqa: E402
import widgets  # noqa: E402
from cache_files import name_hash, read_archive, write_archive  # noqa: E402
from layout import (BAR_WIDTH, Interface, Items, Layer, Options, Rect, Sprite, Text, progress_bar,  # noqa: E402
                    window)

# A layer of the cache with one rectangle, in an archive that declares 18,786 ids.
OLD_WIDGETS = (18_786).to_bytes(2, "big") + b"\xff\xff\x00\x05" + b"".join(
    widget_id.to_bytes(2, "big") + widgets.encode(widget) for widget_id, widget in (
        (5, {"type": widgets.LAYER, "width": 512, "height": 334, "children": [(6, -3, 4)]}),
        (6, {"type": widgets.RECTANGLE, "width": 1, "height": 1, "colour": 7})))


class FakeCache:
    def __init__(self):
        index = name_hash("index.dat")
        self.files = {3: write_archive({name_hash("data"): OLD_WIDGETS}),
                      4: write_archive({index: b"old headers", name_hash("old.dat"): b"old pixels"})}

    def read(self, store, file):
        return self.files[file]

    def write(self, store, file, content):
        self.files[file] = content


class FakeNewer:
    """Every sprite is one red pixel."""

    def __init__(self, alpha=None):
        self.alpha = alpha

    def files(self, index, group):
        flags = bytes([0, 1]) if self.alpha is None else bytes([2, 1, self.alpha])
        pixels = flags + (0xff0000).to_bytes(3, "big")
        header = (1).to_bytes(2, "big") * 2 + bytes([1]) + bytes(4) + (1).to_bytes(2, "big") * 2
        return {0: pixels + header + (1).to_bytes(2, "big")}


def screen(name="screen", first=None, parts=1):
    return Interface(name, first=first, parts=[Rect(f"part{i}", 0, 0, 1, 1) for i in range(parts)])


def numbers_of(interfaces):
    return {name: widget_id for numbered in interfaces for name, widget_id, _ in numbered}


def rects(*names, **options):
    return Interface("s", parts=[Rect(name, 0, 0, 1, 1) for name in names], **options)


class NumbersTest(unittest.TestCase):
    def written(self, interfaces, known):
        with tempfile.TemporaryDirectory() as folder:
            pack.write_numbers(Path(folder), interfaces, known)
            path = Path(folder) / pack.NUMBERS_FILE
            return path.read_bytes(), pack.read_numbers(path)

    def test_new_screens_are_numbered_in_order(self):
        numbered = pack.number_screens([screen("a"), screen("test", first=19_900), screen("b")])
        self.assertEqual([("a", 18_786), ("a.part0", 18_787)], [(n, i) for n, i, _ in numbered[0]])
        self.assertEqual(18_788, numbered[2][0][1])
        self.assertEqual([(18_787, 0, 0)], numbered[0][0][2]["children"])

    def test_a_part_added_in_the_middle_moves_no_number(self):
        _, known = self.written(pack.number_screens([rects("a", "c"), screen("later")]), {})
        numbers = numbers_of(pack.number_screens([rects("a", "b", "c"), screen("later")], known))
        self.assertEqual(known, {name: numbers[name] for name in known})
        self.assertEqual(max(known.values()) + 1, numbers["s.b"])

    def test_the_number_of_a_removed_part_is_not_used_again(self):
        _, known = self.written(pack.number_screens([rects("a", "b")]), {})
        content, after = self.written(pack.number_screens([rects("a")], known), known)
        self.assertIn(b'"-s.b": 18788', content)
        self.assertEqual(known, after)
        numbers = numbers_of(pack.number_screens([rects("a", "new")], after))
        self.assertEqual(18_789, numbers["s.new"])
        self.assertEqual(18_788, numbers_of(pack.number_screens([rects("a", "b")], after))["s.b"])

    def test_over_added_later_moves_no_number(self):
        def shown(over):
            return Interface("s", parts=[Sprite("button", 0, 0, 1, 1, sprite="x,0", over=over),
                                         Rect("after", 0, 0, 1, 1)])

        _, known = self.written(pack.number_screens([shown(None)]), {})
        numbered = pack.number_screens([shown("x,1")], known)
        numbers = numbers_of(numbered)
        self.assertEqual(known, {name: numbers[name] for name in known})
        self.assertEqual({18_789, 18_790}, {numbers["s.button.over"], numbers["s.button.over_sprite"]})
        widgets_by_name = {name: widget for name, _, widget in numbered[0]}
        self.assertEqual(numbers["s.button.over"], widgets_by_name["s.button"]["hover"])

    def test_a_test_screen_grows_in_its_own_range(self):
        known = numbers_of(pack.number_screens([screen("a"), screen("test", first=19_900)]))
        numbers = numbers_of(pack.number_screens([screen("a", parts=2), screen("test", first=19_900, parts=2)], known))
        self.assertEqual((18_788, 19_902), (numbers["a.part1"], numbers["test.part1"]))

    def test_two_runs_give_the_same_file(self):
        first, known = self.written(pack.number_screens([screen("a", parts=3)]), {})
        second, _ = self.written(pack.number_screens([screen("a", parts=3)], known), known)
        self.assertEqual(first, second)
        self.assertEqual(b'{\n  "a": 18786,\n  "a.part0": 18787,\n  "a.part1": 18788,\n  "a.part2": 18789\n}\n', first)

    def test_the_committed_file_is_up_to_date(self):
        known = pack.read_numbers(pack.KNOWN)
        content, _ = self.written(pack.number_screens(screens.SCREENS + screens.TEST_SCREENS, known), known)
        self.assertEqual(pack.KNOWN.read_text("utf-8").splitlines(), content.decode().splitlines())

    def test_a_file_that_does_not_fit_stops(self):
        with self.assertRaisesRegex(SystemExit, "its screen takes"):
            pack.number_screens([screen("a")], {"a": 19_900})
        with self.assertRaisesRegex(SystemExit, "its screen takes"):
            pack.number_screens([screen("a", first=19_950)], {"a": 19_900})
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / pack.NUMBERS_FILE
            with self.assertRaisesRegex(SystemExit, "cannot read"):
                pack.read_numbers(path)
            for content, message in (('{"a": 18786, "-b": 18786}', "twice"), ('{"a": 18786, "-a": 18787}', "twice"),
                                     ('{"a": 20001}', "free ids")):
                path.write_text(content, "utf-8")
                with self.assertRaisesRegex(SystemExit, message):
                    pack.read_numbers(path)

    def test_an_id_used_twice_stops(self):
        with self.assertRaisesRegex(SystemExit, "used twice"):
            pack.number_screens([screen("a", first=19_900), screen("b", first=19_901)])

    def test_a_name_used_twice_stops(self):
        with self.assertRaisesRegex(SystemExit, "used twice"):
            pack.number_screens([screen("a"), screen("a")])

    def test_an_id_of_the_cache_stops(self):
        with self.assertRaisesRegex(SystemExit, "which has to be"):
            pack.number_screens([screen(first=18_000)])
        taken = pack.number_screens([screen()])
        data = pack.add_widgets(OLD_WIDGETS, taken)
        with self.assertRaisesRegex(SystemExit, "used twice, the cache already has it"):
            pack.add_widgets(data, taken)

    def test_the_ids_of_the_drawn_buttons_stop(self):
        self.assertEqual(19_999, pack.number_screens([screen(first=19_998)])[0][1][1])
        with self.assertRaisesRegex(SystemExit, "20001"):
            pack.number_screens([screen(first=19_999)])
        with self.assertRaisesRegex(SystemExit, "end at 19899"):
            pack.number_screens([screen("b")], {"a": 19_899})

    def test_input_that_would_be_dropped_stops(self):
        for part, message in ((Items("p", 0, 0, 1, 1, options=tuple("abcdef")), "holds 5"),
                              (Layer("p", 0, 0, 1, 1, option="Go"), "cannot be a button"),
                              (Layer("p", 0, 0, 1, 1, close=True), "cannot be a button"),
                              (Rect("p", 0, 0, 1, 1, option="Go", close=True), "only be one"),
                              (Rect("", 0, 0, 1, 1), "no name")):
            with self.assertRaisesRegex(SystemExit, message):
                pack.number_screens([Interface("s", parts=[part])])


class SharedPartsTest(unittest.TestCase):
    def read(self, *parts):
        """The widgets of a screen with these parts, by their names without that of the screen."""
        numbered = pack.number_screens([Interface("s", parts=list(parts))])[0]
        return {name.partition(".")[2]: (widget_id, widget) for name, widget_id, widget in numbered}

    def test_a_window_is_in_the_middle_with_its_frame_first_and_a_close_button(self):
        read = self.read(window(460, 247, "Box", parts=[Rect("inside", 1, 2, 3, 4)]))
        layer_id, layer = read["window"]
        self.assertEqual([(layer_id, 26, 43)], read[""][1]["children"])
        self.assertEqual(read["frame"][0], layer["children"][0][0])
        self.assertEqual("ge_frame_460x247,0", read["frame"][1]["sprite"])
        self.assertEqual((read["inside"][0], 1, 2), layer["children"][-1])
        self.assertEqual("Box", read["title"][1]["text"])
        self.assertEqual(widgets.CLOSE, read["close"][1]["action"])

    def test_the_first_option_is_the_last_button_and_each_has_its_own_layer(self):
        read = self.read(Options("slot", 5, 6, 7, 8, options=("View", "Abort", "Modify")))
        layers = [read[f"slot.{number}.layer"] for number in (3, 2, 1)]
        self.assertEqual([(widget_id, 5, 6) for widget_id, _ in layers], read[""][1]["children"])
        for number, option in enumerate(("View", "Abort", "Modify"), 1):
            button_id, button = read[f"slot.{number}"]
            self.assertEqual((widgets.BUTTON, option, widgets.TEXT, ""),
                             (button["action"], button["option"], button["type"], button["text"]))
            self.assertEqual([(button_id, 0, 0)], read[f"slot.{number}.layer"][1]["children"])

    def test_options_without_a_text_stop(self):
        for part in (Options("o", 0, 0, 1, 1), Options("o", 0, 0, 1, 1, options=("a", "")),
                     Options("o", 0, 0, 1, 1, options=("a",), close=True),
                     # Without its comma this is a string, not a tuple of one option.
                     Options("o", 0, 0, 1, 1, options=("View offer"))):
            with self.assertRaisesRegex(SystemExit, "list of options"):
                self.read(part)

    def test_an_empty_bar_has_its_boxes_just_left_of_the_layer(self):
        read = self.read(*progress_bar("bar", 10, 20))
        layer = read["bar"][1]
        self.assertEqual((BAR_WIDTH, 13), (layer["width"], layer["height"]))
        places = {child: (x, y) for child, x, y in layer["children"]}
        for colour, value in (("orange", 0xd88020), ("green", 0x005f00), ("red", 0x8f0000)):
            box_id, box = read[f"bar.{colour}"]
            self.assertEqual(((-BAR_WIDTH, 0), BAR_WIDTH, value, True),
                             (places[box_id], box["width"], box["colour"], box["filled"]))
        # The shades lie over the boxes, so they come behind them.
        self.assertEqual([read["bar.shade_top"][0], read["bar.shade_left"][0]],
                         [child for child, _, _ in layer["children"]][-2:])

    def test_a_frame_gets_a_sheet_of_its_size(self):
        cache = FakeCache()
        interfaces = pack.number_screens([Interface("a", parts=[window(100, 80, "A")]),
                                          Interface("b", parts=[window(100, 80, "B")])])
        self.assertEqual(["ge_frame_100x80"], pack.drawn_sheets(interfaces))
        pack.pack(cache, FakeNewer(), {}, interfaces)
        media = read_archive(cache.read(0, 4))
        width, height, frame = sprites.read_sheet(media, "ge_frame_100x80", 0, name_hash)
        self.assertEqual((100, 80, 100, 80), (width, height, frame["width"], frame["height"]))
        # Every sprite of the fake cache is one red pixel, so the tiled background fills all inside the outer pixel.
        self.assertEqual((0xff0000, 255), frame["pixels"][40 * 100 + 50])

    def test_a_slot_frame_and_a_cut_button_get_sheets_of_their_names(self):
        cache = FakeCache()
        interfaces = pack.number_screens([Interface("a", parts=[
            Sprite("slot", 0, 0, 115, 110, sprite="ge_slot_115x110,0"),
            Sprite("button", 0, 0, 1, 1, sprite="ge_cut_812_1x1,0"),
        ])])
        pack.pack(cache, FakeNewer(), {}, interfaces)
        media = read_archive(cache.read(0, 4))
        width, height, _ = sprites.read_sheet(media, "ge_slot_115x110", 0, name_hash)
        self.assertEqual((115, 110), (width, height))
        self.assertEqual([(0xff0000, 255)], sprites.read_sheet(media, "ge_cut_812_1x1", 0, name_hash)[2]["pixels"])

    def test_a_button_that_is_cut_larger_than_it_is_stops(self):
        with self.assertRaisesRegex(SystemExit, "cannot be cut"):
            sprites.cut_button(FakeNewer(), 812, 2, 1)

    def test_a_window_smaller_than_its_corners_stops(self):
        for width, height in ((49, 80), (100, 59)):
            with self.assertRaisesRegex(SystemExit, "too small"):
                sprites.window_frame(FakeNewer(), width, height)


class PackTest(unittest.TestCase):
    def test_every_part_reads_back_and_old_widgets_stay(self):
        parts = [Layer("layer", 1, 2, 30, 40, parts=[Text("text", -1, 0, 9, 9, text="a\\nb")], hidden=True, scroll=90),
                 Sprite("sprite", 0, 0, 9, 9, sprite="s,0", over="s,1", option="Go"),
                 Items("items", 0, 0, 2, 3, options=("Examine",)),
                 Rect("rect", 0, 0, 9, 9, colour=1, filled=True, close=True)]
        data = pack.add_widgets(OLD_WIDGETS, pack.number_screens([Interface("a", parts=parts)]))
        self.assertEqual(OLD_WIDGETS[2:], data[2:len(OLD_WIDGETS)])
        count, read = widgets.decode(data)
        self.assertEqual(max(read) + 1, count)
        self.assertEqual({18_786}, {widget["parent"] for widget_id, widget in read.items() if widget_id > 6})
        by_type = {widget["type"]: widget for widget_id, widget in read.items() if widget_id > 6}
        self.assertIn(90, [widget.get("scroll") for widget in read.values()])
        self.assertEqual("a\\nb", by_type[widgets.TEXT]["text"])
        self.assertEqual(["Examine", "", "", "", ""], by_type[widgets.INVENTORY]["options"])
        self.assertEqual(widgets.CLOSE, by_type[widgets.RECTANGLE]["action"])
        sprite = next(widget for widget in read.values() if widget.get("sprite") == "s,0")
        self.assertEqual((widgets.BUTTON, "Go"), (sprite["action"], sprite["option"]))
        over = read[sprite["hover"]]
        self.assertTrue(over["hidden"])
        self.assertEqual("s,1", read[over["children"][0][0]]["sprite"])

    def test_sheets_are_added_behind_the_old_files(self):
        cache = FakeCache()
        pack.pack(cache, FakeNewer(), {"new": (1, 2)}, [])
        media = read_archive(cache.read(0, 4))
        self.assertEqual(b"old pixels", media[name_hash("old.dat")])
        self.assertTrue(media[name_hash("index.dat")].startswith(b"old headers"))
        self.assertEqual([(0xff0000, 255)], sprites.read_sheet(media, "new", 1, name_hash)[2]["pixels"])
        self.assertEqual(FakeCache().files[3], cache.files[3])

    def test_alpha_bytes_that_are_all_0_leave_the_frame_opaque(self):
        for alpha, pixel in ((0, (0xff0000, 255)), (255, (0xff0000, 255))):
            self.assertEqual([pixel], sprites.read_newer(FakeNewer(alpha).files(8, 1)[0])[2][0]["pixels"])

    def test_a_sheet_that_exists_stops(self):
        with self.assertRaisesRegex(SystemExit, "already has"):
            pack.pack(FakeCache(), FakeNewer(), {"old": (1,)}, [])

    def test_an_archive_past_the_limit_stops(self):
        # Random bytes do not compress.
        cache = FakeCache()
        cache.files[4] = write_archive({name_hash("index.dat"): b"", name_hash("big.dat"): os.urandom(600_000)})
        with self.assertRaisesRegex(SystemExit, "too large"):
            pack.pack(cache, FakeNewer(), {}, [])

    def test_partly_see_through_pixels_are_blended(self):
        self.assertEqual(0x800000, sprites.blend(0xff0000, 128, 0x000000))
        self.assertEqual(0x0000ff, sprites.blend(0x0000ff, 255, 0xffffff))
        self.assertEqual(1, sprites.blend(0x000000, 255, 0xffffff))


if __name__ == "__main__":
    unittest.main()

"""
Tests of the packer that need no cache: python -I data/tools/interfaces/test_pack.py

@author cbartram
"""
import os
import re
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
        # An item index of 2,000 items.
        self.files = {2: write_archive({name_hash("obj.idx"): (2_000).to_bytes(2, "big")}),
                      3: write_archive({name_hash("data"): OLD_WIDGETS}),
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

    def test_a_bar_can_be_wider(self):
        read = self.read(*progress_bar("bar", 0, 0, 290))
        self.assertEqual(292, read["bar.outline"][1]["width"])
        self.assertEqual((290, 290), (read["bar"][1]["width"], read["bar.green"][1]["width"]))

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
            Sprite("stone", 0, 0, 20, 20, sprite="ge_stone_1040_20x20,0"),
        ])])
        pack.pack(cache, FakeNewer(), {}, interfaces)
        media = read_archive(cache.read(0, 4))
        width, height, _ = sprites.read_sheet(media, "ge_slot_115x110", 0, name_hash)
        self.assertEqual((115, 110), (width, height))
        self.assertEqual([(0xff0000, 255)], sprites.read_sheet(media, "ge_cut_812_1x1", 0, name_hash)[2]["pixels"])
        self.assertEqual((20, 20), sprites.read_sheet(media, "ge_stone_1040_20x20", 0, name_hash)[:2])

    def test_the_rows_of_a_list_are_a_sheet_with_every_other_one_faded(self):
        width, height, frame = sprites.generated(FakeNewer(), "ge_rows_4_2x12")
        self.assertEqual((2, 12), (width, height))
        solid, faded, line = (0xff0000, 255), (0xff0000, sprites.ROW_FADE), (sprites.ROW_LINE, 255)
        rows = [frame["pixels"][y * 2] for y in range(12)]
        self.assertEqual([solid] * 3 + [line] + [faded] * 3 + [line] + [solid] * 3 + [line], rows)

    def test_rows_that_do_not_fill_their_sheet_stop(self):
        with self.assertRaisesRegex(SystemExit, "whole rows"):
            sprites.list_rows(FakeNewer(), 46, 448, 100)

    def test_a_button_that_is_cut_larger_than_it_is_stops(self):
        with self.assertRaisesRegex(SystemExit, "cannot be cut"):
            sprites.cut_button(FakeNewer(), 812, 2, 1)

    def test_a_stone_button_is_drawn_at_the_size_in_its_name(self):
        width, height, frame = sprites.generated(FakeNewer(), "ge_stone_1040_40x20")
        self.assertEqual((40, 20, 40, 20), (width, height, frame["width"], frame["height"]))
        # The fake sprites are one red pixel, which fills all inside the outer pixel.
        self.assertEqual((0xff0000, 255), frame["pixels"][10 * 40 + 20])

    def test_a_stone_button_smaller_than_its_corners_stops(self):
        with self.assertRaisesRegex(SystemExit, "too small"):
            sprites.stone_button(FakeNewer(), 1040, 17, 20)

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
        cache.files[4] = write_archive({name_hash("index.dat"): b"", name_hash("big.dat"): os.urandom(2_000_000)})
        with self.assertRaisesRegex(SystemExit, "too large"):
            pack.pack(cache, FakeNewer(), {}, [])

    def test_an_archive_that_the_client_reads_is_written(self):
        cache = FakeCache()
        cache.files[4] = write_archive({name_hash("index.dat"): b"", name_hash("big.dat"): os.urandom(700_000)})
        self.assertGreater(pack.pack(cache, FakeNewer(), {}, [])[4], 700_000)

    def test_partly_see_through_pixels_are_blended(self):
        self.assertEqual(0x800000, sprites.blend(0xff0000, 128, 0x000000))
        self.assertEqual(0x0000ff, sprites.blend(0x0000ff, 255, 0xffffff))
        self.assertEqual(1, sprites.blend(0x000000, 255, 0xffffff))


class PartOfAnInterfaceTest(unittest.TestCase):
    def test_it_goes_on_top_of_the_377_interface_and_belongs_to_it(self):
        numbered = pack.number_screens([Interface("a", into=(5, 7, -8), parts=[Rect("rect", 1, 2, 3, 4)])])
        root, rect = (widget_id for _, widget_id, _ in numbered[0])
        _, read = widgets.decode(pack.add_widgets(OLD_WIDGETS, numbered))
        self.assertEqual([(6, -3, 4), (root, 7, -8)], read[5]["children"])
        self.assertEqual([(rect, 1, 2)], read[root]["children"])
        self.assertEqual({5}, {widget["parent"] for widget in read.values()})
        self.assertEqual(7, read[6]["colour"])

    def test_it_stops_without_a_layer_to_go_into(self):
        for missing in (6, 9):
            with self.assertRaises(SystemExit):
                pack.add_widgets(OLD_WIDGETS, pack.number_screens([Interface("a", into=(missing, 0, 0), parts=[])]))


class ItemListTest(unittest.TestCase):
    def test_the_list_is_what_the_exchange_lists_and_is_tradeable(self):
        with tempfile.TemporaryDirectory() as folder:
            definitions = Path(folder)
            (definitions / "items").mkdir()
            (definitions / "items.jsonc").write_text(
                '/* "a" */\n[{"id": 7, "tradeable": true}, // Fire // cape\n {"id": 9, "tradeable": false},'
                ' {"id": 3, "tradeable": true}, {"id": 4, "tradeable": true}]', encoding="utf-8")
            (definitions / "items" / "exchange.jsonc").write_text(
                '[{"id": 9, "limit": 1}, {"id": 7, "limit": 1}, {"id": 8, "limit": 1}, {"id": 3, "limit": 1}]',
                encoding="utf-8")
            self.assertEqual([3, 7], pack.exchange_items(definitions))

    def test_the_shipped_list_is_the_exchange_list_without_what_cannot_be_traded(self):
        listed = (pack.DEFINITIONS / "items" / "exchange.jsonc").read_text("utf-8")
        entries = re.findall(r"\{[^{}]*\}", (pack.DEFINITIONS / "items.jsonc").read_text("utf-8"))
        tradeable = {int(re.search(r'"id": (\d+)', entry)[1]) for entry in entries if '"tradeable": true' in entry}
        # The server takes no team cape, whatever its flag says.
        tradeable -= set(range(4315, 4414, 2))
        expected = sorted({int(number) for number in re.findall(r'\{"id": (\d+)', listed)} & tradeable)
        self.assertEqual(expected, pack.exchange_items())
        self.assertNotIn(6570, expected)

    def test_an_id_that_the_cache_does_not_have_stops(self):
        interfaces = pack.number_screens([Interface("exchange_offers", parts=[Text("detail.hint", 0, 0, 9, 9)])])
        with self.assertRaisesRegex(SystemExit, "2000"):
            pack.pack(FakeCache(), FakeNewer(), {}, interfaces, [5, 2_000])

    def test_it_is_a_file_of_the_interface_archive_and_names_the_hint(self):
        cache = FakeCache()
        interfaces = pack.number_screens([Interface("exchange_offers", parts=[
            Text("detail.hint", 0, 0, 9, 9)])])
        pack.pack(cache, FakeNewer(), {}, interfaces, [2, 1_000])
        archive = read_archive(cache.read(0, 3))
        self.assertEqual([name_hash("data"), name_hash("exchange_items.dat")], list(archive))
        hint = numbers_of(interfaces)["exchange_offers.detail.hint"]
        self.assertEqual(b"".join(number.to_bytes(2, "big") for number in (hint, 2, 2, 1_000)),
                         archive[name_hash("exchange_items.dat")])

    def test_screens_without_the_hint_stop(self):
        with self.assertRaisesRegex(SystemExit, "exchange_offers.detail.hint"):
            pack.pack(FakeCache(), FakeNewer(), {}, pack.number_screens([screen()]), [2])


class ExchangeScreensTest(unittest.TestCase):
    """Which button of the exchange is where and what it says, so that two that are swapped fail."""

    # The name of each button under `detail`: the layer that holds it, its place in that layer, its option and its text.
    BUTTONS = {
        "setup.quantity_minus": ("setup", 8, 4, "Remove 1", None),
        "setup.quantity_plus": ("setup", 190, 4, "Add 1", None),
        "setup.price_minus": ("setup", 220, 4, "Lower by 1 coin", None),
        "setup.price_plus": ("setup", 444, 4, "Raise by 1 coin", None),
        "setup.quantity_1": ("setup", 10, 21, "Add 1", "+1"),
        "setup.quantity_10": ("setup", 51, 21, "Add 10", "+10"),
        "setup.quantity_100": ("setup", 92, 21, "Add 100", "+100"),
        "setup.quantity_more": ("setup", 133, 21, "Add 1,000 or all", "+1K"),
        "setup.quantity_type": ("setup", 174, 21, "Enter quantity", "..."),
        "setup.price_down": ("setup", 263, 21, "Lower by 5%", "-5%"),
        "setup.price_guide": ("setup", 304, 21, "Guide price", ""),
        "setup.price_type": ("setup", 345, 21, "Enter price", "..."),
        "setup.price_up": ("setup", 386, 21, "Raise by 5%", "+5%"),
        "setup.price_own_down_options": ("setup", 222, 26, ("Lower by your percentage", "Customise"), "X%"),
        "setup.price_own_up_options": ("setup", 427, 26, ("Raise by your percentage", "Customise"), "X%"),
        "confirm.confirm": ("confirm", 160, 13, "Confirm", "Confirm"),
        "warning.no": ("warning", 194, 34, "No", "No"),
        "warning.yes": ("warning", 330, 34, "Yes", "Yes"),
        "status.abort": ("status.abortable", 0, 0, "Abort offer", None),
        "status.items_options": ("status", 369, 12, ("Collect-notes", "Collect-items", "Bank"), None),
        "status.coins_options": ("status", 418, 12, ("Collect", "Bank"), None),
        "choose.choose": ("choose", 0, 0, "Choose item", ""),
        "back": ("", 11, 217, "Back", None),
    }
    # The buttons beside the slots, with the whole name of the layer that holds them.
    SLOTS_BUTTONS = {
        "history": ("window", 8, 7, "History", "History"),
        "repeat": ("slots", 3, -1, "Repeat Offer", "Repeat Offer"),
        "collect_options": ("slots", 384, -1, ("Collect to inventory", "Collect to bank"), "Collect"),
    }

    def setUp(self):
        # Every part of the window by its name, with the name of the layer that holds it.
        self.parts = {}

        def walk(parts, layer):
            for part in parts:
                self.parts[part.name] = (part, layer)
                walk(getattr(part, "parts", []), part.name)

        walk(screens.SCREENS[0].parts, "")

    def test_each_button_is_in_its_place_and_says_what_it_does(self):
        found = {}
        for name, (part, layer) in self.parts.items():
            option = tuple(part.options) if isinstance(part, Options) else part.option
            if not name.startswith("detail.") or not option:
                continue
            short = name.removeprefix("detail.")
            text = self.parts.get(name.removesuffix("_options") + "_text")
            said = text[0].text if text else getattr(part, "text", None)
            found[short] = (layer.removeprefix("detail").removeprefix("."), part.x, part.y, option, said)
        self.assertEqual(self.BUTTONS, found)

    def test_each_button_beside_the_slots_is_in_its_place_and_says_what_it_does(self):
        found = {}
        for name in self.SLOTS_BUTTONS:
            part, layer = self.parts[name]
            option = tuple(part.options) if isinstance(part, Options) else part.option
            found[name] = (layer, part.x, part.y, option, self.parts[name.removesuffix("_options") + "_text"][0].text)
        self.assertEqual(self.SLOTS_BUTTONS, found)

    def test_the_packer_writes_buttons_that_the_server_takes(self):
        packed = {name: widget for numbered in pack.number_screens(screens.SCREENS) for name, _, widget in numbered}
        detail = [*(name for name in self.BUTTONS if not name.endswith("_options")),
                  *(f"setup.price_own_{way}_options.{number}" for way in ("down", "up") for number in (1, 2)),
                  *(f"status.items_options.{number}" for number in (1, 2, 3)),
                  *(f"status.coins_options.{number}" for number in (1, 2))]
        buttons = ["history", "repeat", "collect_options.1", "collect_options.2",
                   *(f"slot{slot}.{part}" for slot in range(1, 9) for part in ("buy", "sell", "options.1", "options.2")),
                   *(f"detail.{name}" for name in detail)]
        expected = {f"exchange_offers.{name}": widgets.BUTTON for name in buttons}
        expected["exchange_offers.close"] = widgets.CLOSE
        box_buttons = ["inventory", "bank",
                       *(f"box{box}.items_options.{number}" for box in range(1, 9) for number in range(1, 5)),
                       *(f"box{box}.coins_options.{number}" for box in range(1, 9) for number in range(1, 3))]
        expected.update({f"collection_box.{name}": widgets.BUTTON for name in box_buttons})
        expected["collection_box.close"] = widgets.CLOSE
        expected.update({"exchange_history.exchange": widgets.BUTTON, "exchange_history.close": widgets.CLOSE})
        expected["anvil.limbs"] = widgets.BUTTON
        self.assertEqual(expected, {name: widget["action"] for name, widget in packed.items() if widget.get("action")})
        for name in buttons:
            self.assertTrue(packed[f"exchange_offers.{name}"]["option"], name)
        for name in box_buttons:
            self.assertTrue(packed[f"collection_box.{name}"]["option"], name)
        # Of all the grids only the player's own items and the pictures of the history have an option.
        self.assertEqual({"exchange_items.items": ("Offer",), "exchange_history.items": ("Buy-offer",)},
                         {name: tuple(widget["options"]) for name, widget in packed.items()
                          if widget["type"] == widgets.INVENTORY and any(widget.get("options") or ())})

    def test_each_text_lies_on_its_button(self):
        for name, (part, layer) in self.parts.items():
            if not name.endswith("_text") or name.removesuffix("_text") not in self.parts:
                continue
            button, button_layer = self.parts[name.removesuffix("_text")]
            self.assertEqual(button_layer, layer, name)
            self.assertTrue(button.x <= part.x and part.x + part.width <= button.x + button.width, name)
            self.assertTrue(button.y <= part.y and part.y + part.height <= button.y + button.height, name)

    def test_nothing_that_says_yes_lies_where_confirm_was(self):
        def box(name):
            part, layer = self.parts[name]
            top = self.parts[layer][0]
            return top.x + part.x, top.y + part.y, part.width, part.height

        confirm, yes = box("detail.confirm.confirm"), box("detail.warning.yes")
        self.assertTrue(yes[0] >= confirm[0] + confirm[2] or yes[0] + yes[2] <= confirm[0]
                        or yes[1] >= confirm[1] + confirm[3] or yes[1] + yes[3] <= confirm[1], (confirm, yes))


class CollectionBoxTest(unittest.TestCase):
    """Where the eight boxes of the collection box are, and which button is where and what it says."""

    def setUp(self):
        self.box = next(screen for screen in screens.SCREENS if screen.name == "collection_box")
        self.window = self.box.parts[0]
        self.parts = {part.name: part for part in self.window.parts}

    def test_the_window_and_the_boxes_are_in_their_places(self):
        self.assertEqual((460, 247, "Collection Box"),
                         (self.window.width, self.window.height, self.parts["title"].text))
        places = [(x, y) for y in (44, 128) for x in (15, 125, 235, 345)]
        for number, (x, y) in enumerate(places, start=1):
            for name in (f"box{number}.frame", f"box{number}.offer"):
                part = self.parts[name]
                self.assertEqual((x, y, 100, 74), (part.x, part.y, part.width, part.height), name)
            self.assertTrue(self.parts[f"box{number}.offer"].hidden)

    def test_each_button_of_a_box_is_on_its_item_box_and_says_what_it_does(self):
        for number in range(1, 9):
            inside = {part.name: part for part in self.parts[f"box{number}.offer"].parts}
            for kind, x, options in (
                    ("items", 8, ("Collect-notes", "Collect-items", "Collect", "Bank")),
                    ("coins", 52, ("Collect", "Bank"))):
                button = inside[f"box{number}.{kind}_options"]
                self.assertEqual((x, 30, 40, 36, options),
                                 (button.x, button.y, button.width, button.height, tuple(button.options)))
                under = inside[f"box{number}.{kind}_box"]
                self.assertEqual((x, 30), (under.x, under.y))
                grid = inside[f"box{number}.{kind}"]
                self.assertEqual((x + 4, 32), (grid.x, grid.y))

    def test_each_button_below_the_boxes_is_in_its_place_and_says_what_it_does(self):
        for name, x, text, option in (("inventory", 140, "Inventory", "Collect to inventory"),
                                      ("bank", 235, "Bank", "Collect to bank")):
            button = self.parts[name]
            self.assertEqual((x, 211, 85, 22, option),
                             (button.x, button.y, button.width, button.height, button.option))
            label = self.parts[f"{name}_text"]
            self.assertEqual((x, text), (label.x, label.text))


class TradeHistoryTest(unittest.TestCase):
    """Where the rows of the trade history are, and that each part of a row stays in it."""

    def setUp(self):
        history = next(screen for screen in screens.SCREENS if screen.name == "exchange_history")
        window = history.parts[0]
        self.window = {part.name: part for part in window.parts}
        self.rows = {part.name: part for part in self.window["list"].parts}

    def test_the_window_and_the_list_are_those_of_interface_383(self):
        listed = self.window["list"]
        self.assertEqual((10, 40, 448, 250, 40 * 46), (listed.x, listed.y, listed.width, listed.height, listed.scroll))
        self.assertEqual("Grand Exchange Trade History", self.window["title"].text)
        self.assertEqual("Exchange", self.window["exchange"].option)

    def test_one_sprite_and_one_grid_cover_every_row(self):
        background, items = self.rows["rows"], self.rows["items"]
        self.assertEqual((0, 0, 448, 1840, "ge_rows_46_448x1840,0"),
                         (background.x, background.y, background.width, background.height, background.sprite))
        self.assertEqual((1, 40, ("Buy-offer",)), (items.width, items.height, items.options))
        self.assertEqual(46, 32 + items.pad_y)
        self.assertEqual("items", self.window["list"].parts[-1].name)

    def test_five_widgets_of_each_row_stay_in_it(self):
        kinds = ("buy_bag", "sell_bag", "type", "name", "coins")
        self.assertEqual(2 + 40 * len(kinds), len(self.rows))
        for row in range(40):
            for kind in kinds:
                part = self.rows[f"row{row + 1}.{kind}"]
                self.assertTrue(46 * row <= part.y and part.y + part.height <= 46 * (row + 1), part.name)
                self.assertTrue(part.x + part.width <= 448, part.name)

if __name__ == "__main__":
    unittest.main()

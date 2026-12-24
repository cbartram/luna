"""
What the packer adds to the cache: the sprite sheets, the screens of the game and the test screens.

A widget keeps its number by the name of its screen and part, see `imported_widgets.json`. Renaming one gives it a new
number.

@author cbartram
"""
from layout import BOLD, Interface, Items, Options, Rect, SMALL, Sprite, Text, WHITE, progress_bar, window

# The sheets and the numbers of their frames in the newer cache.
SHEETS = {
    "ge_close": (535, 536),
    "ge_divider": tuple(range(987, 997)),
    "ge_background": (1040,),
    "ge_sell_bag": (1106, 1107),
    "ge_buy_bag": (1108, 1109),
    "ge_button": (1110, 1111),
    "ge_guide_price": (1112,),
    "ge_search": (1113,),
    "ge_minus_plus": (1116, 1117),
    "ge_buy_sell": (1118, 1119),
    "ge_item_box": (1120, 1121),
    "ge_back": (1122,),
    "ge_status": (1126, 1127),
}

# The screens that players get.
SCREENS = []

# Only packed with --test. They have fixed places at the end of the free numbers, so they never move those of a screen.
TEST_SCREENS = [
    Interface("exchange_test", first=19900, parts=[
        Rect("background", 106, 70, 300, 190, colour=0x494034, filled=True),
        Rect("outline", 106, 70, 300, 190, colour=0x5a5245),
        Rect("inner_outline", 107, 71, 298, 188, colour=0x383023),
        Text("title", 106, 78, 300, 16, text="Grand Exchange test", font=BOLD, centred=True),
        Sprite("close", 376, 76, 26, 23, sprite="ge_close,0", over="ge_close,1", close=True),
        Text("text", 114, 108, 284, 14, text="Packed text", colour=WHITE, centred=True),
        Sprite("bag", 126, 140, 35, 35, sprite="ge_buy_bag,0", over="ge_buy_bag,1"),
        Sprite("item_box", 236, 140, 40, 36, sprite="ge_item_box,0"),
        Items("item", 240, 142, 1, 1),
        Sprite("confirm", 346, 140, 35, 35, sprite="ge_button,0", over="ge_button,1", option="Confirm"),
        Text("hint", 106, 230, 300, 12, text="Confirm sends a button to the server.", font=SMALL, centred=True),
    ]),
    # The empty window with three progress bars, and a button with three options over the first one.
    Interface("exchange_parts", first=19930, parts=[
        window(484, 304, "Grand Exchange", parts=[
            *progress_bar("empty", 24, 100),
            *progress_bar("part", 188, 100),
            *progress_bar("full", 352, 100),
            Options("slot", 24, 100, 107, 15, options=("View offer", "Abort offer", "Modify offer")),
            Text("hint", 6, 140, 472, 12, text="Right click the first bar.", font=SMALL, centred=True),
        ]),
    ]),
]

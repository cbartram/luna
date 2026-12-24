"""
What the packer adds to the cache: the sprite sheets, the screens of the game and the test screens.

A widget keeps its number by the name of its screen and part, see `imported_widgets.json`. Renaming one gives it a new
number.

@author cbartram
"""
from layout import BOLD, Interface, Items, Layer, Options, Rect, SMALL, Sprite, Text, WHITE, progress_bar, window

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
    # A button of 85 by 22 pixels, and the same while the mouse points at it.
    "ge_box_button": (812, 813),
}

# The colour of the name of the item in an offer slot.
ITEM_NAME = 0xffb83f


def offer_slot(number, x, y):
    """
    One of the eight offer slots, 115 by 110 pixels: the layer `empty` with a bag to buy and one to sell, and the layer
    `offer` with what is being traded. The server shows one of the two.
    """
    name = f"slot{number}"

    def bag(kind, left, sprite, option):
        return [Rect(f"{name}.{kind}_box", left, 43, 46, 45, colour=0x5a5245),
                Sprite(f"{name}.{kind}", left + 5, 48, 35, 35, sprite=f"{sprite},0", over=f"{sprite},1", option=option)]

    return [
        Sprite(f"{name}.frame", x, y, 115, 110, sprite="ge_slot_115x110,0"),
        Layer(f"{name}.empty", x, y, 115, 110, parts=[
            Text(f"{name}.empty_title", 0, 4, 115, 16, text="Empty", font=BOLD, centred=True),
            *bag("buy", 7, "ge_buy_bag", "Create Buy offer"),
            *bag("sell", 62, "ge_sell_bag", "Create Sell offer"),
        ]),
        Layer(f"{name}.offer", x, y, 115, 110, hidden=True, parts=[
            Text(f"{name}.type", 0, 4, 115, 16, text="Buy", font=BOLD, centred=True),
            Sprite(f"{name}.item_box", 4, 32, 40, 36, sprite="ge_item_box,0"),
            Items(f"{name}.item", 6, 34, 1, 1),
            Text(f"{name}.item_name", 46, 34, 65, 32, colour=ITEM_NAME, font=SMALL),
            *progress_bar(f"{name}.bar", 4, 74),
            Text(f"{name}.price", 3, 92, 109, 12, font=SMALL, centred=True),
            # Last, so that the options are above everything else in the slot and the first one is the left click.
            Options(f"{name}.options", 0, 0, 115, 110, options=("View offer", "Abort offer")),
        ]),
    ]


def offer_slots():
    """The screen with the eight offer slots, which the server opens. Positions are those of client scripts 793 and 794."""
    slots = [part
             for row, y in enumerate((26, 144))
             for column, x in enumerate((3, 120, 237, 354))
             for part in offer_slot(row * 4 + column + 1, x, y)]
    return Interface("exchange_offers", parts=[
        window(484, 304, "Grand Exchange", parts=[
            Sprite("history", 8, 7, 47, 20, sprite="ge_cut_812_47x20,0", over="ge_cut_813_47x20,0", option="History"),
            Text("history_text", 8, 11, 47, 12, text="History", font=SMALL, centred=True),
            # The contents. A later screen of the same window can take their place.
            Layer("slots", 6, 40, 472, 258, parts=[
                Sprite("repeat", 3, -1, 85, 22, sprite="ge_box_button,0", over="ge_box_button,1", option="Repeat Offer"),
                Text("repeat_text", 3, 4, 85, 12, text="Repeat Offer", font=SMALL, colour=WHITE, centred=True),
                Text("prompt", 0, 4, 472, 12, text="Select an offer slot to set up or view an offer.", font=SMALL,
                     centred=True),
                Sprite("collect", 384, -1, 85, 22, sprite="ge_box_button,0", over="ge_box_button,1"),
                Text("collect_text", 384, 4, 85, 12, text="Collect", font=SMALL, colour=WHITE, centred=True),
                Options("collect_options", 384, -1, 85, 22, options=("Collect to inventory", "Collect to bank")),
                *slots,
            ]),
        ]),
    ])

# The screens that players get.
SCREENS = [offer_slots()]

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

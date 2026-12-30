"""
What the packer adds to the cache: the sprite sheets, the screens of the game and the test screens.

A widget keeps its number by the name of its screen and part, see `imported_widgets.json`. Renaming one gives it a new
number.

@author cbartram
"""
from layout import (BOLD, Interface, Items, Layer, ORANGE, Options, Rect, SMALL, Sprite, Text, WHITE, progress_bar,
                    window)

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
# The colours of the two outlines of a box, and of the field that a value stands in.
OUTLINE, INNER_OUTLINE, FIELD = 0x5a5245, 0x383023, 0x342d24
# The colour of the description of an item and of a value.
VALUE = ITEM_NAME = 0xffb83f
# The width of the inside of the progress bar of an offer's status. `ExchangeOfferDetail` in luna has it too.
STATUS_BAR = 290
# The width of the inside of the progress bar of a box of the collection box. `CollectionBoxInterface` has it too.
BOX_BAR = 38
# The rows of the trade history and their height, and the colour of what a taxed sale says about its price and tax.
# `ExchangeHistoryInterface` in luna has the first two.
HISTORY_ROWS, HISTORY_ROW = 40, 46
TAXED = 0x9f9f9f



def stone(width, height):
    """How a stone button of this size looks, and how while the mouse points at it: with a darker inside."""
    return tuple(f"ge_stone_{fill}_{width}x{height},0" for fill in (1040, 897))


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
            # The contents, and what takes their place while one offer is set up or looked at.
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
            offer_detail(),
        ]),
    ])


def box(name, x, y, width, height):
    """The double outline of a box."""
    return [Rect(f"{name}_outline", x, y, width, height, colour=OUTLINE),
            Rect(f"{name}_inner", x + 1, y + 1, width - 2, height - 2, colour=INNER_OUTLINE)]


def small(name, x, y, width, text="", colour=ORANGE):
    """A line of small text in the middle of its width."""
    return Text(name, x, y, width, 12, text=text, font=SMALL, colour=colour, centred=True)


def button(name, x, y, text, option):
    """A button of 35 by 25 pixels with its text on it. The sprite is 35 by 35 and starts 5 pixels higher."""
    return [Sprite(name, x, y, 35, 35, sprite="ge_button,0", over="ge_button,1", option=option),
            small(f"{name}_text", x, y + 11, 35, text)]


def own_button(name, x, y, option):
    """The button of the player's own percentage, which a right click changes."""
    return [Sprite(name, x, y, 35, 35, sprite="ge_button,0", over="ge_button,1"),
            small(f"{name}_text", x, y + 11, 35, "X%"),
            Options(f"{name}_options", x, y + 5, 35, 25, options=(option, "Customise"))]


def box_button(name, x, y, width, height, sprites, text, option, font=SMALL):
    """A button with white text in its middle. `sprites` are how it looks, and how while pointed at."""
    return [Sprite(name, x, y, width, height, sprite=sprites[0], over=sprites[1], option=option),
            Text(f"{name}_text", x, y + (height - 12) // 2, width, 12, text=text, font=font, colour=WHITE,
                 centred=True)]


def offer_detail():
    """
    What the window shows of one offer in place of the eight slots, 472 by 258 pixels: its item, quantity, price and
    total. The server shows below them either the controls that set an offer up or what has become of a placed one.
    Positions are those of client scripts 773, 779, 807, 819 and 821.
    """
    buttons = [("quantity_1", 10, "+1", "Add 1"), ("quantity_10", 51, "+10", "Add 10"),
               ("quantity_100", 92, "+100", "Add 100"), ("quantity_more", 133, "+1K", "Add 1,000 or all"),
               ("quantity_type", 174, "...", "Enter quantity")]
    price_buttons = [("price_down", 263, "-5%", "Lower by 5%"), ("price_guide", 304, "", "Guide price"),
                     ("price_type", 345, "...", "Enter price"), ("price_up", 386, "+5%", "Raise by 5%")]
    return Layer("detail", 6, 40, 472, 258, hidden=True, parts=[
        Sprite("detail.item_panel", 3, 0, 150, 91, sprite="ge_slot_150x91,0"),
        Sprite("detail.name_panel", 152, 0, 317, 91, sprite="ge_slot_317x91,0"),
        Text("detail.type", 3, 4, 150, 16, text="Buy offer", font=BOLD, centred=True),
        Text("detail.name", 162, 4, 297, 16, font=BOLD),
        Text("detail.description", 165, 29, 296, 60, colour=VALUE, font=SMALL),
        Sprite("detail.item_box", 58, 31, 40, 36, sprite="ge_item_box,0"),
        Items("detail.item", 62, 33, 1, 1),
        Sprite("detail.guide_icon", 20, 68, 20, 18, sprite="ge_guide_price,0"),
        small("detail.guide", 23, 72, 130),
        Layer("detail.buy", 128, 5, 20, 18, hidden=True, parts=[
            Sprite("detail.buy.sign", 0, 0, 20, 18, sprite="ge_buy_sell,0"),
        ]),
        Layer("detail.sell", 128, 5, 20, 18, hidden=True, parts=[
            Sprite("detail.sell.sign", 0, 0, 20, 18, sprite="ge_buy_sell,1"),
        ]),
        Layer("detail.choose", 58, 31, 40, 36, hidden=True, parts=[
            Sprite("detail.choose.search", 0, 0, 20, 18, sprite="ge_search,0"),
            Text("detail.choose.choose", 0, 0, 40, 36, text="", option="Choose item"),
        ]),
        *box("detail.quantity_box", 3, 93, 213, 76),
        *box("detail.price_box", 215, 93, 254, 76),
        Text("detail.quantity_title", 3, 98, 213, 16, text="Quantity:", font=BOLD, centred=True),
        Text("detail.price_title", 215, 98, 254, 16, text="Price per item:", font=BOLD, centred=True),
        Rect("detail.quantity_field", 33, 118, 153, 20, colour=FIELD, filled=True),
        Rect("detail.price_field", 245, 118, 194, 20, colour=FIELD, filled=True),
        small("detail.quantity", 33, 122, 153, colour=VALUE),
        small("detail.price", 245, 122, 194, colour=VALUE),
        Rect("detail.total_field", 30, 172, 412, 20, colour=FIELD, filled=True),
        Text("detail.total", 30, 174, 412, 16, font=BOLD, colour=WHITE, centred=True),
        # A total that is too long for one line of the bold font stands here in two small ones.
        Text("detail.total_long", 30, 171, 412, 22, font=SMALL, colour=WHITE, centred=True),
        Rect("detail.divider", 1, 193, 470, 1, colour=OUTLINE),
        Rect("detail.divider_shade", 1, 194, 470, 1, colour=INNER_OUTLINE),
        Sprite("detail.back", 11, 217, 30, 23, sprite="ge_back,0", option="Back"),
        # What to type while a number is asked for, whose prompt in the chatbox only says "Enter amount:".
        small("detail.hint", 1, 197, 470),
        # Positions in the four layers below are those of the contents less the top of the layer.
        Layer("detail.setup", 0, 115, 472, 56, hidden=True, parts=[
            Sprite("detail.setup.quantity_minus", 8, 4, 20, 18, sprite="ge_minus_plus,0", option="Remove 1"),
            Sprite("detail.setup.quantity_plus", 190, 4, 20, 18, sprite="ge_minus_plus,1", option="Add 1"),
            Sprite("detail.setup.price_minus", 220, 4, 20, 18, sprite="ge_minus_plus,0", option="Lower by 1 coin"),
            Sprite("detail.setup.price_plus", 444, 4, 20, 18, sprite="ge_minus_plus,1", option="Raise by 1 coin"),
            *(part for name, x, text, option in buttons + price_buttons
              for part in button(f"detail.setup.{name}", x, 21, text, option)),
            Sprite("detail.setup.price_guide_icon", 312, 29, 20, 18, sprite="ge_guide_price,0"),
            *own_button("detail.setup.price_own_down", 222, 21, "Lower by your percentage"),
            *own_button("detail.setup.price_own_up", 427, 21, "Raise by your percentage"),
        ]),
        Layer("detail.confirm", 0, 196, 472, 62, hidden=True, parts=[
            *box_button("detail.confirm.confirm", 160, 13, 152, 40, stone(152, 40), "Confirm", "Confirm", BOLD),
        ]),
        Layer("detail.warning", 0, 196, 472, 62, hidden=True, parts=[
            small("detail.warning.first", 50, 3, 420, "This price is less than a tenth of the guide price."),
            small("detail.warning.second", 50, 17, 420, "Do you want to sell for so little?"),
            # "Yes" is beside where "Confirm" was, so that a double click there does not answer.
            *box_button("detail.warning.no", 194, 34, 85, 22, stone(85, 22), "No", "No"),
            *box_button("detail.warning.yes", 330, 34, 85, 22, stone(85, 22), "Yes", "Yes"),
        ]),
        Layer("detail.status", 0, 196, 472, 62, hidden=True, parts=[
            Text("detail.status.progress", 37, 0, 280, 45, font=SMALL, centred=True),
            *progress_bar("detail.status.bar", 53, 43, STATUS_BAR),
            Layer("detail.status.abortable", 325, 11, 20, 20, parts=[
                Sprite("detail.status.abort", 0, 0, 20, 20, sprite="ge_status,0", option="Abort offer"),
            ]),
            Rect("detail.status.collect_field", 356, 0, 115, 61, colour=FIELD, filled=True),
            Sprite("detail.status.items_box", 369, 12, 40, 36, sprite="ge_item_box,0"),
            Sprite("detail.status.coins_box", 418, 12, 40, 36, sprite="ge_item_box,0"),
            Items("detail.status.items", 373, 14, 1, 1),
            Items("detail.status.coins", 422, 14, 1, 1),
            small("detail.status.waiting", 356, 49, 115),
            Options("detail.status.items_options", 369, 12, 40, 36,
                    options=("Collect-notes", "Collect-items", "Bank")),
            Options("detail.status.coins_options", 418, 12, 40, 36, options=("Collect", "Bank")),
        ]),
    ])


def collection_box_slot(number, x, y):
    """
    One of the eight boxes of the collection box, 100 by 74 pixels. The layer `offer` with the progress of its offer, what
    it is of, and what is ready of it shows while the slot of the offer is used: the items on the left, the coins on the
    right. Positions are those of client scripts 789 and 792.
    """
    name = f"box{number}"
    return [
        Sprite(f"{name}.frame", x, y, 100, 74, sprite="ge_panel_100x74,0"),
        Layer(f"{name}.offer", x, y, 100, 74, hidden=True, parts=[
            *progress_bar(f"{name}.bar", 8, 8, width=BOX_BAR, height=16),
            Layer(f"{name}.buy", 49, 8, 20, 18, hidden=True, parts=[
                Sprite(f"{name}.buy.sign", 0, 0, 20, 18, sprite="ge_buy_sell,0"),
            ]),
            Layer(f"{name}.sell", 49, 8, 20, 18, hidden=True, parts=[
                Sprite(f"{name}.sell.sign", 0, 0, 20, 18, sprite="ge_buy_sell,1"),
            ]),
            Items(f"{name}.item", 66, 0, 1, 1),
            Sprite(f"{name}.items_box", 8, 30, 40, 36, sprite="ge_item_box,0"),
            Sprite(f"{name}.coins_box", 52, 30, 40, 36, sprite="ge_item_box,0"),
            Items(f"{name}.items", 12, 32, 1, 1),
            Items(f"{name}.coins", 56, 32, 1, 1),
            small(f"{name}.waiting", 0, 61, 100),
            Options(f"{name}.items_options", 8, 30, 40, 36,
                    options=("Collect-notes", "Collect-items", "Collect", "Bank")),
            Options(f"{name}.coins_options", 52, 30, 40, 36, options=("Collect", "Bank")),
        ]),
    ]


def collection_box():
    """The window that collects from the offers at a bank, which the server opens. Positions are those of interface 402."""
    boxes = [part
             for row, y in enumerate((44, 128))
             for column, x in enumerate((15, 125, 235, 345))
             for part in collection_box_slot(row * 4 + column + 1, x, y)]
    buttons = [part
               for name, x, text, option in (("inventory", 140, "Inventory", "Collect to inventory"),
                                             ("bank", 235, "Bank", "Collect to bank"))
               for part in box_button(name, x, 211, 85, 22, ("ge_box_button,0", "ge_box_button,1"), text, option, SMALL)]
    return Interface("collection_box", parts=[window(460, 247, "Collection Box", parts=[*boxes, *buttons])])


def history_row(number):
    """
    One row of the trade history, 46 pixels high: the bag to buy and the one to sell, of which the server moves one out
    of sight, "Bought:" or "Sold:", the name of the item with the quantity, and the coins. The server moves the last two
    down by what they have fewer lines than fit, and gives the coins of a taxed sale their lines in grey.
    """
    name, top = f"row{number}", (number - 1) * HISTORY_ROW
    return [
        Sprite(f"{name}.buy_bag", 4, top + 5, 35, 35, sprite="ge_buy_bag,0"),
        Sprite(f"{name}.sell_bag", 4, top + 5, 35, 35, sprite="ge_sell_bag,0"),
        Text(f"{name}.type", 42, top + 17, 45, 12, font=SMALL, centred=True),
        Text(f"{name}.name", 128, top + 11, 120, 24, font=SMALL, centred=True),
        Text(f"{name}.coins", 258, top + 5, 188, 36, font=SMALL, colour=TAXED, centred=True),
    ]


def trade_history():
    """
    The last offers that finished, which the server opens. Positions are those of interface 383 and client script 1645.
    The list scrolls through all its rows at once, so one sprite holds their backgrounds and one grid their pictures, and
    the server moves the sprite up by the rows that have no trade.
    """
    height = HISTORY_ROWS * HISTORY_ROW
    return Interface("exchange_history", parts=[
        window(484, 304, "Grand Exchange Trade History", parts=[
            Sprite("exchange", 7, 7, 80, 20, sprite="ge_cut_812_80x20,0", over="ge_cut_813_80x20,0",
                   option="Exchange"),
            Text("exchange_text", 7, 11, 80, 12, text="Exchange", font=SMALL, centred=True),
            Layer("list", 10, 40, 448, 250, scroll=height, parts=[
                Sprite("rows", 0, 0, 448, height, sprite=f"ge_rows_{HISTORY_ROW}_448x{height},0"),
                *[part for number in range(1, HISTORY_ROWS + 1) for part in history_row(number)],
                Items("items", 90, 7, 1, HISTORY_ROWS, options=("Buy-offer",), pad_y=HISTORY_ROW - 32),
            ]),
            Text("empty", 10, 150, 448, 12, font=SMALL, centred=True),
        ]),
    ])


def offer_items():
    """The player's items beside the window, in the place of the tabs, 4 wide and 7 high."""
    return Interface("exchange_items", width=190, height=261, parts=[
        Items("items", 16, 8, 4, 7, options=("Offer",), pad_x=10, pad_y=4),
    ])


def anvil_limbs():
    """
    A button in the head of the 377 anvil screen, across from "Close Window". All 25 places for items on that screen are
    taken when smithing steel.
    """
    return Interface("anvil", width=86, height=12, into=(994, 22, 28), parts=[
        Text("limbs", 0, 0, 86, 11, text="Crossbow limbs", font=SMALL, over_colour=0xffffff, option="Make crossbow limbs"),
    ])


# The screens that players get.
SCREENS = [offer_slots(), offer_items(), collection_box(), trade_history(), anvil_limbs()]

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

"""
The parts that a screen is described with. Positions are relative to the layer that holds the part.

Every part has a name, under which its widget number is written to `imported_widgets.json`: the name of the interface, a
dot and the name of the part. A part with `option` is a button, which the server hears as a click on its number, and one
with `close=True` closes the window. `window` and `progress_bar` build the parts that the screens of the exchange share.

@author cbartram
"""
from dataclasses import dataclass, field

# The fonts of the 377 client, by their number in a widget.
SMALL, PLAIN, BOLD, QUILL = 0, 1, 2, 3
ORANGE = 0xff981f
WHITE = 0xffffff
# The game view of the client in fixed mode.
VIEW_WIDTH, VIEW_HEIGHT = 512, 334
# The inside of a progress bar. `ProgressBar` in luna has the width too.
BAR_WIDTH, BAR_HEIGHT = 105, 13
# The colours of a progress bar by the name of their part, and the one of the part that is not filled.
BAR_COLOURS = {"orange": 0xd88020, "green": 0x005f00, "red": 0x8f0000}
BAR_EMPTY = 0x383128
# How see-through the black is that darkens the top and the left of a progress bar.
BAR_SHADE = 199


@dataclass
class Part:
    name: str
    x: int
    y: int
    width: int
    height: int
    option: str = None
    close: bool = False


@dataclass
class Layer(Part):
    """
    Holds other parts, and cuts off what reaches past it. A hidden one only shows when the server says so. A `scroll`
    height above its own height gives it a scroll bar.
    """
    parts: list = field(default_factory=list)
    hidden: bool = False
    scroll: int = 0


@dataclass
class Rect(Part):
    """An outline, or a filled box. `alpha` makes it see-through: 0 is solid and 255 invisible."""
    colour: int = 0
    filled: bool = False
    alpha: int = 0
    over_colour: int = 0


@dataclass
class Text(Part):
    """Text, which the server can change. `\\n` starts a new line."""
    text: str = ""
    font: int = PLAIN
    colour: int = ORANGE
    centred: bool = False
    shadow: bool = True
    over_colour: int = 0


@dataclass
class Sprite(Part):
    """A sprite, named as `sheet,frame`. `over` is shown in its place while the mouse points at it."""
    sprite: str = ""
    over: str = None


@dataclass
class Frame(Part):
    """The background, border and title line of a window of Old School, drawn into one sprite of this size."""


@dataclass
class Options(Part):
    """
    A button with several options, which shows nothing by itself: put it over the parts that it belongs to. The first
    option is the left click, and the right click menu lists all of them in order. Option 1 is the button `name.1` in the
    layer `name.1.layer`, which the server hides to take the option away, and so on.
    """
    options: tuple = ()


@dataclass
class Items(Part):
    """A grid of item icons, which the server fills. Its width and height count slots of 32 pixels, not pixels."""
    options: tuple = ()
    pad_x: int = 0
    pad_y: int = 0


@dataclass
class Interface:
    """
    A window of its own, opened by the server. It is as large as the game view, 512 by 334, unless said otherwise.
    `first` fixes where the numbers of a test screen start, from 19900 on. Other screens take the next free numbers.
    `into` makes it a part of a 377 interface instead of a window: the number of that interface, and the place there.
    """
    name: str
    parts: list
    width: int = VIEW_WIDTH
    height: int = VIEW_HEIGHT
    first: int = None
    into: tuple = None


def window(width, height, title, parts=()):
    """
    A window in the middle of the game view, with its title and close button, as the parts `window`, `frame`, `title` and
    `close`. The positions of `parts` count from its top left corner. The server can change the title.
    """
    return Layer("window", (VIEW_WIDTH - width) // 2, (VIEW_HEIGHT - height) // 2, width, height, parts=[
        Frame("frame", 0, 0, width, height),
        Text("title", 5, 10, width - 12, 16, text=title, font=BOLD, centred=True),
        Sprite("close", width - 29, 6, 26, 23, sprite="ge_close,0", over="ge_close,1", close=True),
        *parts,
    ])


def progress_bar(name, x, y, width=BAR_WIDTH, height=BAR_HEIGHT):
    """
    The two parts of an empty progress bar: its outline, 2 pixels wider and higher than the inside, and the layer `name`.
    The inside is `width` by `height` pixels. The layer holds a box of each colour just left of it, which the server moves
    right by the number of filled pixels.
    """
    fills = [Rect(f"{name}.{colour_name}", -width, 0, width, height, colour=colour, filled=True)
             for colour_name, colour in BAR_COLOURS.items()]
    return [
        Rect(f"{name}.outline", x, y, width + 2, height + 2),
        Layer(name, x + 1, y + 1, width, height, parts=[
            Rect(f"{name}.background", 0, 0, width, height, colour=BAR_EMPTY, filled=True),
            *fills,
            Rect(f"{name}.shade_top", 0, 0, width, 3, filled=True, alpha=BAR_SHADE),
            Rect(f"{name}.shade_left", 0, 3, 3, height - 3, filled=True, alpha=BAR_SHADE),
        ]),
    ]

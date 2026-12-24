"""
The parts that a screen is described with. Positions are relative to the layer that holds the part.

Every part has a name, under which its widget number is written to `imported_widgets.json`: the name of the interface, a
dot and the name of the part. A part with `option` is a button, which the server hears as a click on its number, and one
with `close=True` closes the window.

@author cbartram
"""
from dataclasses import dataclass, field

# The fonts of the 377 client, by their number in a widget.
SMALL, PLAIN, BOLD, QUILL = 0, 1, 2, 3
ORANGE = 0xff981f
WHITE = 0xffffff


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
    """
    name: str
    parts: list
    width: int = 512
    height: int = 334
    first: int = None

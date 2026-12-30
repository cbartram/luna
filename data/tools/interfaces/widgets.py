"""
The widgets of the revision 377 interface archive, as `JagInterface.parse` in luna-client reads them.

The archive has one file, `data`: the number of widget ids, then every widget with its id. 65535 and an id in front of a
widget name the interface that it and the widgets after it belong to.

@author cbartram
"""

LAYER, INVENTORY, RECTANGLE, TEXT, SPRITE, MODEL, ITEM_LIST, TOOLTIP = 0, 2, 3, 4, 5, 6, 7, 8
BUTTON, SPELL, CLOSE, TOGGLE, SELECT, CONTINUE = 1, 2, 3, 4, 5, 6


class Reader:
    def __init__(self, data, at=0):
        self.data, self.at = data, at

    def number(self, size, signed=False):
        value = int.from_bytes(self.data[self.at:self.at + size], "big", signed=signed)
        self.at += size
        return value

    def byte(self):
        return self.number(1)

    def short(self):
        return self.number(2)

    def string(self):
        end = self.data.index(10, self.at)
        value = self.data[self.at:end].decode("latin-1")
        self.at = end + 1
        return value


def _string(value):
    if "\n" in value:
        raise SystemExit(f"a widget text cannot hold a line break, write \\n instead: {value!r}")
    return value.encode("latin-1") + b"\n"


def _number(value, size):
    return int(value).to_bytes(size, "big", signed=value < 0)


def encode(widget):
    """The bytes of a widget behind its id. `widget` is a dict with the keys that `decode` returns."""
    kind, action = widget["type"], widget.get("action", 0)
    out = bytearray([kind, action]) + _number(0, 2)
    out += _number(widget["width"], 2) + _number(widget["height"], 2)
    out.append(widget.get("alpha", 0))
    hover = widget.get("hover")
    out += bytes([0]) if hover is None else bytes([(hover >> 8) + 1, hover & 0xff])
    out += bytes([0, 0])  # no conditions and no scripts
    if kind == LAYER:
        out += _number(widget.get("scroll", 0), 2)
        out.append(widget.get("hidden", False))
        out += _number(len(widget["children"]), 2)
        for child, x, y in widget["children"]:
            out += _number(child, 2) + _number(x, 2) + _number(y, 2)
    elif kind == INVENTORY:
        out += bytes([0, 0, 0, 0, widget.get("pad_x", 0), widget.get("pad_y", 0)])
        out += bytes(20)  # no pictures for empty slots
        options = widget.get("options", ())
        for option in range(5):
            out += _string(options[option] if option < len(options) else "")
    elif kind == RECTANGLE:
        out.append(widget.get("filled", False))
    elif kind == TEXT:
        out += bytes([widget.get("centred", False), widget["font"], widget.get("shadow", True)])
        out += _string(widget["text"]) + _string("")
    elif kind == SPRITE:
        out += _string(widget["sprite"]) + _string("")
    else:
        raise SystemExit(f"the packer cannot write widgets of type {kind}")
    if kind in (RECTANGLE, TEXT):
        # The colour, the one while a condition holds, and the two while pointed at.
        for colour in (widget["colour"], 0, widget.get("over_colour", 0), 0):
            out += _number(colour, 4)
    if kind == INVENTORY:
        out += _string("") + _string("") + _number(0, 2)  # no spell can be used on the items
    if action in (BUTTON, TOGGLE, SELECT, CONTINUE):
        out += _string(widget.get("option", ""))
    return bytes(out)


def _decode_body(data):
    widget = {"type": data.byte(), "action": data.byte()}
    data.short()
    widget["width"], widget["height"], widget["alpha"] = data.short(), data.short(), data.byte()
    hover = data.byte()
    widget["hover"] = (hover - 1 << 8) + data.byte() if hover else None
    for _ in range(data.byte()):
        data.number(3)
    for _ in range(data.byte()):
        data.number(2 * data.short())
    kind = widget["type"]
    if kind == LAYER:
        widget["scroll"], widget["hidden"] = data.short(), data.byte() == 1
        widget["children"] = [(data.short(), data.number(2, True), data.number(2, True)) for _ in range(data.short())]
    elif kind == 1:
        data.number(3)
    elif kind == INVENTORY:
        data.number(4)
        widget["pad_x"], widget["pad_y"] = data.byte(), data.byte()
        for _ in range(20):
            if data.byte() == 1:
                data.number(4)
                data.string()
        widget["options"] = [data.string() for _ in range(5)]
    elif kind == RECTANGLE:
        widget["filled"] = data.byte() == 1
    if kind in (TEXT, 1):
        widget["centred"], widget["font"], widget["shadow"] = data.byte() == 1, data.byte(), data.byte() == 1
    if kind == TEXT:
        widget["text"] = data.string()
        data.string()
    if kind in (1, RECTANGLE, TEXT):
        widget["colour"] = data.number(4)
    if kind in (RECTANGLE, TEXT):
        data.number(4)
        widget["over_colour"] = data.number(4)
        data.number(4)
    if kind == SPRITE:
        widget["sprite"] = data.string()
        data.string()
    if kind == MODEL:
        for _ in range(4):
            if data.byte():
                data.byte()
        data.number(6)
    if kind == ITEM_LIST:
        data.number(3 + 4 + 4 + 1)
        widget["options"] = [data.string() for _ in range(5)]
    if kind == TOOLTIP:
        widget["text"] = data.string()
    if widget["action"] == SPELL or kind == INVENTORY:
        data.string()
        data.string()
        data.short()
    if widget["action"] in (BUTTON, TOGGLE, SELECT, CONTINUE):
        widget["option"] = data.string()
    return widget


def add_child(data, layer, child, x, y):
    """The widget data with `child` in a layer that it has, on top of what that layer already shows."""
    reader = Reader(data, 2)
    while reader.at < len(data):
        widget_id = reader.short()
        if widget_id == 65535:
            widget_id = (reader.short(), reader.short())[1]
        start = reader.at
        widget = _decode_body(reader)
        if widget_id == layer:
            # A layer with conditions or scripts would lose them.
            if widget["type"] != LAYER or encode(widget) != bytes(data[start:reader.at]):
                raise SystemExit(f"the packer cannot add to widget {layer}")
            widget["children"].append((child, x, y))
            return bytes(data[:start]) + encode(widget) + bytes(data[reader.at:])
    raise SystemExit(f"the cache has no widget {layer}")


def decode(data):
    """The number of declared ids, and every widget by id with the id of its interface in `parent`."""
    reader = Reader(data)
    count = reader.short()
    widgets, parent = {}, -1
    while reader.at < len(data):
        widget_id = reader.short()
        if widget_id == 65535:
            parent, widget_id = reader.short(), reader.short()
        widget = _decode_body(reader)
        widget["parent"] = parent
        widgets[widget_id] = widget
    return count, widgets

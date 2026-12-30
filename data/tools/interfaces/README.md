# Interface packer

Adds new screens and newer sprites to the revision 377 cache. The screens are ordinary 377 interfaces, so the server
opens and fills them with the packets it already has, and the client draws them without new code. The sprites go into the
game cache itself, so a screen looks right without `modernSprites`.

It needs Python 3.8 to 3.13 and the same two caches as the [map importer](../maps/README.md). Neither is in the
repository.

| File | What it holds |
| --- | --- |
| `screens.py` | The sprite sheets, the screens and the test screens. This is the file to edit |
| `layout.py` | The kinds of parts that a screen is described with, and the parts that screens share |
| `pack.py` | Adds `screens.py` to a cache and writes the widget numbers |
| `render.py` | Draws a packed interface to a PNG |
| `widgets.py`, `sprites.py` | The formats of the 377 widgets and sprite sheets |
| `test_pack.py` | Tests that need no cache: `python -I data/tools/interfaces/test_pack.py` |

`release.py` runs the packer after the map importer, from version 4.3.0 on. Older versions are built without it, so that
`release.py --check` still gives the published file.

## The item list

The packer adds `exchange_items.dat` to the interface archive (archive 3 of index 0), for the item search of the client.
It holds the number of the widget `exchange_offers.detail.hint`, the number of items and their ids, each in two bytes:
every item of `data/game/def/items/exchange.jsonc` that `items.jsonc` has as tradeable. A change of either file needs a
new cache version, or players keep searching the old list. The server still checks every id.

## Add an interface

1. Describe it in `screens.py` and append it to `SCREENS`:

   ```python
   Interface("exchange_history", parts=[
       Rect("background", 14, 15, 484, 304, colour=0x494034, filled=True),
       Text("title", 14, 22, 484, 16, text="History", font=BOLD, centred=True),
       Sprite("back", 31, 272, 30, 23, sprite="ge_back,0", option="Back"),
       Sprite("close", 474, 20, 26, 23, sprite="ge_close,0", over="ge_close,1", close=True),
       Layer("list", 24, 55, 464, 200, parts=[
           Items("item", 4, 4, 1, 1, options=("Buy-offer",)),
       ]),
   ])
   ```

   A position is x, then y, inside the interface or the layer that holds the part, followed by width and height. An
   `Items` grid counts its width and height in slots of 32 pixels and takes up to 5 options. The client adds "Examine"
   to them by itself. Text is one of `SMALL`, `PLAIN`, `BOLD` or `QUILL`. `scroll=` on a `Layer` is the height of what it
   scrolls through.

2. A new sprite gets an entry in `SHEETS`: the name of its sheet and the numbers of its frames in the newer cache. A part
   names a frame as `sheet,frame`. A sheet has one palette of 254 colours. Sheet names must be new to the 377 cache and
   must not be names that `ModernSprites` in luna-client replaces. Partly see-through pixels are blended onto
   `BACKGROUND` of `pack.py`, because 377 sprites have none.
3. Pack it and look at it, see below.
4. In the server, take numbers from `data/game/world/imported_widgets.json` by name, such as
   `ImportedWidgets.id("exchange_history.title")`, and check `ImportedWidgets.isInCache("exchange_history")` before
   opening it, because a cache may be older than the screen or lack some of its parts. Register a button with
   `button(ImportedWidgets.id("exchange_history.back")) { ... }`.

A part with `option` is a button. One with `close=True` is a button that closes the window, which the client labels
"Close". A part cannot be both, and a layer can be neither. `over` on a sprite shows another sprite while the mouse points
at it, and `over_colour` does the same for text and boxes.

## Parts that the screens share

`layout.py` builds what more than one screen of the exchange has, and `api.widget` in the server drives it.

```python
Interface("exchange_history", parts=[
    window(484, 304, "Grand Exchange Trade History", parts=[
        *progress_bar("slot1", 24, 100),
        Options("slot1_menu", 24, 60, 115, 110, options=("View offer", "Abort offer", "Modify offer")),
    ]),
])
```

**Window.** `window` is a layer in the middle of the game view with the parts `window`, `frame`, `title` and `close`. The
positions of its parts count from its top left corner, and an interface holds one window. The packer draws the background,
the border and the line under the title into one sprite for each size, such as `ge_frame_484x304`, so a window costs six
widgets whatever its size. The smallest is 50 by 60. The server changes the title as it changes any text.

**Drawn sheets.** A sprite can also name a sheet that the packer draws itself, at the size in its name.
`ge_slot_115x110` is the border of an offer slot with the line under its title, `ge_cut_812_47x20` is button 812 of
the newer cache cut down to 47 by 20 pixels, and `ge_stone_1040_152x40` is a riveted stone button of that size, filled
with sprite 1040. `ge_rows_46_448x1840` is the background of
40 rows of 46 pixels, for a list that scrolls.

**Progress bar.** `progress_bar` takes two places in `parts`, so it is written with a `*`. It is 107 by 15 pixels and
costs eight widgets. Show it with `ProgressBar("exchange_history.slot1").show(plr, BarColour.GREEN, 40)`, or with the
amount done and the total in place of the percent. That sends three small packets.

**Button with several options.** `Options` shows nothing itself. It is a button for each option on the same spot, and the
client lists them all in its right click menu, the first option at the top and on the left click. It costs two widgets for
each option. Register them with `button(OptionButton("exchange_history.slot1_menu").id(1)) { }`, and offer some or all
with `showOnly(plr, 1, 3)` and `showAll(plr)`. Put it behind no other button, so that it alone answers the left click.

The client forgets a moved bar and a hidden option when its window closes, but not when the server opens the screen that
is open already, and the server remembers hidden options. So show every bar and every option each time a screen opens.

A layer is cut off at its own edges only, not at those of the layers around it. A progress bar inside a layer that
scrolls would be drawn past it.

## Part of a 377 interface

`Interface(..., into=(994, 22, 28))` puts its parts into the 377 interface 994 at that place, on top of what is there,
instead of making a window. The server hears a click on them while 994 is open. `anvil_limbs` is one.

## Numbers

A widget keeps its number by its name, `screen.part`, because a released client and the server have to agree on it. The
packer reads the committed `imported_widgets.json`, keeps every number in it, and gives each new widget the next free one,
wherever it stands in `screens.py`. The number of a widget that is gone stays in the file behind a `-` and is never given
to another name. Renaming a part counts as removing it and adding one. Changing the numbers of a published cache needs a
new first part of the version, see [docs/CACHE.md](../../../docs/CACHE.md).

Screens are numbered from 18786 to 19899. A test screen fixes its `first` number, from 19900 to 19999, so that it takes
none of theirs. The client's own drawn buttons begin at 20001.

The packer stops when a name or a number is used twice, when a range is full, when the file does not fit the screens, and
when the interface or the sprite archive grows past the 2,000,000 bytes that the client reads. While no released client has
the screens, which is until 243-4.3.0 is published, `--renumber` numbers everything anew. `--known` reads another file.

`imported_widgets.json` belongs to the screens: commit it with them. `test_pack.py` fails while it is behind them.

## Try it

From the `luna` folder, with the server and the client stopped. `--cache` is a cache from the map importer or a published
one that has no packed screens yet, such as `243-2.0.1`:

```bash
python -I data/tools/interfaces/pack.py --test --cache path/to/cache.zip --newer path/to/newer/cache \
    --numbers data/game/world --out build/screens.zip
python -I data/tools/interfaces/render.py --cache build/screens.zip exchange_test build/exchange_test.png --scale 2
./gradlew installCache -PcacheZip=build/screens.zip
```

Then run `luna-client` with `./gradlew run -PcacheZip=/absolute/path/to/screens.zip`.

The preview shows what the cache holds: no text or item that the server sends, and an empty frame for each item slot.
`--hover exchange_test.confirm` shows what appears while the mouse points at a part.

## The test screens

`--test` adds two screens, which a developer opens in game:

* `exchange_test`, with `::getest`: a text, two sprites, an item and a button.
* `exchange_parts`, with `::geparts`: the empty window, progress bars at 0, 40 and 100 percent, and a button with three
  options over the first bar, which colour the bars.

Players do not get them, because `release.py` never passes `--test`. Their numbers start at 19900 and 19930, so they move
no other screen, and `imported_widgets.json` lists them with or without them. To remove one for good, delete it from
`TEST_SCREENS`, its command and buttons in `developerCmd.kts`, and its tests in `ImportedWidgetsTest` and
`SharedExchangePartsTest`.

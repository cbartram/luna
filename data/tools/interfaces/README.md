# Interface packer

Adds new screens and newer sprites to the revision 377 cache. The screens are ordinary 377 interfaces, so the server
opens and fills them with the packets it already has, and the client draws them without new code. The sprites go into the
game cache itself, so a screen looks right without `modernSprites`.

It needs Python 3.8 to 3.13 and the same two caches as the [map importer](../maps/README.md). Neither is in the
repository.

| File | What it holds |
| --- | --- |
| `screens.py` | The sprite sheets, the screens and the test screen. This is the file to edit |
| `layout.py` | The kinds of parts that a screen is described with |
| `pack.py` | Adds `screens.py` to a cache and writes the widget numbers |
| `render.py` | Draws a packed interface to a PNG |
| `widgets.py`, `sprites.py` | The formats of the 377 widgets and sprite sheets |
| `test_pack.py` | Tests that need no cache: `python -I data/tools/interfaces/test_pack.py` |

`release.py` runs the packer after the map importer, from version 2.1.0 on. Older versions are built without it, so that
`release.py --check` still gives the published file.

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

## Numbers

A widget keeps its number by its name, `screen.part`, because a released client and the server have to agree on it. The
packer reads the committed `imported_widgets.json`, keeps every number in it, and gives each new widget the next free one,
wherever it stands in `screens.py`. The number of a widget that is gone stays in the file behind a `-` and is never given
to another name. Renaming a part counts as removing it and adding one. Changing the numbers of a published cache needs a
new first part of the version, see [docs/CACHE.md](../../../docs/CACHE.md).

Screens are numbered from 18786 to 19899. A test screen fixes its `first` number, from 19900 to 19999, so that it takes
none of theirs. The client's own drawn buttons begin at 20001.

The packer stops when a name or a number is used twice, when a range is full, when the file does not fit the screens, and
when the interface or the sprite archive grows past the 600,000 bytes that the client reads. While no released client has
the screens, which is until 243-2.1.0 is published, `--renumber` numbers everything anew. `--known` reads another file.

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

## The test screen

`--test` adds `exchange_test`: a text, two sprites, an item and a button. A developer opens it with `::getest`. Players do
not get it, because `release.py` never passes `--test`. Its numbers start at 19900, so it moves no other screen, and
`imported_widgets.json` lists them with or without it. To remove it for good, delete it from `TEST_SCREENS`, the `getest`
command and the button below it in `developerCmd.kts`, and `ImportedWidgetsTest.testScreenIsInTheCacheAsDescribedOrNotAtAll`.

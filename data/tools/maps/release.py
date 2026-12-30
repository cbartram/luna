"""
Builds a numbered game cache from two public downloads. See docs/CACHE.md.

    python -I data/tools/maps/release.py 1.1.0     builds version 1.1.0 and writes it into cache.properties
    python -I data/tools/maps/release.py --check   builds the version of cache.properties again and compares, as CI does
"""
import argparse
import hashlib
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
PROPERTIES = ROOT / "cache.properties"
NUMBERS = ROOT / "data" / "game" / "world"
INPUTS = ROOT / "build" / "cache-inputs"
BUCKET = "https://seaweed.kraken-plugins.com/luna-static/cache"

# The unchanged 377 cache.
CLASSIC = "https://github.com/luna-rs/luna-client/releases/download/v1.0/luna-cache.zip"
CLASSIC_SHA256 = "db6401aeb2dc0d3c3b4340dad70488cdb8cddad5e69685772a7effa3e68fe1e2"
# The Old School cache that the new areas come from. OpenRS2 keeps every cache under a fixed number.
NEWER = "https://archive.openrs2.org/caches/runescape/{}/disk.zip"
# The first version with the screens and sprites of data/tools/interfaces and the options of the Grand Exchange. Older
# ones are built without them, so that --check still gives the file that was published.
PACKS_SINCE = "4.3.0"
# The first version with the object that marks the grave of a player.
GRAVE_SINCE = "4.1.0"
# The first version with the items of items.txt.
ITEMS_SINCE = "2.1.0"
# The first version where weapons that hold charges have the options Check and Uncharge.
CHARGE_OPTIONS_SINCE = "4.0.1"
# The first version where the 377 crossbows look as in the newer game.
NEW_LOOKS_SINCE = "15.0.0"


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def download(url, target):
    if not target.is_file():
        print(f"downloading {url}", flush=True)
        target.parent.mkdir(parents=True, exist_ok=True)
        part = target.with_suffix(".part")
        request = urllib.request.Request(url, headers={"User-Agent": "luna-cache-build"})
        with urllib.request.urlopen(request, timeout=60) as source, open(part, "wb") as out:
            shutil.copyfileobj(source, out, 1 << 20)
            size = source.headers.get("Content-Length")
        if size and int(size) != part.stat().st_size:
            raise SystemExit(f"{url} ended after {part.stat().st_size} of {size} bytes, try again")
        part.replace(target)
    return target


def classic_cache():
    archive = download(CLASSIC, INPUTS / "classic.zip")
    if sha256(archive) != CLASSIC_SHA256:
        raise SystemExit(f"{archive} is not the 377 cache, delete it and try again")
    return archive


def newer_cache(number):
    folder = INPUTS / f"openrs2-{number}"
    if not (folder / "main_file_cache.dat2").is_file():
        archive = download(NEWER.format(number), INPUTS / f"openrs2-{number}.zip")
        folder.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(archive) as files:
            # The store goes last, because it tells the next run that the folder is complete.
            for entry in sorted(files.infolist(), key=lambda entry: entry.filename.endswith(".dat2")):
                name = entry.filename.rsplit("/", 1)[-1]
                if name.startswith("main_file_cache."):
                    part = folder / f"{name}.part"
                    with files.open(entry) as source, open(part, "wb") as out:
                        shutil.copyfileobj(source, out, 1 << 20)
                    part.replace(folder / name)
        archive.unlink()
    return folder


def read_properties():
    lines = (line for line in PROPERTIES.read_text("utf-8").splitlines() if line and not line.startswith("#"))
    return dict(line.split("=", 1) for line in lines)


def write_properties(values):
    comments = [line for line in PROPERTIES.read_text("utf-8").splitlines() if line.startswith("#")]
    lines = comments + [f"{key}={value}" for key, value in values.items()]
    PROPERTIES.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def parts(version):
    return [int(part) for part in version.split(".")]


def build(version, newer, numbers, out):
    out.parent.mkdir(parents=True, exist_ok=True)
    importer = Path(__file__).resolve().parent / "import_maps.py"
    older = parts(version) < parts(PACKS_SINCE)
    itemless = parts(version) < parts(ITEMS_SINCE)
    uncharged = parts(version) < parts(CHARGE_OPTIONS_SINCE)
    graveless = parts(version) < parts(GRAVE_SINCE)
    old_looks = parts(version) < parts(NEW_LOOKS_SINCE)
    subprocess.run([sys.executable, "-I", str(importer), "--classic", str(classic_cache()), "--newer", str(newer),
                    "--numbers", str(numbers), "--out", str(out)] + ["--without-exchange"] * older
                   + ["--without-items"] * itemless + ["--without-charge-options"] * uncharged + ["--without-grave"] * graveless
                   + ["--without-new-looks"] * old_looks,
                   check=True)
    if not older:
        packer = Path(__file__).resolve().parents[1] / "interfaces" / "pack.py"
        subprocess.run([sys.executable, "-I", str(packer), "--cache", str(out), "--newer", str(newer),
                        "--numbers", str(numbers), "--known", str(NUMBERS / "imported_widgets.json"),
                        "--out", str(out)], check=True)
    return sha256(out)


def check(pinned, newer):
    out = ROOT / "build" / f"luna-cache-{pinned['revision']}-{pinned['version']}.zip"
    with tempfile.TemporaryDirectory() as folder:
        numbers = Path(folder)
        (numbers / "doors").mkdir()
        actual = build(pinned["version"], newer, numbers, out)
        files = sorted(path.relative_to(numbers) for path in numbers.rglob("*.json"))
        changed = [str(name) for name in files
                   if (numbers / name).read_text("utf-8") != (NUMBERS / name).read_text("utf-8")]
    if changed:
        raise SystemExit(f"these files in {NUMBERS} are not from this cache: {', '.join(changed)}")
    if actual != pinned["sha256"]:
        raise SystemExit(f"the cache has SHA-256 {actual}, but cache.properties says {pinned['sha256']}")
    print(f"{out} is version {pinned['revision']}-{pinned['version']}")


def release(pinned, version, newer):
    if parts(version) <= parts(pinned["version"]):
        raise SystemExit(f"{version} has to be higher than {pinned['version']}, because a published version never changes")
    name = f"luna-cache-{pinned['revision']}-{version}.zip"
    out = ROOT / "build" / name
    actual = build(version, newer, NUMBERS, out)
    write_properties({**pinned, "version": version, "sha256": actual, "url": f"{BUCKET}/{name}"})
    print(f"built {out} and wrote it into {PROPERTIES}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("version", nargs="?", help="the new version, such as 1.1.0")
    parser.add_argument("--check", action="store_true", help="compare with cache.properties instead of changing it")
    parser.add_argument("--newer", type=Path, help="a folder with the newer cache, instead of the download")
    arguments = parser.parse_args()
    if arguments.check == bool(arguments.version):
        parser.error("give either a version or --check")
    if arguments.version and not re.fullmatch(r"\d+\.\d+\.\d+", arguments.version):
        parser.error("a version has three numbers, such as 1.1.0")
    if "ng" in zlib.ZLIB_RUNTIME_VERSION:
        raise SystemExit("this Python compresses with zlib-ng, which gives another file than CI. Use Python 3.13 or older")
    pinned = read_properties()
    newer = arguments.newer or newer_cache(pinned["openrs2"])
    if arguments.check:
        check(pinned, newer)
    else:
        release(pinned, arguments.version, newer)


if __name__ == "__main__":
    main()

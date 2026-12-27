"""
Builds a cache from the areas of this checkout, to try them before a version is published. It has all that the newest
version has, and it writes its numbers into data/game/world, because the server and the tests read them there. Neither
cache.properties nor a published file changes.

    python -I data/tools/maps/trial.py             builds build/luna-cache-trial.zip and writes its numbers
    ./gradlew installCache -PcacheZip=build/luna-cache-trial.zip
    python -I data/tools/maps/trial.py --restore   puts the committed numbers back, before a commit
"""
import argparse
import subprocess
import sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))

from release import ROOT, build, newer_cache, read_properties  # noqa: E402

OUT = ROOT / "build" / "luna-cache-trial.zip"
# A version above every published one, which the build therefore gives everything.
VERSION = "999.0.0"
# The files in data/game/world that a build writes.
NUMBERS = ["data/game/world/imported_*.json", "data/game/world/doors/imported_*.json"]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--restore", action="store_true", help="put the committed number files back and build nothing")
    parser.add_argument("--newer", type=Path, help="a folder with the newer cache, instead of the download")
    arguments = parser.parse_args()
    if arguments.restore:
        subprocess.run(["git", "-C", str(ROOT), "checkout", "--", *NUMBERS], check=True)
        return
    newer = arguments.newer or newer_cache(read_properties()["openrs2"])
    digest = build(VERSION, newer, ROOT / "data" / "game" / "world", OUT)
    print(f"built {OUT} with SHA-256 {digest}")
    print("Do not commit the number files. Put the committed ones back with: python -I data/tools/maps/trial.py --restore")


if __name__ == "__main__":
    main()

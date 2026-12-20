"""Creates the launcher icon as vector drawables from the pixel hero (the same one as the game's,
SPRITES.hero and HERO_COLORS in the server's app/static/sprites.js). Vectors stay sharp at every size, so no PNG per screen density.
Also the 512 px PNG that F-Droid shows in its store (fastlane/metadata).
Standard library only.
Run:  python3 tools/icon.py
"""
import struct
import zlib
from pathlib import Path

# The usual colors the hero uses (k, w, n), then its own body part letters (HERO_COLORS).
COLORS = {"k": "#0E1024", "w": "#E8E8F0", "n": "#8A5A3B",
          "s": "#F2C29B", "S": "#D9A07A", "t": "#856B55", "u": "#775843", "h": "#8A5A3B", "H": "#5A3A24",
          "i": "#4C3220", "I": "#322014", "c": "#4A7FB5", "C": "#2C4F7C", "d": "#294664", "D": "#182B44",
          "L": "#5A3A24", "l": "#322014", "F": "#3B2A22", "f": "#201713"}
HERO = ["......iiiiiiii......", ".....ihhhhhhhhi.....", "....ihhhhhhhhhhi....", "....ihHhhhhhhHhi....",
        "....ihkksssskkhi....", "....tskwsssskwst....", "....uSssssssssSu....", "....tsssskksssst....",
        ".....uSssssssSu.....", "......ukSSSSku......", ".....dkcccccckd.....", "....dccccccccccd....",
        "....dcCccccccCcd....", "...dckcccccccckcd...", "...dckCccccccCkcd...", "...dckCCCCCCCCkcd...",
        "...tsknnnnnnnnkst...", "...ttdccccccccdtt...", "......DCCCCCCD......", "......lLLkkLLl......",
        "......lLLkkLLl......", ".....fFFFkkFFFf.....", ".....ffffffffff....."]
WIDTH = len(HERO[0])
NIGHT = "#1C0A0E"   # the background: Glut, the server's default scheme (the name is older than that)

# An adaptive icon is 108 x 108; Android shows at least the middle 66 x 66 (the rest may be cut
# off by the launcher's mask). The hero is 20 x 23 pixels: 3 units each = 60 x 69, about that.
SIZE, DOT = 108, 3
LEFT = (SIZE - WIDTH * DOT) / 2
TOP = (SIZE - len(HERO) * DOT) / 2

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
STORE_ICON = ROOT / "fastlane" / "metadata" / "android" / "en-US" / "images" / "icon.png"


def path_data(chars):
    """One path per color: a small square for every pixel of these colors."""
    parts = []
    for y, row in enumerate(HERO):
        for x, char in enumerate(row):
            if char in chars:
                parts.append(f"M{LEFT + x * DOT},{TOP + y * DOT}h{DOT}v{DOT}h-{DOT}z")
    return "".join(parts)


def vector(paths):
    body = "".join(f'\n    <path android:fillColor="{color}" android:pathData="{data}" />' for color, data in paths)
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Made by tools/icon.py, change it there. -->\n"
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{SIZE}dp" android:height="{SIZE}dp"\n'
            f'    android:viewportWidth="{SIZE}" android:viewportHeight="{SIZE}">{body}\n</vector>\n')


foreground = [(color, path_data(char)) for char, color in COLORS.items() if path_data(char)]
# Themed icons (Android 13+): the launcher colors this one shape itself.
# The edges (the darker tones around each part) and the black lines are left out, otherwise the
# hero would be one flat blob.
monochrome = [("#FFFFFFFF", path_data("sShHcCLFnw"))]

(RES / "drawable" / "ic_launcher_foreground.xml").write_text(vector(foreground))
(RES / "drawable" / "ic_launcher_monochrome.xml").write_text(vector(monochrome))
(RES / "values" / "ic_launcher_background.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py, change it there. -->\n'
    f'<resources>\n    <color name="ic_launcher_background">{NIGHT}</color>\n</resources>\n')


def png(path, size, content_share):
    """A square PNG: night background, the hero in the middle. Standard library only."""
    rgb = lambda h: tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
    pixels = [[rgb(NIGHT)] * size for _ in range(size)]
    dot = int(size * content_share / max(WIDTH, len(HERO)))
    left, top = (size - WIDTH * dot) // 2, (size - len(HERO) * dot) // 2
    for gy, row in enumerate(HERO):
        for gx, char in enumerate(row):
            if char in COLORS:
                for y in range(dot):
                    for x in range(dot):
                        pixels[top + gy * dot + y][left + gx * dot + x] = rgb(COLORS[char])
    raw = b"".join(b"\x00" + bytes(c for p in row for c in p) for row in pixels)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


png(STORE_ICON, 512, 0.75)
print("Icon written to", RES, "and", STORE_ICON)

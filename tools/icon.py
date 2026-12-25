"""Creates the pictures Android itself shows, as vector drawables from the pixel hero (the same one as the game's,
SPRITES.hero and HERO_COLORS in the server's app/static/sprites.js). Vectors stay sharp at every size, so no PNG per screen density:
- the launcher icon, also in each scheme's color (AppIcon.kt), and the 512 px PNG that F-Droid shows in its store (fastlane/metadata)
- the small one-color symbols: notifications, the Quick Settings tile "New quest"
- the start screen: the hero, and one theme per color scheme (the colors come from ui/theme/Theme.kt)
Standard library only.
Run:  python3 tools/icon.py
"""
import re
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
# The tile "New quest": a scroll with a plus, 12 x 12.
SCROLL = [".xxxxxxxxxx.", "xx........xx", "xx........xx", ".x...xx...x.", ".x...xx...x.", ".x.xxxxxx.x.",
          ".x.xxxxxx.x.", ".x...xx...x.", ".x...xx...x.", "xx........xx", "xx........xx", ".xxxxxxxxxx."]
NIGHT = "#1C0A0E"   # the background: Glut, the server's default scheme (the name is older than that)

# An adaptive icon is 108 x 108; Android shows at least the middle 66 x 66 (the rest may be cut
# off by the launcher's mask). The hero is 20 x 23 pixels: 3 units each = 60 x 69, about that.
SIZE, DOT = 108, 3
LEFT = (SIZE - WIDTH * DOT) / 2
TOP = (SIZE - len(HERO) * DOT) / 2

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
STORE_ICON = ROOT / "fastlane" / "metadata" / "android" / "en-US" / "images" / "icon.png"


def path_data(chars, rows=HERO, dot=DOT, left=LEFT, top=TOP):
    """One path per color: a small square for every pixel of these colors."""
    parts = []
    for y, row in enumerate(rows):
        for x, char in enumerate(row):
            if char in chars:
                parts.append(f"M{left + x * dot},{top + y * dot}h{dot}v{dot}h-{dot}z")
    return "".join(parts)


def vector(paths, size=SIZE, extra=""):
    body = "".join(f'\n    <path android:fillColor="{color}" android:pathData="{data}" />' for color, data in paths)
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Made by tools/icon.py, change it there. -->\n"
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"{extra}\n'
            f'    android:width="{size}dp" android:height="{size}dp"\n'
            f'    android:viewportWidth="{size}" android:viewportHeight="{size}">{body}\n</vector>\n')


foreground = [(color, path_data(char)) for char, color in COLORS.items() if path_data(char)]
# Themed icons (Android 13+): the launcher colors this one shape itself.
# The edges (the darker tones around each part) and the black lines are left out, otherwise the
# hero would be one flat blob.
SHAPE = "sShHcCLFnw"
monochrome = [("#FFFFFFFF", path_data(SHAPE))]
# The small symbols, 24 dp. Unlike the launcher's they are not cut off at the edge, so the hero may fill
# them: one pixel is exactly one dp, on whole numbers, which keeps it sharp in the status bar.
notification = [("#FFFFFFFF", path_data(SHAPE, dot=1, left=2, top=1))]
new_quest = [("#FFFFFFFF", path_data("x", SCROLL, dot=2, left=0, top=0))]

(RES / "drawable" / "ic_launcher_foreground.xml").write_text(vector(foreground))
(RES / "drawable" / "ic_launcher_monochrome.xml").write_text(vector(monochrome))
(RES / "drawable" / "ic_notification.xml").write_text(vector(notification, 24))
(RES / "drawable" / "ic_new_quest.xml").write_text(vector(new_quest, 24))
(RES / "values" / "ic_launcher_background.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py, change it there. -->\n'
    f'<resources>\n    <color name="ic_launcher_background">{NIGHT}</color>\n</resources>\n')


# The start screen (Android 12+ draws it before the app runs, older ones show it as the window's
# background). Android's canvas for it is 288 dp, of which a circle of 192 dp is surely visible. The app then
# draws the same picture at the same place and lets it hop (ui/start/StartHero.kt: START_DOT, the shadow).
START, START_DOT = 288, 6
START_LEFT = (START - WIDTH * START_DOT) // 2
START_TOP = (START - len(HERO) * START_DOT) // 2


def start_hero(colors, shadow):
    """The hero and its shadow, a line of ten pixels just below the feet."""
    y = START_TOP + (len(HERO) + 1) * START_DOT
    line = f"M{(START - 10 * START_DOT) // 2},{y}h{10 * START_DOT}v{START_DOT}h-{10 * START_DOT}z"
    data = ((color, path_data(char, dot=START_DOT, left=START_LEFT, top=START_TOP)) for char, color in colors.items())
    # Lint finds more than 200 dp too big for a vector, but Android wants 288 dp here.
    return vector([(shadow, line)] + [(color, d) for color, d in data if d], START,
                  '\n    xmlns:tools="http://schemas.android.com/tools" tools:ignore="VectorRaster"')


def schemes():
    """{id: {night, border, dark, tones}} read from Theme.kt, so no color is written down twice."""
    source = (ROOT / "app/src/main/kotlin/de/kwesto/ui/theme/Theme.kt").read_text(encoding="utf-8")
    sets = dict(re.findall(r"^val (\w+Colors) = KwestoColors\((.*?)^\)", source, re.M | re.S))
    found = {}
    for key, name in re.findall(r'"(\w+)" to (\w+Colors)', source):
        body = sets[name]
        color = lambda field: "#" + re.search(rf"\b{field} = Color\(0xFF(\w{{6}})\)", body)[1]
        tones = re.search(r"pixelTones = listOf\((.*)\)", body)
        found[key] = {"night": color("night"), "panel": color("panelLight"), "border": color("border"), "dark": "isDark = true" in body,
                      "tones": ["#" + t for t in re.findall(r"0xFF(\w{6})", tones[1])] if tones else None}
    return found


def tone(color, tones):
    """The same limits as toTones() in Pixel.kt and sprites.js."""
    linear = [c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4
              for c in (int(color[i:i + 2], 16) / 255 for i in (1, 3, 5))]
    light = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
    return tones[0 if light < 0.03 else 1 if light < 0.12 else 2 if light < 0.4 else 3]


SCHEMES = schemes()
HANDHELD = SCHEMES["handheld"]
(RES / "drawable" / "ic_start_hero.xml").write_text(start_hero(COLORS, "#99000000"))
(RES / "drawable" / "ic_start_hero_handheld.xml").write_text(
    start_hero({char: tone(color, HANDHELD["tones"]) for char, color in COLORS.items()}, HANDHELD["border"]))


# The launcher icon in a scheme's color (draft I2): its lighter panel color behind the hero.
# Handheld keeps its light tone, on its red the hero would vanish, and shows the hero in its four tones.
(RES / "drawable" / "ic_launcher_foreground_handheld.xml").write_text(
    vector([(tone(color, HANDHELD["tones"]), data) for color, data in foreground]))
for key, scheme in SCHEMES.items():
    hero = "ic_launcher_foreground_handheld" if scheme["tones"] else "ic_launcher_foreground"
    (RES / "mipmap-anydpi" / f"ic_launcher_{key}.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py, change it there. -->\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@color/icon_{key}" />\n'
        f'    <foreground android:drawable="@drawable/{hero}" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')
(RES / "values" / "icons.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py, change it there. -->\n<resources>\n'
    + "".join(f'    <color name="icon_{key}">{scheme["night" if scheme["tones"] else "panel"]}</color>\n'
              for key, scheme in SCHEMES.items()) + "</resources>\n")


def start_theme(key, scheme):
    hero = "ic_start_hero_handheld" if scheme["tones"] else "ic_start_hero"
    light = "false" if scheme["dark"] else "true"   # dark status bar symbols on a light background
    return (f'    <style name="Theme.Kwesto.Start.{key.capitalize()}">\n'
            f'        <item name="android:windowSplashScreenBackground" tools:targetApi="31">@color/start_{key}</item>\n'
            f'        <item name="android:windowSplashScreenAnimatedIcon" tools:targetApi="31">@drawable/{hero}</item>\n'
            f'        <item name="android:windowLightStatusBar">{light}</item>\n'
            f'        <item name="android:windowLightNavigationBar" tools:targetApi="27">{light}</item>\n'
            f'    </style>\n')


(RES / "values" / "start.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py, change it there. -->\n'
    '<resources xmlns:tools="http://schemas.android.com/tools">\n'
    "    <!-- The start screen's background per color scheme: \"night\" in ui/theme/Theme.kt. -->\n"
    + "".join(f'    <color name="start_{key}">{scheme["night"]}</color>\n' for key, scheme in SCHEMES.items())
    + "\n    <!-- Only for the start screen (ui/start/StartHero.kt, useStartScheme): the app itself keeps Theme.Kwesto. -->\n"
    '    <style name="Theme.Kwesto.Start" />\n'
    + "".join(start_theme(key, scheme) for key, scheme in SCHEMES.items()) + "</resources>\n")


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

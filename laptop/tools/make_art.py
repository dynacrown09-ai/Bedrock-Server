"""Draws the laptop's own pictures, dot by dot: the textures of the laptop and the router, and the mod's icon.
Run from the folder "laptop":  python tools/make_art.py   (needs Pillow)"""
import random
from pathlib import Path
from PIL import Image

OUT = Path("src/main/resources/assets/dynalaptop")
CASE, CASE_DARK, CASE_LIGHT = (58, 62, 74), (40, 43, 53), (82, 88, 104)
KEY, KEY_LIGHT = (24, 26, 33), (46, 50, 62)
GOLD, GOLD_DARK = (255, 196, 56), (196, 138, 24)


def sheet(colour):
    return Image.new("RGBA", (16, 16), colour + (255,))


def case():
    """Brushed metal: the laptop's sides, its underside and the rim of the lid."""
    rnd = random.Random(9)
    im = sheet(CASE)
    for y in range(16):
        for x in range(16):
            d = rnd.choice((-4, -2, 0, 0, 2, 3))
            im.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in CASE) + (255,))
    return im


def lid():
    """The back of the lid, with the crown on it."""
    im = case()
    for x in range(1, 15):
        im.putpixel((x, 1), CASE_LIGHT + (255,))
        im.putpixel((x, 9), CASE_DARK + (255,))
    for y in range(1, 10):
        im.putpixel((1, y), CASE_LIGHT + (255,))
        im.putpixel((14, y), CASE_DARK + (255,))
    crown = ["#.#.#", "#####", "#####"]
    for r, row in enumerate(crown):
        for c, ch in enumerate(row):
            if ch == "#":
                im.putpixel((6 + c, 4 + r), (GOLD if r < 2 else GOLD_DARK) + (255,))
    return im


def keys():
    """The laptop from above: the keys near the lid, the pad near the hands."""
    im = case()
    # The part the model shows is x 1..14, y 3..12 (y 3 is the edge near the player).
    for x in range(1, 15):
        im.putpixel((x, 3), CASE_LIGHT + (255,))
        im.putpixel((x, 12), CASE_DARK + (255,))
    for y in (8, 9, 10, 11):
        for x in range(2, 14):
            im.putpixel((x, y), (KEY_LIGHT if (x + y) % 2 == 0 else KEY) + (255,))
    for x in range(5, 11):
        im.putpixel((x, 7), KEY + (255,))
    for y in (4, 5):
        for x in range(6, 10):
            im.putpixel((x, y), CASE_DARK + (255,))
    im.putpixel((13, 4), (110, 230, 120, 255))
    return im


def screen():
    """The screen, on: DynaOS at dusk. The model shows x 1..14, y 1..9."""
    im = case()
    for y in range(1, 10):
        for x in range(1, 15):
            im.putpixel((x, y), (14, 15, 20, 255))
    sky = [(66, 40, 110), (110, 52, 112), (168, 72, 100), (222, 110, 84), (246, 160, 84), (40, 26, 66)]
    for r in range(6):
        for x in range(2, 14):
            im.putpixel((x, 2 + r), sky[r] + (255,))
    for x, y in ((10, 4), (11, 4), (10, 5), (11, 5)):
        im.putpixel((x, y), (255, 226, 150, 255))
    for x, y in ((3, 6), (4, 6), (5, 6), (4, 5), (8, 6), (9, 6)):
        im.putpixel((x, y), (40, 26, 66, 255))
    for x in range(2, 14):
        im.putpixel((x, 8), (22, 24, 34, 255))
    im.putpixel((2, 8), GOLD + (255,))
    im.putpixel((3, 3), (255, 201, 60, 255))
    im.putpixel((3, 4), (240, 240, 240, 255))
    return im


def icon():
    """The mod's icon: the laptop from the front, open."""
    art = [
        "................................",
        "................................",
        "................................",
        "....dddddddddddddddddddddddd....",
        "....dkkkkkkkkkkkkkkkkkkkkkkd....",
        "....dk11111111111111111111kd....",
        "....dk11y11111111111111111kd....",
        "....dk11111111111111111111kd....",
        "....dk2w222222222222222222kd....",
        "....dk22222222222222ss2222kd....",
        "....dk2222222222222ssss222kd....",
        "....dk3333333333333ssss333kd....",
        "....dk33333333333333ss3333kd....",
        "....dk33333333333333333333kd....",
        "....dk44444mm4444444444444kd....",
        "....dk4444mmmm44444mmm4444kd....",
        "....dk444mmmmmm444mmmmm444kd....",
        "....dk5mmmmmmmmmmmmmmmmmm5kd....",
        "....dkbbbbbbbbbbbbbbbbbbbbkd....",
        "....dkbgbbbbbbbbbbbbbbbbbbkd....",
        "....dkkkkkkkkkkkkkkkkkkkkkkd....",
        "....dddddddddddddddddddddddd....",
        "...llllllllllllllllllllllllll...",
        "..lcececececececececececececll..",
        "..lececececececececececececell..",
        ".lcecececececececececececececcl.",
        ".lccccccccccppppppppcccccccccl..",
        "lcccccccccccppppppppccccccccccl.",
        "dddddddddddddddddddddddddddddddd",
        ".dddddddddddddddddddddddddddddd.",
        "................................",
        "................................",
    ]
    colours = {
        "d": CASE_DARK, "k": (14, 15, 20), "l": CASE_LIGHT, "c": CASE, "e": KEY, "p": CASE_DARK, "b": (22, 24, 34), "g": GOLD,
        "1": (66, 40, 110), "2": (110, 52, 112), "3": (168, 72, 100), "4": (222, 110, 84), "5": (246, 160, 84),
        "s": (255, 226, 150), "m": (40, 26, 66), "y": (255, 201, 60), "w": (240, 240, 240),
    }
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    for y, row in enumerate(art):
        assert len(row) == 32, (y, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), colours[ch] + (255,))
    return im.resize((128, 128), Image.NEAREST)


def router_side():
    """The router's box and its aerials: dark metal with a row of lights along the front."""
    rnd = random.Random(21)
    im = sheet(CASE_DARK)
    for y in range(16):
        for x in range(16):
            d = rnd.choice((-3, -1, 0, 0, 2))
            im.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in CASE_DARK) + (255,))
    # The box's sides use the lowest three rows: a rim of light metal and the lights.
    for x in range(16):
        im.putpixel((x, 13), CASE_LIGHT + (255,))
    for x, colour in ((4, (67, 184, 102)), (6, (67, 184, 102)), (8, GOLD), (11, (79, 141, 245))):
        im.putpixel((x, 14), colour + (255,))
    # The aerials use the rows above: a lighter tip.
    for x in range(16):
        im.putpixel((x, 6), CASE_LIGHT + (255,))
    return im


def router_top():
    """The router from above: a lid with the crown's gold stripe and slits to let the heat out."""
    im = router_side()
    for y in range(4, 12):
        for x in range(3, 13):
            im.putpixel((x, y), CASE + (255,))
    for x in range(3, 13):
        im.putpixel((x, 4), CASE_LIGHT + (255,))
        im.putpixel((x, 11), CASE_DARK + (255,))
    for x in (5, 7, 9):
        for y in (6, 7):
            im.putpixel((x, y), KEY + (255,))
    for x in range(4, 12):
        im.putpixel((x, 9), GOLD + (255,))
    im.putpixel((11, 6), (67, 184, 102, 255))
    return im


if __name__ == "__main__":
    (OUT / "textures/block").mkdir(parents=True, exist_ok=True)
    case().save(OUT / "textures/block/laptop_case.png")
    lid().save(OUT / "textures/block/laptop_lid.png")
    keys().save(OUT / "textures/block/laptop_keys.png")
    screen().save(OUT / "textures/block/laptop_screen.png")
    router_side().save(OUT / "textures/block/router_side.png")
    router_top().save(OUT / "textures/block/router_top.png")
    icon().save(OUT / "icon.png")
    print("drawn:", sorted(p.name for p in OUT.rglob("*.png")))

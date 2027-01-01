"""Draws the laptop's own pictures, dot by dot: the textures of the laptop in its seventeen colours, of the router
and of the things around it, the USB drive, and the mod's icon. It also writes the files that go with them: the
models, the block states, the recipes, what a block drops, and the names.
Run from the folder "laptop":  python tools/make_art.py   (needs Pillow)"""
import json
import random
from pathlib import Path
from PIL import Image

OUT = Path("src/main/resources/assets/dynalaptop")
CASE, CASE_DARK, CASE_LIGHT = (58, 62, 74), (40, 43, 53), (82, 88, 104)
KEY, KEY_LIGHT = (24, 26, 33), (46, 50, 62)
GOLD, GOLD_DARK = (255, 196, 56), (196, 138, 24)
DATA = Path("src/main/resources/data")
PLAIN = (CASE, CASE_DARK, CASE_LIGHT, GOLD, GOLD_DARK)
# The sixteen dyes, in the game's own order, and the colour each gives a case.
DYES = [
    ("white", (222, 226, 228)), ("orange", (226, 118, 30)), ("magenta", (186, 70, 176)), ("light_blue", (70, 168, 214)),
    ("yellow", (236, 196, 50)), ("lime", (112, 186, 34)), ("pink", (232, 136, 166)), ("gray", (78, 84, 88)),
    ("light_gray", (150, 150, 144)), ("cyan", (24, 146, 148)), ("purple", (122, 44, 168)), ("blue", (54, 62, 160)),
    ("brown", (118, 76, 44)), ("green", (86, 112, 26)), ("red", (168, 42, 36)), ("black", (30, 30, 36)),
]


def palette(colour):
    """A case in that colour: its own, a darker and a lighter one, and a crown that shows on it."""
    dark = tuple(int(c * 0.72) for c in colour)
    light = tuple(min(255, int(c * 1.18) + 14) for c in colour)
    bright = colour[0] + colour[1] > 300 and colour[2] < 120
    return (colour, dark, light, (92, 58, 14) if bright else GOLD, (60, 36, 8) if bright else GOLD_DARK)


def sheet(colour):
    return Image.new("RGBA", (16, 16), colour + (255,))


def case(pal=PLAIN):
    """Brushed metal: the laptop's sides, its underside and the rim of the lid."""
    rnd = random.Random(9)
    im = sheet(pal[0])
    for y in range(16):
        for x in range(16):
            d = rnd.choice((-4, -2, 0, 0, 2, 3))
            im.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in pal[0]) + (255,))
    return im


def lid(pal=PLAIN):
    """The back of the lid, with the crown on it."""
    CASE, CASE_DARK, CASE_LIGHT, GOLD, GOLD_DARK = pal
    im = case(pal)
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


def keys(pal=PLAIN):
    """The laptop from above: the keys near the lid, the pad near the hands."""
    CASE, CASE_DARK, CASE_LIGHT = pal[:3]
    im = case(pal)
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


def screen(pal=PLAIN):
    """The screen, on: DynaOS at dusk. The model shows x 1..14, y 1..9."""
    im = case(pal)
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


def metal(colour, seed, spread=(-3, -1, 0, 0, 2)):
    rnd = random.Random(seed)
    im = sheet(colour)
    for y in range(16):
        for x in range(16):
            d = rnd.choice(spread)
            im.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in colour) + (255,))
    return im


def dots(im, colour, places):
    for x, y in places:
        im.putpixel((x, y), tuple(colour) + (255,))
    return im


def rect(im, colour, x1, y1, x2, y2):
    """From x1, y1 up to and with x2, y2."""
    return dots(im, colour, [(x, y) for y in range(y1, y2 + 1) for x in range(x1, x2 + 1)])


# The models of the things below leave the game to find each face's part of the picture by itself: a face shows the
# part of the picture where it stands in the block (its top the rows from the top, its front the rows 16 - height).
PAPER, PAPER_LINE = (236, 232, 218), (150, 146, 136)
BODY, BODY_DARK, BODY_LIGHT = (196, 200, 206), (150, 154, 162), (226, 229, 233)


def printer_side():
    """The printer's box: pale, with a darker foot."""
    im = metal(BODY, 31)
    rect(im, BODY_LIGHT, 0, 9, 15, 9)
    rect(im, BODY_DARK, 0, 15, 15, 15)
    return im


def printer_front():
    """Its front: the slot the sheet comes out of, and two lights."""
    im = printer_side()
    rect(im, KEY, 4, 12, 11, 13)
    rect(im, PAPER, 5, 13, 10, 13)
    dots(im, (67, 184, 102), [(12, 10)])
    dots(im, GOLD, [(13, 10)])
    return im


def printer_top():
    """From above: the lid, the buttons, and the tray the paper stands in."""
    im = metal(BODY, 33)
    rect(im, BODY_LIGHT, 2, 3, 13, 3)
    rect(im, BODY_DARK, 3, 5, 9, 7)
    rect(im, KEY, 4, 6, 8, 6)
    dots(im, (67, 184, 102), [(11, 5)])
    dots(im, GOLD, [(12, 5)])
    dots(im, (79, 141, 245), [(11, 7), (12, 7)])
    rect(im, BODY_DARK, 3, 9, 12, 11)
    return im


def printer_paper():
    """The sheets standing in the tray."""
    im = metal(PAPER, 35, (-2, 0, 0, 1))
    for y in (6, 8, 10):
        rect(im, PAPER_LINE, 5, y, 10, y)
    return im


WOOD, WOOD_DARK, WOOD_LIGHT = (74, 52, 38), (50, 34, 24), (98, 70, 50)


def speaker_side():
    """The speaker's box: dark wood."""
    im = metal(WOOD, 41)
    for y in (6, 10, 14):
        rect(im, WOOD_DARK, 0, y, 15, y)
    return im


def speaker_front():
    """Its front: cloth, a small cone above a large one."""
    im = speaker_side()
    rect(im, KEY, 5, 5, 10, 14)
    for x, y in ((6, 6), (8, 6), (6, 8), (8, 8), (9, 7), (5, 7)):
        pass
    rect(im, KEY_LIGHT, 7, 6, 8, 7)
    dots(im, (120, 126, 140), [(7, 6)])
    rect(im, KEY_LIGHT, 6, 9, 9, 13)
    rect(im, (70, 76, 90), 7, 10, 8, 12)
    dots(im, (120, 126, 140), [(7, 10)])
    dots(im, GOLD, [(10, 14)])
    return im


def speaker_top():
    im = metal(WOOD, 43)
    rect(im, WOOD_LIGHT, 4, 4, 11, 4)
    rect(im, WOOD_DARK, 4, 11, 11, 11)
    rect(im, GOLD, 5, 7, 10, 7)
    return im


def monitor_front():
    """The monitor from the front: the screen is the rows 2..11, its foot below."""
    im = case()
    rect(im, (14, 15, 20), 1, 2, 14, 11)
    sky = [(66, 40, 110), (88, 46, 112), (110, 52, 112), (168, 72, 100), (222, 110, 84), (246, 160, 84), (40, 26, 66)]
    for r, colour in enumerate(sky):
        rect(im, colour, 2, 3 + r, 13, 3 + r)
    rect(im, (255, 226, 150), 10, 5, 11, 6)
    dots(im, (40, 26, 66), [(3, 8), (4, 8), (5, 8), (4, 7), (7, 8), (8, 8)])
    rect(im, (22, 24, 34), 2, 10, 13, 10)
    dots(im, GOLD, [(2, 10)])
    dots(im, (110, 230, 120), [(13, 11)])
    return im


def monitor_back():
    """Its back: the case with the crown, as on the laptop's lid."""
    im = case()
    rect(im, CASE_LIGHT, 1, 2, 14, 2)
    rect(im, CASE_DARK, 1, 11, 14, 11)
    crown = ["#.#.#", "#####", "#####"]
    for r, row in enumerate(crown):
        for c, ch in enumerate(row):
            if ch == "#":
                im.putpixel((6 + c, 5 + r), (GOLD if r < 2 else GOLD_DARK) + (255,))
    return im


def switch_side():
    im = metal(CASE_DARK, 51)
    rect(im, CASE_LIGHT, 0, 13, 15, 13)
    return im


def switch_top(on):
    """The switch from above: a lamp in the middle, dim or burning."""
    im = metal(CASE_DARK, 53)
    rect(im, CASE, 5, 5, 10, 10)
    rect(im, CASE_LIGHT, 5, 5, 10, 5)
    rect(im, (255, 70, 50) if on else (96, 26, 22), 7, 7, 8, 8)
    if on:
        dots(im, (255, 170, 150), [(7, 7)])
        dots(im, (190, 40, 30), [(6, 7), (6, 8), (9, 7), (9, 8), (7, 6), (8, 6), (7, 9), (8, 9)])
    dots(im, GOLD, [(10, 10)])
    return im


def switch_lamp(on):
    return metal((255, 70, 50) if on else (96, 26, 22), 55, (-6, 0, 0, 6))


def usb_drive():
    """The drive in the hand: a plug of metal, a dark body with the crown's gold."""
    art = [
        "................",
        "................",
        "..........mm....",
        ".........mnnm...",
        "........mnmnnm..",
        ".......mnnnnm...",
        "......dmnnnm....",
        ".....dccmnm.....",
        "....dcgcdm......",
        "...dcgccd.......",
        "..dcccgd........",
        ".dcccccd........",
        ".dccccd.........",
        "..dccd..........",
        "...dd...........",
        "................",
    ]
    colours = {"m": (120, 126, 140), "n": (196, 200, 206), "d": CASE_DARK, "c": CASE, "g": GOLD}
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(art):
        assert len(row) == 16, (y, len(row))
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), colours[ch] + (255,))
    return im


# ---------------------------------------------------------------------------- the files that go with the pictures

def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent="\t") + "\n")


def box(x1, y1, z1, x2, y2, z2, faces):
    """A box of a model; {@code faces}: which picture each side shows ("all" for the sides not named)."""
    out = {}
    for side in ("north", "south", "east", "west", "up", "down"):
        out[side] = {"texture": "#" + faces.get(side, faces.get("all"))}
    return {"from": [x1, y1, z1], "to": [x2, y2, z2], "faces": out}


def model(name, textures, elements):
    gui = {"rotation": [30, 225, 0], "translation": [0, 2, 0], "scale": [0.85, 0.85, 0.85]}
    write(OUT / f"models/block/{name}.json", {
        "parent": "minecraft:block/block",
        "textures": {k: "dynalaptop:block/" + v for k, v in textures.items()},
        "display": {"gui": gui},
        "elements": elements,
    })


TURNS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))


def turned(name):
    out = {"model": "dynalaptop:block/" + name}
    return lambda y: dict(out, y=y) if y else dict(out)


def block_files(name, title, names):
    """What every block has: the item's model, what it drops, and its name."""
    write(OUT / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": "dynalaptop:block/" + names[name]}})
    write(DATA / f"dynalaptop/loot_table/blocks/{name}.json", {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "dynalaptop:" + name}]}],
    })
    LANG["block.dynalaptop." + name] = title


def shaped(name, pattern, key, count=1):
    result = {"id": "dynalaptop:" + name}
    if count > 1:
        result["count"] = count
    write(DATA / f"dynalaptop/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "redstone", "key": key, "pattern": pattern, "result": result})


LANG = {}


def files():
    laptops = ["laptop"] + [dye + "_laptop" for dye, _ in DYES]
    for dye, _ in DYES:
        for form in ("open", "closed"):
            write(OUT / f"models/block/{dye}_laptop_{form}.json", {
                "parent": f"dynalaptop:block/laptop_{form}",
                "textures": {"particle": f"dynalaptop:block/laptop_case_{dye}", "case": f"dynalaptop:block/laptop_case_{dye}", "lid": f"dynalaptop:block/laptop_lid_{dye}",
                             "keys": f"dynalaptop:block/laptop_keys_{dye}", "screen": f"dynalaptop:block/laptop_screen_{dye}"},
            })
    for name in laptops:
        variants = {}
        for facing, y in TURNS:
            variants[f"facing={facing},open=true"] = turned(name + "_open")(y)
            variants[f"facing={facing},open=false"] = turned(name + "_closed")(y)
        write(OUT / f"blockstates/{name}.json", {"variants": variants})
        title = "Laptop" if name == "laptop" else " ".join(w.capitalize() for w in name.split("_"))
        block_files(name, title, {name: name + "_open"})
    for dye, _ in DYES:
        write(DATA / f"dynalaptop/recipe/{dye}_laptop.json", {
            "type": "minecraft:crafting_shapeless", "category": "redstone", "group": "dynalaptop_dyed",
            "ingredients": [f"minecraft:{dye}_dye", ["dynalaptop:" + other for other in laptops if other != dye + "_laptop"]],
            "result": {"id": f"dynalaptop:{dye}_laptop"},
        })

    model("printer", {"particle": "printer_side", "side": "printer_side", "front": "printer_front", "top": "printer_top", "paper": "printer_paper"}, [
        box(2, 0, 3, 14, 7, 13, {"all": "side", "north": "front", "up": "top"}),
        box(4, 7, 10, 12, 11, 11, {"all": "paper"}),
    ])
    model("speaker", {"particle": "speaker_side", "side": "speaker_side", "front": "speaker_front", "top": "speaker_top"}, [
        box(4, 0, 4, 12, 12, 12, {"all": "side", "north": "front", "up": "top"}),
    ])
    model("monitor", {"particle": "laptop_case", "case": "laptop_case", "front": "monitor_front", "back": "monitor_back"}, [
        box(5, 0, 6, 11, 1, 10, {"all": "case"}),
        box(7, 1, 7, 9, 4, 9, {"all": "case"}),
        box(1, 4, 7, 15, 14, 9, {"all": "case", "north": "front", "south": "back"}),
    ])
    for form, lamp in (("switch", "switch_lamp"), ("switch_on", "switch_lamp_on")):
        model(form, {"particle": "switch_side", "side": "switch_side", "top": "switch_top" + form[6:], "lamp": lamp}, [
            box(5, 0, 5, 11, 3, 11, {"all": "side", "up": "top"}),
            box(7, 3, 7, 9, 4, 9, {"all": "lamp"}),
        ])
    for name, title in (("printer", "Printer"), ("speaker", "Speaker"), ("monitor", "Monitor")):
        write(OUT / f"blockstates/{name}.json", {"variants": {f"facing={facing}": turned(name)(y) for facing, y in TURNS}})
        block_files(name, title, {name: name})
    variants = {}
    for facing, y in TURNS:
        variants[f"facing={facing},powered=false"] = turned("switch")(y)
        variants[f"facing={facing},powered=true"] = turned("switch_on")(y)
    write(OUT / "blockstates/switch.json", {"variants": variants})
    block_files("switch", "Switch", {"switch": "switch"})
    block_files("router", "Router", {"router": "router"})

    write(OUT / "models/item/usb_drive.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "dynalaptop:item/usb_drive"}})
    write(OUT / "items/usb_drive.json", {"model": {"type": "minecraft:model", "model": "dynalaptop:item/usb_drive"}})
    LANG["item.dynalaptop.usb_drive"] = "USB Drive"

    iron, red = "minecraft:iron_ingot", "minecraft:redstone"
    shaped("printer", ["PPP", "IRI", "III"], {"P": "minecraft:paper", "I": iron, "R": red})
    shaped("switch", [" T ", "IRI"], {"T": "minecraft:redstone_torch", "I": iron, "R": red})
    shaped("speaker", ["WNW", "WRW"], {"W": "#minecraft:planks", "N": "minecraft:note_block", "R": red})
    shaped("monitor", ["GGG", "IRI", " I "], {"G": "minecraft:glass_pane", "I": iron, "R": red})
    shaped("usb_drive", ["NRN"], {"N": "minecraft:iron_nugget", "R": red})

    write(DATA / "minecraft/tags/block/mineable/pickaxe.json", {"replace": False, "values": ["dynalaptop:" + n for n in laptops + ["router", "printer", "switch", "speaker", "monitor"]]})
    write(OUT / "lang/en_us.json", dict(sorted(LANG.items())))


if __name__ == "__main__":
    (OUT / "textures/block").mkdir(parents=True, exist_ok=True)
    (OUT / "textures/item").mkdir(parents=True, exist_ok=True)
    for dye, colour in DYES:
        pal = palette(colour)
        case(pal).save(OUT / f"textures/block/laptop_case_{dye}.png")
        lid(pal).save(OUT / f"textures/block/laptop_lid_{dye}.png")
        keys(pal).save(OUT / f"textures/block/laptop_keys_{dye}.png")
        screen(pal).save(OUT / f"textures/block/laptop_screen_{dye}.png")
    for name, picture in (("printer_side", printer_side()), ("printer_front", printer_front()), ("printer_top", printer_top()), ("printer_paper", printer_paper()),
                          ("speaker_side", speaker_side()), ("speaker_front", speaker_front()), ("speaker_top", speaker_top()),
                          ("monitor_front", monitor_front()), ("monitor_back", monitor_back()),
                          ("switch_side", switch_side()), ("switch_top", switch_top(False)), ("switch_top_on", switch_top(True)),
                          ("switch_lamp", switch_lamp(False)), ("switch_lamp_on", switch_lamp(True))):
        picture.save(OUT / f"textures/block/{name}.png")
    usb_drive().save(OUT / "textures/item/usb_drive.png")
    files()
    case().save(OUT / "textures/block/laptop_case.png")
    lid().save(OUT / "textures/block/laptop_lid.png")
    keys().save(OUT / "textures/block/laptop_keys.png")
    screen().save(OUT / "textures/block/laptop_screen.png")
    router_side().save(OUT / "textures/block/router_side.png")
    router_top().save(OUT / "textures/block/router_top.png")
    icon().save(OUT / "icon.png")
    print("drawn:", len(list(OUT.rglob("*.png"))), "pictures;", len(list(OUT.rglob("*.json"))) + len(list(DATA.rglob("*.json"))), "files")

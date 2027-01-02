#!/usr/bin/env python3
"""Draws the icon of Dyna's Device Mod: the laptop of the laptop mod with a phone standing before it."""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
laptop = Image.open(os.path.join(HERE, "..", "laptop", "src", "main", "resources", "assets", "dynalaptop", "icon.png")).convert("RGBA")
icon = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
# The laptop a little smaller and to the upper left, in whole dots of four.
icon.paste(laptop.resize((112, 112), Image.NEAREST), (0, 0), laptop.resize((112, 112), Image.NEAREST))
d = ImageDraw.Draw(icon)
x, y, w, h = 80, 44, 44, 80
d.rectangle([x - 4, y - 4, x + w + 3, y + h + 3], fill=(16, 18, 24, 255))      # a dark edge, so it stands off the laptop
d.rectangle([x, y, x + w - 1, y + h - 1], fill=(58, 63, 82, 255))               # the body
d.rectangle([x + 4, y + 8, x + w - 5, y + h - 13], fill=(74, 36, 110, 255))      # the screen: the evening sky of DynaOS
d.rectangle([x + 4, y + 36, x + w - 5, y + h - 13], fill=(196, 92, 76, 255))
d.rectangle([x + 4, y + 52, x + w - 5, y + h - 13], fill=(36, 24, 60, 255))
d.rectangle([x + 24, y + 16, x + 35, y + 27], fill=(255, 201, 74, 255))          # the sun, and Dynacrown's gold
for i, c in enumerate([(79, 142, 247), (232, 84, 84), (76, 175, 96)]):          # three apps
    d.rectangle([x + 8 + i * 12, y + 56, x + 15 + i * 12, y + 63], fill=c + (255,))
d.rectangle([x + 16, y + h - 9, x + w - 17, y + h - 6], fill=(150, 156, 176, 255))  # the home bar
icon.save(os.path.join(HERE, "icon.png"))

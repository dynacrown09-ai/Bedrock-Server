#!/usr/bin/env python3
"""Puts the Pocket Phone and the Dyna Laptop into one jar: Dyna's Device Mod.

    device/build.py <phone jar> <laptop jar> <minecraft version> [folder for the jar]

The jar has no code of its own. It carries the two mods inside it (META-INF/jars), and Fabric
Loader takes them out when the game starts: both are there as if their jars lay in the mods
folder. Their names in the game stay "pocketphone" and "dynalaptop", so a world that was made
with the two separate jars goes on with this one.
"""
import json
import os
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)


def prop(path, key):
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.startswith(key + "="):
                return line.split("=", 1)[1].strip()
    raise SystemExit(f"{path} has no {key}")


def mod_id(jar):
    """The id of the mod in a jar; a jar that is no Fabric mod stops the build."""
    with zipfile.ZipFile(jar) as z:
        if "fabric.mod.json" not in z.namelist():
            raise SystemExit(f"{jar} is not a Fabric mod: it has no fabric.mod.json")
        return json.loads(z.read("fabric.mod.json").decode("utf-8"), strict=False)["id"]


def main(args):
    if len(args) < 3:
        raise SystemExit(__doc__)
    phone, laptop, minecraft = args[0], args[1], args[2]
    out = args[3] if len(args) > 3 else os.path.join(HERE, "build", "libs")
    if mod_id(phone) != "pocketphone":
        raise SystemExit(f"{phone} is not the Pocket Phone")
    if mod_id(laptop) != "dynalaptop":
        raise SystemExit(f"{laptop} is not the Dyna Laptop")
    with open(os.path.join(HERE, "version.txt"), encoding="utf-8") as f:
        version = f.read().strip() + "+mc" + minecraft
    words = {
        "version": version,
        "phone_jar": os.path.basename(phone),
        "laptop_jar": os.path.basename(laptop),
        "loader_version": prop(os.path.join(ROOT, "gradle.properties"), "loader_version"),
        "minecraft_version": minecraft,
    }
    with open(os.path.join(HERE, "fabric.mod.json"), encoding="utf-8") as f:
        about = f.read()
    for key, value in words.items():
        about = about.replace("${" + key + "}", value)
    json.loads(about)  # a slip in the template shows here, not in the game

    os.makedirs(out, exist_ok=True)
    jar = os.path.join(out, f"dynas-device-mod-{version}.jar")
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n")
        z.writestr("fabric.mod.json", about)
        z.write(os.path.join(HERE, "icon.png"), "assets/dynadevice/icon.png")
        z.write(os.path.join(ROOT, "LICENSE"), "LICENSE_dynas-device-mod")
        # The two mods go in as they are: a jar inside a jar is not pressed again.
        z.write(phone, "META-INF/jars/" + words["phone_jar"], zipfile.ZIP_STORED)
        z.write(laptop, "META-INF/jars/" + words["laptop_jar"], zipfile.ZIP_STORED)
    print(jar)


if __name__ == "__main__":
    main(sys.argv[1:])

# Dyna's Device Mod

The **Pocket Phone** and the **Dyna Laptop** in one jar, by Dynacrown👑. One file in the `mods`
folder and you have both, and what the two do together.

![The icon](icon.png)

**Download:** [Dyna's Device Mod](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynas-device-mod),
one jar for each version of the game (26.1.2, 26.3, 26.4, 26.4.1). Take the one whose name ends
in your version, for example `dynas-device-mod-1.1.0+mc26.4.1.jar`.

## Installing

1. Install Fabric Loader for your version of the game and put Fabric API into the `mods` folder.
2. Put the one jar next to it: on the server **and** in the game of every player. In a world of
   your own it is enough in your own game.
3. If the separate jars `pocketphone-…` and `dyna-laptop-…` lie in the `mods` folder, take them
   out. This jar carries both.

Your world goes on as it was. Phones, laptops, routers, desks, Dyna Cloud accounts and everything
the server kept stay where they are: inside the game the two are still called `pocketphone` and
`dynalaptop`, as before.

## What is in it

| | |
|---|---|
| **Pocket Phone** | The phone in your inventory: messages, calls, camera, GPS, music, DynaTok, DynaBook, Dyna Drive, locks for doors and chests, a hundred apps. Everything about it is in the [README of the repository](../README.md). |
| **Dyna Laptop** | The laptop block with DynaOS, the router with its five games, the printer, switches, speakers, monitor, USB drive. Everything about it is in the [README of the folder `laptop`](../laptop/README.md). |
| **Together** | The laptop's Cloud app signs in to Dyna Cloud with your phone's password; the files of your laptop are on your phone in Dyna Drive; `dynatok.com` in the laptop's browser shows DynaTok; `photos.dyna` shows the photos and videos of your phone. |

In the list of mods the game shows **Dyna's Device Mod** and, inside it, Pocket Phone and Dyna
Laptop.

## How it is made

The jar has no code of its own. `device/build.py` takes the two finished jars and puts them into
one, under `META-INF/jars`, with a `fabric.mod.json` that names them. Fabric Loader takes them
out when the game starts. That is Fabric's own way to ship one mod inside another.

    ./gradlew build
    ./gradlew -p laptop build
    python3 device/build.py build/libs/pocketphone-0.11.0+mc26.4.jar laptop/build/libs/dyna-laptop-0.5.0+mc26.4.jar 26.4

The jar is then in `device/build/libs`. Its version is in `device/version.txt`; the icon is drawn
by `device/make_icon.py`.

## How it is tried

GitHub does this for every change, on each of the four versions of the game:

- The phone and the laptop are built, and used **together in the real game** with a real mouse
  and keys (the laptop's test with the phone's jar in the `mods` folder).
- Then the two are put into the one jar, and `device/smoke.sh` starts a **real Minecraft server
  with Fabric, Fabric API and only that one jar**. It looks whether the server starts, whether
  Fabric says it loaded Dyna's Device Mod, Pocket Phone and Dyna Laptop, and whether the game
  knows the phone, the laptop and the router by name.
- Only if both went well the jar is put on the download page.

Not tried: the one jar in the game of a **player** (the game on GitHub runs the two from their
own jars and folders; the one jar is started on a server, where Fabric unpacks it the same way),
and the one jar beside the two separate jars in the same `mods` folder.

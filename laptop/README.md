# Dyna Laptop

A laptop for Minecraft: Java Edition with Fabric, by Dynacrown👑. Put it on a table, right-click
it, and **DynaOS** starts: a desktop with windows you can move, a bar with a clock, and apps.

![The laptop in the game](docs/game-block.png)

![DynaOS](docs/menu.png)

It is for Minecraft 26.1.2, 26.3, 26.4 and 26.4.1. The jars are on the download page
[Dyna Laptop](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-laptop): take
the one whose name ends in your version of the game.

## Where it comes from

The idea is that of MrCrayfish's Device Mod (`cdm`, for Forge and Minecraft 1.12.2): a laptop
block with a desktop and apps on it. That mod cannot run on Fabric or on a current version of the
game, and its licence is not stated anywhere, so nothing of it is in here: no code, no picture, no
sound. Dyna Laptop is written anew, and every picture in it is drawn for it
(`tools/make_art.py` draws the block's textures and the icon; the screen is drawn by the code).

## Installing

- Fabric Loader and Fabric API, and the jar in the `mods` folder.
- On a server: the jar goes on the server **and** in the game of every player who wants to use a
  laptop. As with any mod that adds a block, Fabric does not let a game without the mod onto
  such a server; so give the jar to everybody. (That refusal is Fabric's own and was not tried here.)
- In a world of your own, your own game is enough.

## The laptop

- **Getting one:** in the creative inventory under "Functional Blocks", or at a crafting table:

  | | | |
  |---|---|---|
  | | glass pane | |
  | iron ingot | redstone | iron ingot |
  | iron ingot | iron ingot | iron ingot |

- **Putting it down:** it lies flat, its keys towards you.
- **Right click:** the lid opens and DynaOS comes up.
- **Right click while sneaking** (with an empty hand): only the lid opens or shuts.
- **Escape** closes the window in front; on the bare desktop it leaves the laptop, which stays open.
- **The crown, then "Shut down":** leaves the laptop and shuts the lid.
- Broken, it drops itself. A pickaxe is quickest.

## Your desk

Everything on the laptop belongs to **you**, not to the block: your files, your mail, your apps,
your wallpaper. The server keeps it, and you find it again on every laptop of that server. Two
players at the same laptop each see their own desk.

The server keeps the desks in the world's folder, in `dynalaptop/`: one text file for each
player, and `players.txt` with the names it has seen.

## The apps

| App | What it does |
|---|---|
| **Files** | Every note and picture you saved. Click one twice to open it; rename it; delete it. A desk holds 48 files. |
| **Notes** | Write, give it a name, save. A note holds 6000 letters. Ctrl+V pastes. |
| **Paint** | Pictures of 16 by 16 or 32 by 32 dots in sixteen colours, with a pencil and a bucket. |
| **DynaMail** | Mail to any player the server has ever seen, by name. A file of your desk can go with it. A letter box holds 60 letters. Somebody who is not at a laptop is told in chat that mail came. |
| **Market** | More apps, put on your desk or taken off it: **Calculator** and **Snake**. |
| **Settings** | Six wallpapers and six colours. |

![Mail, in the game](docs/game-mail.png)

## What it does not have

The Device Mod has more than this first version: a router and a printer, paper, an office chair,
a flash drive, a bank, an auction house, and a browser. None of that is here yet.

The typing boxes are simple: letters are added and taken away at the end of the text; there is no
cursor to move into the middle, and no selecting.

## Trying it without Minecraft

`laptop/preview/build.sh`, then `laptop/preview/run.sh serve`, and open `http://localhost:8110/`:
DynaOS in the browser, the same screen and the same desks as in the game. There is a second
player on that little server, Steve, who answers your mail. (Needs Java 25 with a compiler.)

## How it is tried

- `laptop/preview/build.sh` and `laptop/preview/run.sh test` try the desks and the screen without
  the game: files, mail, the market, the apps, and what a meddling player could send (64 checks).
  `run.sh shots` draws the pictures of the screen in `docs/`.
- `./gradlew -p laptop runClientGameTest` starts the real game, puts a laptop down with a real
  right click, and uses it with the real mouse and keys (21 checks). GitHub does this for all
  four versions of the game before a jar goes on the download page.

Not tried: two players on a real server at the same time (their mail is tried only without the
game, and in the game from a player to themselves), and a server with other mods on it.

## Building

From the repository's root: `./gradlew -p laptop build` (Java 25). The jar is then in
`laptop/build/libs/`.

## Layout

- `src/main/java/.../core/`: the desks, the server's side. No Minecraft in it.
- `src/client/java/.../ui/`: DynaOS and its apps. No Minecraft in it either.
- `src/main/java/.../DynaLaptop.java`, `LaptopBlock.java`, `LaptopPackets.java`: the block and the server's side in the game.
- `src/client/java/.../client/`: the screen in the game.
- `src/main/resources/`: the block's models, textures, recipe and loot table.
- `src/gametest/`: the test in the real game. `test/` and `preview/`: the tests without it.

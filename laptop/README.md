# Dyna Laptop

A laptop for Minecraft: Java Edition with Fabric, by Dynacrown👑. Put it on a table, right-click
it, and **DynaOS** starts: a desktop with windows you can move, hide and make as large as the
screen, a bar with a clock, and apps. Put a **router** beside it and the laptops around it are on
one network: a game for two to four, a browser, a chat, a board to draw on together.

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

## Windows

Every window has three buttons at the right of its title:

| Button | What it does |
|---|---|
| the line | hides the window; it stays on the bar below, and a click there brings it back |
| the square (two squares when the window is large) | makes the window fill the screen, and puts it back |
| the cross | closes it |

A click on a window's name in the bar below hides it or brings it to the front. The menu under
the crown lists every app, also when windows cover the desktop.

## The router

![The router in the game](docs/game-router.png)

![The network](docs/network.png)

- **Getting one:** in the creative inventory under "Functional Blocks", or at a crafting table:

  | | | |
  |---|---|---|
  | redstone torch | | redstone torch |
  | iron ingot | redstone | iron ingot |

- **Putting it down** makes it yours. A right click on it says whose it is and what it is called.
- Every laptop within **24 blocks** of it, in the same world, finds it in the **Network** app.
  The bars at the bottom right of the screen show how near it is.
- The **owner** gives it a name and, if they like, a password of 4 to 32 characters, and can
  remove a player from it. The owner never needs the password. An empty password opens it again.
- Anybody else needs the password to join. After five wrong ones there is a wait of thirty seconds.
- A laptop out of the router's reach is not on its network; break the router and nobody is.
- The server keeps the routers in `dynalaptop/routers.txt`. A password is not kept as it was
  typed, only a check of it.

What a network gives the laptops on it:

| | |
|---|---|
| **Trails** | The router's game, for two to four. Your light never stops and leaves a wall behind it; whoever touches a wall or a trail is out; the last one wins the round. Steer with the arrows or W A S D. Seats that are left over can be filled with players of the server's own ("+ Bot"). |
| **Browser** | A small web that lives on the server: `home.dyna`, `world.dyna` (the day, the weather, who is on), `wiki.dyna`, `jokes.dyna`, `about.dyna`. And `dynatok.com`, see below. |
| **Chat** (from the Market) | Everybody on the same router, in one room. |
| **Board** (from the Market) | One sheet of 32 by 32 dots for everybody on the router: what one draws, all see at once. "Keep" saves it as a picture of your own. |

![Trails](docs/trails.png)

## With the Pocket Phone

Dyna Laptop works alone. With the **Pocket Phone** mod (0.10.0 or later) in the same game and on
the same server, the two find each other:

- **Dyna Cloud.** The laptop's **Cloud** app signs in with the password of your phone's Dyna
  Cloud account. (The account is made on the phone; the laptop has none of its own. A wrong
  password on the laptop counts as a wrong try on the phone does.) Signed in, your laptop's notes
  and pictures are on your phone in the app **Dyna Drive**: read them there, change a note, write
  a new one, delete one, and it is the same on the laptop at once. Signing out on the laptop
  closes the drive to the phone again.
- **DynaTok.** `dynatok.com` in the laptop's browser shows your phone, open on DynaTok, inside
  the page. It is the same phone as the one in your pocket. Make the window fill the screen (the
  middle button) for a larger picture.

Without the Pocket Phone, the Cloud app and `dynatok.com` say that they come with that mod.

![DynaTok in the laptop's browser, in the game](docs/game-dynatok.png)

![Signed in to Dyna Cloud, in the game](docs/game-cloud.png)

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
| **Market** | More apps, put on your desk or taken off it: **Calculator**, **Snake**, **Chat**, **Board**, **Terminal**, **Sweeper**, **Slide**. |
| **Settings** | Six wallpapers and six colours. |
| **Network**, **Trails**, **Browser**, **Cloud** | See "The router" and "With the Pocket Phone" above. |
| **Terminal** | A line to type at: `help`, `ls`, `cat` (a picture comes out in letters), `rm`, `echo text > file`, `open`, `apps`, `net`, `mail`, `whoami`, `date`, `cowsay`, `neofetch`, `clear`. |
| **Sweeper** | Nine by nine squares, ten of them with a creeper under them. |
| **Slide** | Slide the tiles with the arrows; two of the same number become one of twice that. |

![The terminal](docs/terminal.png)

![Mail, in the game](docs/game-mail.png)

## What it does not have

The Device Mod has more than this: a printer, paper, an office chair, a flash drive, a bank, an
auction house. None of that is here yet. The browser shows only the sites that live on the server;
it does not reach the real internet.

The typing boxes are simple: letters are added and taken away at the end of the text; there is no
cursor to move into the middle, and no selecting.

## Trying it without Minecraft

`laptop/preview/build.sh`, then `laptop/preview/run.sh serve`, and open `http://localhost:8110/`:
DynaOS in the browser, the same screen and the same desks as in the game. There is a second
player on that little server, Steve, who answers your mail and your chat. Your router there is
"Home Wi-Fi"; Steve's wants the password `creeper`; the Cloud app takes `dynacloud`. There is no
phone in the preview, so `dynatok.com` says where DynaTok comes from. (Needs Java 25 with a compiler.)

## How it is tried

- `laptop/preview/build.sh` and `laptop/preview/run.sh test` try the desks and the screen without
  the game: files, mail, the market, the windows' buttons, routers and their passwords, rounds of
  Trails, the browser, the chat, the board, the Cloud app against a pretend cloud, the new apps,
  and what a meddling player could send (169 checks). `run.sh shots` draws the pictures of the
  screen in `docs/`.
- `laptop/preview/run.sh link` (after `preview/build.sh` in the repository's root) puts the real
  laptops beside the real server of the Pocket Phone, both without the game: signing in with the
  phone's password, and the phone reading, writing and deleting the laptop's files (19 checks).
- `./gradlew -p laptop runClientGameTest` starts the real game, puts a laptop down with a real
  right click, and uses it with the real mouse and keys: notes, paint, the market, mail, the three
  buttons of a window, a router beside it, joining its network, the browser, a round of Trails
  against the server's own player to its end, and the router taken away (38 checks).
- GitHub does all of this for all four versions of the game before a jar goes on the download
  page, and then once more **with the Pocket Phone's jar in the same game** (43 checks): there
  `dynatok.com` shows the phone inside the page, the phone's Dyna Cloud account is made by
  typing into that page with the real keys, a wrong password is refused by the laptop's Cloud
  app, and the right one signs it in.

Not tried: the phone's Dyna Drive app in the game (it is tried without the game, against a
pretend laptop, and the server's side of it against the real laptops); a video playing in
DynaTok inside the page (the test's world has no videos: the page shows the phone and DynaTok
loading); two players on a real server at the same time (two laptops on one router, a round of
Trails between two people, the chat, the board and mail between two players are tried only
without the game; in the game there is one player, who plays Trails against the server's own),
a router put down by hand with a right click (the test sets the block and tells the game who
placed it), and a server with other mods on it.

## Building

From the repository's root: `./gradlew -p laptop build` (Java 25). The jar is then in
`laptop/build/libs/`.

## Layout

- `src/main/java/.../core/`: the desks, the server's side. No Minecraft in it.
- `src/client/java/.../ui/`: DynaOS and its apps. No Minecraft in it either.
- `src/main/java/.../DynaLaptop.java`, `LaptopBlock.java`, `RouterBlock.java`, `LaptopPackets.java`: the blocks and the server's side in the game.
- `src/main/java/.../core/PhoneLink.java` and `src/client/java/.../client/PhoneGuest.java`: the two places where the laptop looks for the Pocket Phone, by name.
- `src/client/java/.../client/`: the screen in the game.
- `src/main/resources/`: the block's models, textures, recipe and loot table.
- `src/gametest/`: the test in the real game. `test/`, `test-link/` and `preview/`: the tests without it.

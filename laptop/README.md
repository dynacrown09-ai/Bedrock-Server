# Dyna Laptop

A laptop for Minecraft: Java Edition with Fabric, by Dynacrown👑. Put it on a table, right-click
it, and **DynaOS** starts: a desktop with windows you can move, hide and make as large as the
screen, a bar with a clock, and apps. Put a **router** beside it and the laptops around it are on
one network: five games for two to four (with bots, if you like), a browser, a chat, a board to
draw on together. Around the
router stand a **printer**, **switches** for your redstone, **speakers** and a **monitor**.

![The laptop in the game](docs/game-block.png)

![DynaOS](docs/menu.png)

It is for Minecraft 26.1.2, 26.3, 26.4 and 26.4.1. The jars are on the download page
[Dyna Laptop](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-laptop): take
the one whose name ends in your version of the game.

If you want the Pocket Phone as well, take **one** jar instead:
[Dyna's Device Mod](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynas-device-mod)
carries the laptop and the phone together (see the folder [`device`](../device/README.md)).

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
| **Arcade** | The router's five games, each for two to four. See "The Arcade" below. |
| **Browser** | A small web that lives on the server: `home.dyna`, `world.dyna` (the day, the weather, who is on), `wiki.dyna`, `jokes.dyna`, `about.dyna`, `servertrends.com` (the news). And `dynatok.com` and `photos.dyna`, see below. |
| **Chat** (from the Market) | Everybody on the same router, in one room. |
| **Board** (from the Market) | One sheet of 32 by 32 dots for everybody on the router: what one draws, all see at once. "Keep" saves it as a picture of your own. |

### How news reaches the players

Since 0.5.0. An operator publishes in one of two ways:

- in the **Server News** app of a laptop: **Write**, a headline, a few lines, **Publish**;
- with the command `/laptop news <headline>`, in the game or at the server's console, without
  any laptop. A bar divides headline and text: `/laptop news Restart at noon | Save your things`.

Either way the same happens:

1. The post is kept by the server (the twelve newest).
2. **Everybody who is on the server reads the headline in the chat**, as `[News] headline: text`,
   whether they sit at a laptop or not.
3. Every laptop that is open shows it at once, in Server News and at `servertrends.com` in the
   browser; a laptop that shows another app says "News: headline".
4. **Who was away reads it when they next join**: the newest headline they have not been told,
   once, and how many more there are. News older than a week is not brought up any more.

Only operators publish; in a world of your own you are the operator. On Minecraft 26.4 and
26.4.1 the command is the same.

### The Arcade

Since 0.4.0 the router has five games instead of one. Open **Arcade**, press **Sit down**, choose
the game with the two arrows beside its name, and press **Start** (or Enter). Seats that are left
over can be filled with players of the server's own: **+ Bot** adds one, **- Bot** takes one away,
and a game can be one person against three bots. Everybody on the router sees the same table, and
those without a seat watch.

| | |
|---|---|
| **Trails** | Your light never stops and leaves a wall behind it. Whoever touches a wall, a trail or the edge is out; the last one wins. Arrows or W A S D turn. |
| **Tank Battle** | A field of walls and bricks seen from above, a tank in each corner. Arrows or W A S D drive for as long as the key is down, the space bar shoots. A shot breaks a brick and takes one of a tank's three lives. The last tank wins. |
| **Ping Pong** | For up to four: a bat on each side of the table, left, right, top and bottom. The mouse or the arrows move yours. Let the ball past three times and you are out, and your side becomes a wall; so does a side nobody sits at. The last bat wins. |
| **Snakes** | Three apples lie on the field, and each one makes you longer. Whoever runs into a snake or the edge is out. After two minutes the longest snake wins. |
| **Painters** | Every square you walk on takes your colour, also the squares of the others. After 45 seconds the most squares win. |

The number beside a name is what counts in that game: rounds won in Trails, lives in Tank Battle
and Ping Pong, the length in Snakes, the squares in Painters. A game that ends level has no winner.

![The Arcade](docs/arcade-lobby.png)

![Tank Battle](docs/tanks.png)

![Ping Pong for four](docs/pong.png)

![Snakes](docs/snakes.png)

![Painters](docs/painters.png)

![Trails](docs/trails.png)

## Things around the router

![A red laptop, a monitor, a printer, a switch beside a lit lamp, a router, in the game](docs/game-things.png)

Four blocks that a laptop uses through its router. Each belongs to whoever puts it down, is
turned towards them, and says what it is on a right click. A thing counts for a router when it
stands within **24 blocks** of it. All are in the creative inventory under "Functional Blocks".

| Thing | What it does | Recipe (rows from the top) |
|---|---|---|
| **Printer** | Prints a file of your desk: a **note** comes out as a written book (up to 40 pages), a **picture** as a map you can hang in an item frame. "Print" is in Files, Notes and Paint, and `print <file>` in the Terminal. A print costs one sheet of paper from your inventory; in Creative it costs nothing. | paper, paper, paper / iron, redstone, iron / iron, iron, iron |
| **Switch** | Gives the redstone beside it a full signal while it is on. Turn it in the **Smart Home** app or with `switch <name> on` in the Terminal, from any laptop on the router. | (empty), redstone torch, (empty) / iron, redstone, iron |
| **Speaker** | Plays the tune that **Dynafy** plays on the router. | planks, note block, planks / planks, redstone, planks |
| **Monitor** | A laptop within two blocks of it has a larger screen (as large as your game's window allows). | glass pane ×3 / iron, redstone, iron / (empty), iron, (empty) |

![A picture printed as a map, in the game](docs/game-map.png)

Everybody on the router turns its switches. Only the owner of a thing, or the owner of the
router, gives it a name. The server keeps the things in `dynalaptop/gear.txt`.

## Colours

The laptop comes in the sixteen colours of the dyes: put a laptop of any colour and a dye
together at a crafting table. A dyed laptop is a laptop like any other.

## The USB drive

A small item (iron nugget, redstone, iron nugget in one row). Hold it in your hand while you sit
at a laptop: **Files** then has a "USB drive" button. "To USB" copies a file of your desk onto
the drive, "Copy here" copies one from the drive to your desk. The files are on the item itself,
so you can hand the drive to another player. A drive holds 8 files.

![The USB drive in Files](docs/usb.png)

## With the Pocket Phone

Dyna Laptop works alone. With the **Pocket Phone** mod (0.10.0 or later) in the same game and on
the same server, the two find each other:

- **Dyna Cloud.** The laptop's **Cloud** app signs in with the password of your phone's Dyna
  Cloud account. (The account is made on the phone; the laptop has none of its own. A wrong
  password on the laptop counts as a wrong try on the phone does.) Signed in, your laptop's notes
  and pictures are on your phone in the app **Dyna Drive**: read them there, change a note, write
  a new one, delete one, and it is the same on the laptop at once. Signing out on the laptop
  closes the drive to the phone again.
- **DynaTok.** `dynatok.com` in the laptop's browser shows DynaTok inside the page, with your
  account: what you watch, like and post there is on your phone as well. With Pocket Phone 0.11.0
  the page is DynaTok alone: no frame of a phone, no clock, no home bar, and no way from the page
  into the rest of the phone. (With Pocket Phone 0.10.0 the page showed the whole phone.) Make the
  window fill the screen (the middle button) for a larger picture.
- **Photos and videos** (Pocket Phone 0.11.0). Signed in to Dyna Cloud, `photos.dyna` in the
  browser shows what you took with your phone's camera: a list on the left, the one you choose
  large on the right. Click one, or go through them with the arrow keys; **Tab** changes between
  photos and videos; a click on a video, or the space bar, stops it and lets it go on; **M**
  silences it. They are the files of your phone, on your own computer: the page reads them there.
  Nothing is sent to the server, and a desk that is not signed in is sent to the Cloud app first.
  The page does not delete or change anything; that is done on the phone.

Without the Pocket Phone, the Cloud app, `dynatok.com` and `photos.dyna` say that they come with
that mod.

![DynaTok in the laptop's browser, in the game](docs/game-dynatok.png)

![The phone's photos in the laptop's browser, in the game](docs/game-photos.png)

![A video of the phone playing in the laptop's browser, in the game](docs/game-videos.png)

![Signed in to Dyna Cloud, in the game](docs/game-cloud.png)

## Your desk

Everything on the laptop belongs to **you**, not to the block: your files, your mail, your apps,
your wallpaper. The server keeps it, and you find it again on every laptop of that server. Two
players at the same laptop each see their own desk.

![Widgets on the desktop](docs/widgets.png)

- **Widgets.** Settings turns three of them on and off: a **clock** with the date, your **pinned
  notes** as yellow slips (pin a note in Files or Notes; three at most), and a small
  **calculator**.
- **A password for your desk.** Settings, "Lock": type 4 to 32 characters and press "Set". From
  then on every laptop asks for it before it shows your desk. "Off" takes it away again. After
  five wrong passwords there is a wait of thirty seconds. The server keeps only a check of the
  password, not the password.
- **Forgotten it?** An operator of the server types `/laptop unlock <player>`, in the game or at
  the server's console. (On Minecraft 26.4 and 26.4.1 the player has to be on the server then.)

![The lock screen](docs/lock.png)

The server keeps the desks in the world's folder, in `dynalaptop/`: one text file for each
player, and `players.txt` with the names it has seen.

## The apps

| App | What it does |
|---|---|
| **Files** | Every note and picture you saved. Click one twice to open it; rename it; delete it; print it; pin a note to the desktop; copy it to a USB drive. A desk holds 48 files. |
| **Notes** | Write, give it a name, save. A note holds 6000 letters. Ctrl+V pastes. "Pin" and "Print" save first. |
| **Paint** | Pictures of 16 by 16 or 32 by 32 dots in sixteen colours, with a pencil and a bucket. "Print" makes a map of it. |
| **DynaMail** | Mail to any player the server has ever seen, by name. A file of your desk can go with it. A letter box holds 60 letters. Somebody who is not at a laptop is told in chat that mail came. |
| **Market** | More apps, put on your desk or taken off it, on two pages: **Calculator**, **Snake**, **Chat**, **Board**, **Terminal**, **Sweeper**, **Slide**, and the eight below. |
| **Settings** | Six wallpapers and six colours, the widgets, the desk's password. |
| **Task Manager** | The apps that are open, with "End" for each, and how fast the router answers. The figures for processor and memory are for show: DynaOS has neither. |
| **Network**, **Arcade**, **Browser**, **Cloud** | See "The router" and "With the Pocket Phone" above. |
| **Terminal** | A line to type at: `help`, `ls`, `cat` (a picture comes out in letters), `rm`, `echo text > file`, `open`, `apps`, `net`, `mail`, `whoami`, `date`, `switch` (lists the switches), `switch <name> on` or `off`, `print <file>`, `ping`, `cowsay`, `neofetch`, `clear`. |
| **Sweeper** | Nine by nine squares, ten of them with a creeper under them. |
| **Slide** | Slide the tiles with the arrows; two of the same number become one of twice that. |
| **Smart Home** | The things around your router: turn a switch, give a thing a name. |
| **Dynafy** | Seven old tunes that belong to everybody (Ode to Joy, Greensleeves, For Elise and others), played note by note with the sound of a note block: at the router's speakers, or at the laptops on the router when it has no speaker. One tune at a time for a router; everybody on it sees what plays. |
| **CraftApp** | A handbook: brewing, what the villagers trade, what an anvil costs, and a counter for the levels an anvil asks when two things are joined. |
| **StockApp** | Type a word and it finds that in the chests, barrels and shulker boxes within 24 blocks of your router: which box, how many, where. "Show" lets green sparks rise from the box for a while. |
| **Radar** | The world's clock and day, the moon and what it means for slimes, the weather now and what the game has planned next, and whether you can sleep. |
| **Dyna Bank** | An account for **diamonds** and **emeralds**: pay in from your inventory, take out, send to another player by name (also one who is not on the server now). It keeps your last receipts. With the Pocket Phone on the server the account belongs to Dyna Cloud and opens after you signed in with the Cloud app. |
| **Server News** | What the operators of the server publish. Twelve posts are kept. In a world of your own you are the operator. See "How news reaches the players" below. |
| **Skin Studio** | Tries a picture of yours on a figure: as a shirt, as a cape, as a banner. It is a preview; see below. |

![Smart Home, in the game](docs/game-smart-home.png)

![StockApp](docs/stock.png)

![Radar](docs/radar.png)

![Dyna Bank](docs/bank.png)

![Dynafy](docs/dynafy.png)

![The terminal](docs/terminal.png)

![Mail, in the game](docs/game-mail.png)

## What it does not have

- **Skin Studio only shows.** It does not change the skin other players see, and it does not make
  a cape or a banner item. The game takes a player's skin from Mojang's servers, and a banner is
  made of fixed patterns, so neither can be painted by a mod on the server alone. A picture does
  become a real thing through the printer: as a map.
- **The speakers play tunes, not sound files.** Dynafy's music is written note by note; it cannot
  play a song from the internet or a music disc.
- **A monitor does not show somebody else's laptop.** It makes the screen of the laptop beside it
  larger, no more.
- **No slides, no video calls, no auction house, no office chair.** "Slide" is a puzzle.
- The browser shows only the sites that live on the server; it does not reach the real internet.
- Dyna Laptop and Pocket Phone are still two jars. They find each other when both are there.

The typing boxes are simple: letters are added and taken away at the end of the text; there is no
cursor to move into the middle, and no selecting.

## Trying it without Minecraft

`laptop/preview/build.sh`, then `laptop/preview/run.sh serve`, and open `http://localhost:8110/`:
DynaOS in the browser, the same screen and the same desks as in the game. There is a second
player on that little server, Steve, who answers your mail and your chat. Your router there is
"Home Wi-Fi"; Steve's wants the password `creeper`; the Cloud app takes `dynacloud`. Around your
router there stand two switches, a printer and two speakers; there are four chests for StockApp,
you carry 14 diamonds, 40 emeralds and 16 sheets of paper, hold a USB drive, and are an operator.
What the preview cannot show is said in words instead: a print is counted, a tune is not heard.
There is no phone in the preview, so `dynatok.com` says where DynaTok comes from. (Needs Java 25
with a compiler.)

## How it is tried

- `laptop/preview/build.sh` and `laptop/preview/run.sh test` try the desks and the screen without
  the game: files, mail, the market, the windows' buttons, routers and their passwords, rounds of
  all five games of the Arcade with people and with bots, the browser, the chat, the board, the Cloud app against a pretend cloud, the desk's
  password, the widgets, the printer, the switches, the speakers, the USB drive, the bank, the
  news and the other new apps against a pretend world, and what a meddling player could send
  (322 checks). `run.sh shots` draws the pictures of the
  screen in `docs/`.
- `laptop/preview/run.sh link` (after `preview/build.sh` in the repository's root) puts the real
  laptops beside the real server of the Pocket Phone, both without the game: signing in with the
  phone's password, and the phone reading, writing and deleting the laptop's files (19 checks).
- `./gradlew -p laptop runClientGameTest` starts the real game, puts a laptop down with a real
  right click, and uses it with the real mouse and keys: notes, paint, the market, mail, the three
  buttons of a window, a router beside it, joining its network, the browser, a round of Trails
  against the server's own player to its end, then Tank Battle chosen with the arrow, one step
  of the tank with a real key, and that round to its end, and the router taken away. Then the new things:
  their names, recipes and drops; a red laptop beside a monitor; a click in Smart Home that
  turns a switch on and lights the redstone lamp beside it; a note printed as a written book and
  a picture as a map, which is then picked up and held; a file copied to the USB drive in the
  hand; three of five diamonds paid into the bank and one taken out again; a tune started; the
  Radar reading the world's clock; StockApp finding the iron in a chest; news published from the
  screen and with `/laptop news`, and both headlines arriving in the game's chat; a desk
  password set and taken off with `/laptop unlock` (64 checks).
- GitHub does all of this for all four versions of the game before a jar goes on the download
  page, and then once more **with the Pocket Phone's jar in the same game** (75 checks): there
  `dynatok.com` shows DynaTok inside the page, the phone's Dyna Cloud account is made by
  typing into that page with the real keys, the page is asked whether it shows DynaTok alone and
  whether keys and a click lead out of it, a wrong password is refused by the laptop's Cloud
  app, and the right one signs it in. Then two photos and a video are put into the phone's own
  folder, `photos.dyna` lists them, the arrow keys go through them, and the video plays.

Not tried, of what 0.3 brought: whether a speaker can be **heard** (the test sees that the tune
plays on the router, not the sound); the lock screen and the widgets in the game (they are tried
without it; in the game the password is set and taken off on the server's side); copying from the
USB drive back to a desk, dyeing a laptop at a crafting table and crafting anything by hand (the
game is asked whether it has the recipes); sending diamonds from one player to another in the
game; a monitor in a window larger than the test's (there the screen is already as large as the
window). In the game the lines for printing, the drive, the bank, the tune and the news are
handed to the server as the screen sends them; only Smart Home, the Radar, StockApp and the
Market are clicked with the real mouse.

Not tried, as before: the phone's Dyna Drive app in the game (it is tried without the game, against a
pretend laptop, and the server's side of it against the real laptops); a video playing in
DynaTok inside the page (the test's world has no videos: the page shows the phone and DynaTok
loading); two players on a real server at the same time (two laptops on one router, the five
games between two and more people, the chat, the board and mail between two players are tried only
without the game; in the game there is one player, who plays Trails and Tank Battle against the
server's own; Ping Pong, Snakes and Painters are played only without the game, and the mouse
on the Ping Pong table is tried there too, not in the game),
a router put down by hand with a right click (the test sets the block and tells the game who
placed it), and a server with other mods on it.

## Building

From the repository's root: `./gradlew -p laptop build` (Java 25). The jar is then in
`laptop/build/libs/`.

## Layout

- `src/main/java/.../core/`: the desks, the server's side. No Minecraft in it.
- `src/client/java/.../ui/`: DynaOS and its apps. No Minecraft in it either.
- `src/main/java/.../DynaLaptop.java`, `LaptopBlock.java`, `RouterBlock.java`, `GearBlock.java`, `SwitchBlock.java`, `McGear.java`, `LaptopPackets.java`: the blocks and the server's side in the game.
- `src/main/java/.../core/PhoneLink.java` and `src/client/java/.../client/PhoneGuest.java`: the two places where the laptop looks for the Pocket Phone, by name.
- `src/client/java/.../client/`: the screen in the game.
- `src/main/resources/`: the models, textures, recipes and loot tables. All of them are written by `tools/make_art.py`.
- `src/gametest/`: the test in the real game. `test/`, `test-link/` and `preview/`: the tests without it.

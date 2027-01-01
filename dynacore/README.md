# Dyna's Core, by Dynacrown👑

A plugin for a **Paper** server. A Paper server runs plugins and no mods, so a mod such as Pocket Phone has nobody to talk to there. Dyna's Core is that somebody: it runs the server half of Dynacrown's mods on Paper. Two mods are made for it: **Pocket Phone** and the **Dyna👑Realm sign-in**.

Download: the page **[Dyna's Core](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-core)**, the file `DynaCore-<version>.jar`. It is for Paper 26.1.2 and newer and needs Java 25, as the server itself does.

![The phone in the hand of a player on a Paper server](docs/phone-on-paper.png)

*A player on a Paper 26.1.2 server with Dyna's Core and Pocket Phone in `dyna_mod`: the picture GitHub's test took.*

## Setting it up

1. Put `DynaCore-<version>.jar` into the server's `plugins` folder and start the server once.
2. Beside `plugins` there is now a folder `dynacore`:

   | In `dynacore` | What it is for |
   | --- | --- |
   | `dyna_mod/` | Mods go here, as `.jar` files. |
   | `data/<mod>/` | Each mod's own folder: everything it stores. Never deleted by the plugin. |
   | `pack/` | The mods' textures as one resource pack, made by the plugin. |
   | `config.properties` | The settings. |
   | `README.txt` | These notes, in short. |

3. Put a mod's jar into `dyna_mod`, for example `pocketphone-<version>+mc<your version>.jar` from the [Pocket Phone page](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/pocket-phone). The very same jar the players use.
   The plugin takes it in within a few seconds, without a restart: it makes the mod's folder (for the phone: `data/pocketphone` with `dynatok` in it), opens the mod's channels and starts the mod's server half. The log says so.
4. Players put the mod into their own game (Fabric Loader, Fabric API, the mod). Players who were on the server while a mod was put in join again once.

Changing or removing a jar needs a restart of the server.

## What it does for a mod

- **Folders and files.** Each mod gets `data/<its id>/` and the folders it asks for.
- **Packets.** What a player's game sends on the mod's channels reaches the mod's server half, and its answers reach the players: messages, calls, video, DynaTok, streams, the bank.
- **Video and audio between players.** A mod can also name channels that the plugin simply passes on from one player to the others (everybody, or only those within so many blocks), with a limit on how much one player may send in a second.
- **Textures.** Everything under `assets/` in the mods' jars becomes one resource pack. A player whose game does not have a mod is asked, a few seconds after joining, whether to download it; the plugin hands it out itself on port **8127** (TCP). Open that port to the players, or put the pack on the web and set `textures.url`.

## With Pocket Phone

With `pocketphone-0.9.0` or newer in `dyna_mod`:

- A player **with the mod** gets a phone in the inventory on joining. On Paper it is a piece of paper that is told to look like the phone (a Paper server cannot have an item of a mod); the mod opens the phone on a right click with it. The key **K** opens the phone with nothing in the hand. `/phone` gives a lost one back.
- Messages, calls, video calls, DynaTok, streams, Dyna Cloud, DynaBank and the Shop (emeralds and gold nuggets from the inventory), DynaLock (chests and doors) and the torch run on the server.
- A player **without the mod** can play as always. They are offered the textures, so the phones others carry look like phones to them; they have no phone of their own, because the phone is the mod.

## With the Dyna👑Realm sign-in

With `dynarealm-login-1.1.0` or newer in `dyna_mod` (from the [sign-in's page](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-realm-login); it needs Dyna's Core 1.1.0 or newer):

- Everybody who joins is asked for a password before they can do anything: a new player chooses one, a known player gives theirs. Players need nothing for it: the game's own dialog asks, and `/register <password> <password>` and `/login <password>` work as well.
- Until the password is right, the phone and every other mod in `dyna_mod` neither hear that player nor reach them, and the textures are offered only afterwards.
- Passwords and settings are in `dynacore/data/realmlogin/`. All about it: [login/README.md](../login/README.md).

The order in which the two jars are put in does not matter.

## In the console

| Command | What it does |
| --- | --- |
| `dynacore status` | The mods, how each one does, how many players have it, the textures. |
| `dynacore reload` | Reads `config.properties` again and looks for new jars. |
| `dynacore textures <player>` | Asks a player to download the textures now. `*` for everybody. |

In the game these need the permission `dynacore.admin` (operators have it).

## Settings (`dynacore/config.properties`)

| Setting | Default | Meaning |
| --- | --- | --- |
| `textures.offer` | `true` | Offer the textures to players who lack a mod. |
| `textures.required` | `false` | `true`: a player who says no cannot stay. |
| `textures.port` | `8127` | The port the plugin hands the textures out on. |
| `textures.address` | empty | The server's address for that download. Empty: the address the player joined by. |
| `textures.url` | empty | A full address of the pack elsewhere on the web; then the plugin hands out nothing itself. |
| `relay.bytes-per-second` | `400000` | How much one player may have passed on to others in a second. |
| `mods.scan-seconds` | `5` | How often `dyna_mod` is looked at for new jars. `0`: only at the start and on `dynacore reload`. |

## Making a mod for Dyna's Core

Put a file `dyna.mod.json` at the top of the mod's jar:

```json
{
  "id": "pocketphone",
  "name": "Pocket Phone",
  "version": "0.9.0",
  "server": "com.dynacrown.pocketphone.paper.PaperSide",
  "channels": { "in": ["pocketphone:up"], "out": ["pocketphone:down"] },
  "relay": [{ "channel": "mymod:voice", "reach": 24 }],
  "folders": ["dynatok"]
}
```

- `server`: a class in the jar that implements `com.dynacrown.dynacore.api.DynaMod` and has a constructor without arguments. It may use Paper's API. Leave it out when the mod needs no code on the server.
- `channels.in` / `channels.out`: what the players' games send and what the server sends, as the mod's Fabric side names them. The bytes are the packet's body as the game writes it; `DynaText` reads and writes a single text the way `ByteBufCodecs.stringUtf8` does.
- `relay`: channels that are passed on between players as they are, each packet with 16 bytes in front that say who it is from. `reach` in blocks; 0 or left out: everybody.
- `folders`: folders to make inside the mod's own.
- `"textures": false` (from 1.1.0): nothing under the jar's `assets` is offered to players. For a mod whose pictures are of use only to a game that has the mod, such as the picture behind the sign-in's own screen.

A picture right inside `assets/<mod id>/` (the mod's icon) is never offered; textures are in the folders below it.

`DynaMod` is told `start`, `tick`, `joined`, `ready` (the player's game has the mod), `left`, `received` and `stop`; `DynaServer` gives it its folder, `send`, `has` and the log.

From 1.1.0 a mod can **hold a player back**: `server.hold(player, true)`. Until the mod lets go (`hold(player, false)`, or the player leaves), what that player's game sends reaches no other mod, no other mod's packets reach them, video and audio of others pass them by, and the texture offer waits. The sign-in does this while it asks for the password. What the player may do in the world is the holding mod's own business (Paper's events). On a Dyna's Core older than 1.1.0 the call fails, and the mod is reported as stumbling.

A jar that has only a `fabric.mod.json` is taken in too: it gets its folder and its textures go into the pack. Its own server code cannot run on Paper; that takes a `dyna.mod.json` and a server half written for it.

## Building and testing

- `dynacore/test/run.sh` tries the plugin's logic without a server (171 checks). It needs a Java 25 compiler.
- `./gradlew -p dynacore build` builds `dynacore/build/libs/DynaCore-<version>.jar`.
- `ci/paper.sh <version> <folder>` starts a real Paper server with the plugin, puts the phone's jar into `dyna_mod` while it runs, and lets the real game join and use the phone; then it puts the sign-in's jar beside it and lets the game join again and sign in. GitHub does this on every push.

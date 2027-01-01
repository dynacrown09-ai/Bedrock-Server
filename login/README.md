# Dyna👑Realm sign-in

A mod of its own for the Dyna👑Realm server, by Dynacrown👑. Everybody who joins is asked for a
password before they can do anything: a new player chooses one, a known player gives theirs.

**It goes on the server. Players need nothing**: no mod, no Fabric, no resource pack.

It has nothing to do with Pocket Phone: either mod works without the other, and both work on the
same server.

## Putting it on the server

Take the jar for your version of Minecraft: Java Edition from the download page
[Dyna Realm sign-in](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-realm-login):
`dynarealm-login-1.1.0+mc26.1.2.jar`, `…+mc26.3.jar`, `…+mc26.4.jar` or `…+mc26.4.1.jar`. The same
jar is for both kinds of server.

**A Fabric server** (a server that runs mods):

1. The server needs Fabric Loader and Fabric API (as for Pocket Phone).
2. Put the jar in the server's `mods` folder and start the server. That is all.

**A Paper server** (a server that runs plugins), from version 1.1.0:

1. The server needs the plugin [Dyna's Core](../dynacore/README.md), version 1.1.0 or newer, in
   its `plugins` folder. Start the server once: the folder `dynacore` appears.
2. Put the jar in `dynacore/dyna_mod`, beside the phone's if the phone is there. Within seconds,
   without a restart, the log says `Dyna Realm sign-in 1.1.0 is running`, and from then on
   everybody who joins is asked. Players who are on the server at that moment are put before
   the gate too, and asked by the dialog.

On a Paper server the sign-in does the same as on a Fabric server. What differs is said below
under [On a Paper server](#on-a-paper-server).

## What a player sees

The game's own dialog, which the server asks the game to show: the server's name, a word of
welcome, the box for the password (two boxes for a new player), and the buttons
"Create my password" (or "Enter the realm") and "Leave". Escape does not close it.

![The dialog for a new player](docs/dialog-new-player.png)
![A wrong password](docs/dialog-wrong-password.png)

A player can also type it in chat: `/register <password> <password>` the first time and
`/login <password>` after that. Chat says so, in case the dialog is not on the screen.

Two things the game's dialog cannot do, since it is the game's and not the mod's:

- it shows the password as it is typed, not as dots;
- it cannot show a picture of the server's own.

### With the picture (optional)

A player who puts the same jar in their own `mods` folder gets the mod's own screen instead of the
dialog: the picture of the crowned miner behind the form, the password as dots, the time left
counting down. Nobody has to; the server treats both kinds of player alike.

![The mod's own screen](docs/1-new-player.jpg)

## What a player who has not signed in can do

Nothing. Until the password is right, the server takes no notice of what their game sends: they
cannot walk, break or place a block, open a chest, drop or pick up a thing, chat, or use a command
other than `/login` and `/register`. Nothing hurts them either. Other mods on the server do not
hear them. When they are in, they stand where they stood.

Neither the dialog nor the mod's screen can be closed: Escape does nothing. "Leave" takes the
player off the server. Should the dialog go from a player's screen all the same, it comes back as
soon as they try to click or chat.

Somebody who takes longer than two minutes, or gives five wrong passwords, is sent off the server
and can join again.

## Commands

| Command | Who | What |
| --- | --- | --- |
| `/register <password> <password>` | a new player | chooses the password (instead of the dialog) |
| `/login <password>` | a known player | signs in (instead of the dialog) |
| `/changepassword <old> <new>` | a player who is in | changes the password |
| `/logout` | a player who is in | asks for the password again, as joining does |
| `realmlogin reset <player>` | the server's console only | forgets a player's password: they choose a new one next time |
| `realmlogin list` | the server's console only | the players who have a password |

On a Paper server there is also `realmlogin status` (console only): who stands at the door right
now, how each is asked, and what they were last told.

## Files on the server

Both are made the first time the server starts: in `config/dynarealm-login/` on a Fabric server,
in `dynacore/data/realmlogin/` on a Paper server.

`settings.properties`:

| Line | At first | Meaning |
| --- | --- | --- |
| `server-name` | `Dyna👑Realm` | the name at the top of the screen |
| `shortest-password` | `6` | fewest characters |
| `longest-password` | `32` | most characters |
| `seconds-to-sign-in` | `120` | time before a player is sent off |
| `wrong-passwords-allowed` | `5` | wrong passwords before a player is sent off |
| `ask-in-own-worlds` | `false` | ask in a single-player world too |

`passwords.txt`: one line a player. A password is never written as it was typed, only as a
scrambled form of it (PBKDF2 with HMAC-SHA256, 100,000 rounds, a salt of its own for each player),
so nobody who reads the file learns a password, the owner included. Keep the file all the same:
without it everybody chooses a new password.

A single-player world asks nobody, unless `ask-in-own-worlds=true`.

## On a Paper server

The same gate, the same dialog, the same words and the same files.

![The dialog on a Paper server](docs/paper-dialog.png)

*A known player without the mod on a Paper 26.1.2 server with Dyna's Core: the picture GitHub's
test took. The purple square is the phone of a player whose game has neither the phone mod nor
its textures.*

These things differ:

- **Other mods and plugins.** The other mods in `dyna_mod` (the phone) neither hear a player who
  has not signed in nor reach them: Dyna's Core sees to that. Other *plugins* are a different
  matter: the sign-in stops what the player does before the plugins act on it (walking, chat,
  commands, blocks, chests, things, fights), but a plugin that looks at what was stopped all the
  same, or that talks to the player's game by a way of its own, is not held back by it.
- **The phone's textures.** Dyna's Core offers them to a player without the phone only once they
  have signed in, so the question does not cover the sign-in.
- **The server's log.** A Paper server writes every command a player types into its log. The
  lines with `/login`, `/register` and `/changepassword` are kept out of it, so no password
  stands there.
- **A game with the jar** gets the mod's own screen on a Paper server too. The picture of that
  screen is not part of the textures Dyna's Core offers: it is of use only to a game that has
  the jar, which has the picture already.
- A changed or removed jar needs a restart of the server, as for every mod in `dyna_mod`.

## Trying it without Minecraft

    login/preview/build.sh
    login/preview/run.sh serve 8090     # the optional screen in a browser, with the real gate behind it
    login/preview/run.sh test           # 264 checks of the gate, the door and the screen
    login/preview/run.sh shots          # the pictures in login/docs

These need only Java (`JAVA` and `JAVAC` may name the programs to use).

## Building

    ./gradlew -p login build                # the jar, in login/build/libs
    ./gradlew -p login runClientGameTest    # starts the game and signs in, as GitHub does
    ci/paper.sh 26.1.2 /tmp/out             # a real Paper server with Dyna's Core, the phone and the sign-in

The version of Minecraft is the one in `login/gradle.properties`, or the property
`minecraft_version` (with `fabric_api_version`) given on the command line.

## Layout

| Where | What |
| --- | --- |
| `src/main/java/…/realmlogin/core` | the gate: passwords, settings, who is held (no Minecraft in it); `Door` is the whole course of a sign-in, told apart from any server |
| `src/main/java/…/realmlogin` | the side of a Fabric server: events, commands, `Dialogs` (the game's own dialog), and `Guard`, which decides what a held player's game may send |
| `src/paper/java/…/realmlogin/paper` | the side of a Paper server, run by Dyna's Core: `PaperSide` (events, commands), `PaperDialogs` (the dialog), `LogHush` (passwords out of the log) |
| `src/main/resources/dyna.mod.json` | tells Dyna's Core about that side |
| `src/main/java/…/realmlogin/mixin` | the door where the server takes a player's packets |
| `src/client/java/…/realmlogin/ui` | the optional screen with the picture (no Minecraft in it) |
| `src/client/java/…/realmlogin/client` | that screen put into the game, for players who have the jar |
| `src/client/resources/…/textures/gui/background.png` | the picture behind the form |
| `src/gametest` | the test that signs in in the real game |
| `preview`, `test` | the browser preview and the checks without the game |
| `art` | the skin and the pose the picture was made from |

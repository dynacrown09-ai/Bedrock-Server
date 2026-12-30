# Dyna👑Realm sign-in

A mod of its own for the Dyna👑Realm server, by Dynacrown👑. Everybody who joins is asked for a
password before they can do anything: a new player chooses one, a known player gives theirs.

![A new player](docs/1-new-player.jpg)
![A wrong password](docs/6-wrong-password.jpg)

It has nothing to do with Pocket Phone: either mod works without the other.

## Putting it on the server

1. The server needs Fabric Loader and Fabric API (as for Pocket Phone).
2. Take the jar for your version of Minecraft: Java Edition from the download page
   [Dyna Realm sign-in](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-realm-login):
   `dynarealm-login-1.0.0+mc26.1.2.jar`, `…+mc26.4.jar` or `…+mc26.4.1.jar`.
3. Put it in the server's `mods` folder and start the server.
4. Give the same jar to the players, for their own `mods` folder: it is what shows the screen.

A player **without** the mod is not turned away. They stand still, and chat tells them to type
`/register <password> <password>` the first time and `/login <password>` after that.

## What a player who has not signed in can do

Nothing. Until the password is right, the server takes no notice of what their game sends: they
cannot walk, break or place a block, open a chest, drop or pick up a thing, chat, or use a command
other than `/login` and `/register`. Nothing hurts them either. Other mods on the server do not
hear them. When they are in, they stand where they stood.

The screen cannot be closed: Escape does nothing, and neither does the key for the inventory.
"Leave" takes the player off the server.

Somebody who takes longer than two minutes, or gives five wrong passwords, is sent off the server
and can join again.

## Commands

| Command | Who | What |
| --- | --- | --- |
| `/register <password> <password>` | a new player without the mod | chooses the password |
| `/login <password>` | a known player without the mod | signs in |
| `/changepassword <old> <new>` | a player who is in | changes the password |
| `/logout` | a player who is in | asks for the password again, as joining does |
| `realmlogin reset <player>` | the server's console only | forgets a player's password: they choose a new one next time |
| `realmlogin list` | the server's console only | the players who have a password |

## Files on the server

Both are in `config/dynarealm-login/` and are made the first time the server starts.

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

## Trying it without Minecraft

    login/preview/build.sh
    login/preview/run.sh serve 8090     # the screen in a browser, with the real gate behind it
    login/preview/run.sh test           # 173 checks of the gate and the screen
    login/preview/run.sh shots          # the pictures in login/docs

These need only Java (`JAVA` and `JAVAC` may name the programs to use).

## Building

    ./gradlew -p login build                # the jar, in login/build/libs
    ./gradlew -p login runClientGameTest    # starts the game and signs in, as GitHub does

The version of Minecraft is the one in `login/gradle.properties`, or the property
`minecraft_version` (with `fabric_api_version`) given on the command line.

## Layout

| Where | What |
| --- | --- |
| `src/main/java/…/realmlogin/core` | the gate: passwords, settings, who is held (no Minecraft in it) |
| `src/main/java/…/realmlogin` | the server side: events, commands, and `Guard`, which decides what a held player's game may send |
| `src/main/java/…/realmlogin/mixin` | the door where the server takes a player's packets |
| `src/client/java/…/realmlogin/ui` | the screen (no Minecraft in it) |
| `src/client/java/…/realmlogin/client` | the screen put into the game |
| `src/client/resources/…/textures/gui/background.png` | the picture behind the form |
| `src/gametest` | the test that signs in in the real game |
| `preview`, `test` | the browser preview and the checks without the game |
| `art` | the skin and the pose the picture was made from |

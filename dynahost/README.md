# DynaHost

**Your own Minecraft server on your own PC. By Dynacrown👑**

DynaHost is a Windows program that creates, starts and looks after Minecraft: Java Edition servers on
the computer it runs on. You pick a kind of server, a version and a game; it fetches what is needed,
starts the server, and shows the address your friends type in.

![DynaHost with a running server](docs/console.png)

*The built program on Windows, with a real Paper 26.4.1 server (SkyBlock, Bedrock players on) that
was started from this window. The picture was taken by the build itself.*

## Get it

Download from the release page: **https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynahost**

| File | What it is |
| --- | --- |
| `DynaHost-Setup-1.0.0.exe` | The installer. Puts DynaHost in the Start menu. |
| `DynaHost-Portable-1.0.0.exe` | The same program without installing. Just run it. |

For Windows 11 (and 10), 64-bit. The first time, Windows says **"Windows protected your PC"**, because
the program is not signed with a paid certificate: choose **More info**, then **Run anyway**.

## What it does

- **Kinds of server:** Paper, Purpur, Fabric, Forge, NeoForge, Vanilla, or a server `.jar` of your own.
  Each is fetched from its makers' own service; DynaHost carries no Minecraft server itself.
- **Java:** the right version for the Minecraft version you chose (8, 17, 21 or 25) is found on the PC
  or fetched once (Eclipse Temurin). You install nothing by hand.
- **One-click games:** Survival, Creative, Hardcore, Peaceful, Flat world, and the island games
  SkyBlock, OneBlock, AcidIsland and CaveBlock (these need Paper or Purpur on Minecraft 26.1 or newer).
- **Mod packs:** search Modrinth, pick a pack, and DynaHost makes a Fabric, Forge or NeoForge server of the
  right version filled with the pack's mods.
- **Console:** what the server says, live, and a line to type commands into.
- **Players:** who is playing; make admin, kick, ban and lift a ban, the guest list (whitelist).
- **Plugins and mods:** search Modrinth for add-ons that fit the server's kind and version, install
  them with what they need, switch one off without deleting it, update them all. Fabric servers
  automatically try to install Fabric API and Fabric Language Kotlin when they are set up or started.
- **Bedrock players:** one switch sets up Geyser and Floodgate, so phones, consoles and the Windows
  edition can join a Paper or Purpur server.
- **Files:** look through the server's folder, edit its settings files, upload, rename, delete.
- **Worlds and backups:** back up the world while the server runs, put a backup back, bring in a world
  from a `.zip`.
- **Settings:** memory, port, game mode, difficulty, most players, guest list, and so on. The global
  Settings panel also has Dark, Light and Match-system themes.
- **When something goes wrong:** the usual troubles (port in use, out of memory, wrong Java, a plugin
  that does not fit) are said in plain words, and a server that falls over is started again.
- **In the background:** close the window and the servers can keep running beside the clock.

## A mod or plugin of your own

A `.jar` that is on your PC already (one you made, or one downloaded elsewhere) needs no Modrinth:

1. Open the server and go to **Mods** (a Fabric, Forge or NeoForge server) or **Plugins** (Paper or Purpur).
2. Press **Add from this PC** and choose the `.jar` file, or several.
3. Start the server, or restart it if it runs.

The file must be made for the server's kind and Minecraft version: a Fabric mod for 26.1.2 goes on a
Fabric 26.1.2 server. Most Fabric mods also need **Fabric API**: search for it on the same page and
press Install. Mods that are not server-side only must be in each player's own game too.

### How to tell that it runs

DynaHost reads the note every mod and plugin file carries inside it (its name, its version, what kind
of server it is for) and tells you three times:

1. **On the Mods or Plugins tab, at once:** each file is shown under its real name and version. A file
   the server cannot load has the reason under it in red: a plugin among the mods, a mod for the
   player's game only, a damaged file.
2. **In the Console, before the server starts:** `DynaHost: 3 mods in the "mods" folder:` and one line
   for each, marked `on`, `off` (switched off) or `!!` (cannot work, with the reason).
3. **In the Console, once the server is up:** `DynaHost: the server loaded 2 mods: …`, and for each one
   the server never named, a red line saying it is most likely not loaded. The tab then shows
   **Loaded** or **Not loaded** beside each file.

"Loaded" means the server itself named the mod when it started (Fabric lists its mods first of all,
Paper writes "Enabling …" for each plugin). NeoForge does not always list its mods, so there a mod is
only ever marked Loaded, never Not loaded.

![The Console naming the mods](docs/mods-console.png)

*From the preview, where a stand-in plays the server. On Windows the build checks the same lines with a real Fabric server and a real mod.*

## How friends join

- **On this PC:** `localhost`
- **On the same Wi-Fi:** the "Same Wi-Fi" address DynaHost shows while the server runs.
- **From elsewhere:** DynaHost does **not** give you a public address. Either forward the server's
  port in your router to this PC, or run a tunnel service of your choice beside it. The "How?" link
  in the app explains both.

## Offline

The first time you make a server of some kind and version, DynaHost needs the internet to fetch the
server and Java. After that, starting, stopping, the console, players, files and backups all work with
no internet, and another server of the same kind and version can be made from what was fetched before.
Searching Modrinth always needs the internet. Players' accounts are checked by Minecraft's own service
when they join, which needs the internet too, unless you switch that off in Settings.

## Where things are kept

`C:\Users\<you>\DynaHost`: `servers` (one folder each), `backups`, `java`, `downloads`.
Uninstalling DynaHost leaves this folder alone.

## What it does not do

- No public address, no tunnel of its own (see above).
- No Spigot download: Spigot may not be handed out as a ready file. Paper runs Spigot's plugins.
- Bedrock players and the island games rely on plugins made for the newest Minecraft versions.
- The "what went wrong" hints are a list of known messages, not an AI.
- A mod pack gets the newest loader for its Minecraft version, not the exact one the pack names.

## For developers

```
npm ci
npm start              # the app in its window (needs Electron, which npm ci fetches)
npm test               # DynaHost's own logic against a stand-in server (needs Java on the PATH or DYNAHOST_JAVA)
npm run test:real      # fetches and runs real servers: needs internet, takes ten minutes or more
npm run preview        # the screen in a browser on port 8100, with stand-in servers
npm run dist           # the Windows installer and portable program, into release/
```

- `core/`: the program. `servers.js` (make, start, stop, console), `software.js` (kinds and versions),
  `java.js`, `addons.js` (Modrinth, Geyser, BentoBox, mod packs), `files.js`, `players.js`,
  `backups.js`, `api.js` (the door to the screen: a web server on this computer only).
- `ui/`: the screen (plain HTML, CSS and JavaScript).
- `electron/`: the window.
- `core/demo/`: the stand-in server used by the preview and the tests. It only talks like a server.
- `.github/workflows/dynahost.yml`: the build on Windows. It runs both tests, builds the installer,
  runs it, opens the installed program and starts a real server from its window.

DynaHost is an original program. Minecraft is a trademark of Mojang; DynaHost is not made or
approved by Mojang or Microsoft. Whoever runs a server accepts Minecraft's EULA, and DynaHost asks
for that before it makes one.

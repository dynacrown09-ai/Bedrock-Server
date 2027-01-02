# SimpleWorlds

A tiny multi-world plugin for Paper / Spigot / Purpur servers (Java).
No configs to wrestle with, no learning curve — copy a world folder in,
type a few commands, done.

## Install

1. Put `SimpleWorlds.jar` (in the [`dist/`](dist/) folder, built by GitHub Actions)
   into your server's `plugins/` folder.
2. Start the server once. It automatically creates a **`plugins/Worlds/`** folder.
3. Stop the server (or not — importing works live too), copy your world folder(s)
   into `plugins/Worlds/`, and run `/worlds import` in game.

## Importing your own worlds, step by step

1. Shut down the server (safest, so nothing writes into the world while you copy).
2. Copy your world folder into `plugins/Worlds/` so it looks like:
   ```
   plugins/Worlds/MyWorld/level.dat
   plugins/Worlds/MyWorld/region/...
   ```
   (Any normal Bukkit/Paper world folder works — the one containing `level.dat`.)
3. Start the server, join, and run:
   - `/worlds import` — scans `plugins/Worlds/` for new world folders
   - `/worlds list` — see what's found
   - `/worlds load MyWorld` — load it
   - `/worlds tp MyWorld` — teleport yourself there

Folders named like `my_nether` or `my_end` are auto-detected as Nether / End worlds.
With the default config (`auto-load-imported: true`) every world in `plugins/Worlds/`
is also loaded automatically on server startup.

## Creating new worlds

```
/worlds create <name> [seed] [normal|nether|end] [flat]
```

Examples:

```
/worlds create skyblock 12345 normal
/worlds create hellworld nether
/worlds create flatworld 999 flat
```

The new world folder appears in `plugins/Worlds/` and you are teleported to its spawn.

## Portals between worlds

Portals teleport you to a different world at an exact spot. Two ways to build one:

### Method 1 — Wand selection

1. `/worlds wand` — receive the Worlds Wand.
2. **Left-click** a block = point 1, **right-click** = point 2 (select the empty
   inside of your portal frame).
3. Stand where players should arrive and run:
   `/worlds portal create <id> <destWorld> here`
   (or give exact coordinates: `/worlds portal create myportal skyblock 100,65,-20`)
4. The selection fills with portal blocks. Walk in to teleport!

### Method 2 — Build a frame by hand

1. Build an obsidian frame and light it with flint & steel, just like a vanilla
   Nether portal. Stand inside it.
2. Run `/worlds portal link <id> <destWorld> here` (or coordinates).
3. The lit frame is registered. Walk through it to teleport!

Managing portals: `/worlds portal list`, `/worlds portal delete <id>`
(deleting clears the portal blocks too).

## Commands

| Command | What it does |
| --- | --- |
| `/worlds list` | List all worlds and whether they're loaded |
| `/worlds create <name> [seed] [normal\|nether\|end] [flat]` | Create + load a new world |
| `/worlds import` | Rescan `plugins/Worlds/` for copied-in world folders |
| `/worlds load <name>` | Load a world |
| `/worlds tp <name> [player]` | Teleport to a world's spawn |
| `/worlds unload <name>` | Unload a world (players inside are moved to the main world) |
| `/worlds delete <name> confirm` | Delete a world folder forever |
| `/worlds wand` | Get the portal selection wand |
| `/worlds portal create <id> <destWorld> [here\|x,y,z]` | Portal from wand selection |
| `/worlds portal link <id> <destWorld> [here\|x,y,z]` | Portal from a lit obsidian frame |
| `/worlds portal delete <id>` | Remove a portal |
| `/worlds portal list` | List portals |
| `/worlds help` | Show help |

Aliases: `/world`, `/mw` also work.

## Permissions

- `simpleworlds.admin` (default: op) — create/import/load/unload/delete worlds, manage portals, teleport other players
- `simpleworlds.tp` (default: everyone) — teleport yourself with `/worlds tp`

## Files the plugin creates

- `plugins/Worlds/` — your world folders live here
- `plugins/Worlds/worlds.yml` — remembered world types/seeds
- `plugins/Worlds/portals.yml` — your portals
- `plugins/SimpleWorlds/config.yml` — plugin settings (`auto-load-imported`)

## Building from source

Needs Java 21 and Maven (first build downloads the Paper API once):

```
mvn package
```

→ produces `target/SimpleWorlds.jar`.

Alternatively, just push to GitHub: the workflow in `.github/workflows/build.yml`
builds the jar on every push and commits it to `dist/SimpleWorlds.jar` automatically.

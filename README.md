# Pocket Phone

A phone you can carry in Minecraft: Java Edition (Fabric). Original code and artwork, MIT licence.

![Every screen of the phone](docs/preview.png)

## Status

Work in progress. The phone itself (all screens and apps, the message server logic, saving) is written
and can be tried in the preview below. The part that puts it into the game (the item, the key to open
it, networking, photos) is not written yet, so the jars built from this branch do not contain a
usable phone so far.

## What the phone has

- Lock screen and home screen (two pages: swipe, scroll or use the arrow keys), six accent colours
- Nine wallpapers; three of them are moving 3D scenes (Warp, Neon, Tunnel), drawn by code like the rest
- DynaBook: a feed where players post text and photos taken with the phone camera, like and comment,
  add each other as friends and chat; posts are kept by the server
- Messages and Contacts: write to other players; history is kept by the server
- GPS: coordinates, compass, saved waypoints with distance and direction, share a location in a message
- Notes, Calculator, Clock (world time, timer, stopwatch), Weather
- Camera and Photos
- Two games, best scores kept on the phone:
  - Brick Breaker: hold Left/Right to move the paddle (or drag it), Space launches the ball
  - Munch, a maze chase: steer with W/A/S/D (arrow keys and swipes work too), P pauses
- Screen Time: time on the phone today and over the last seven days, time per app, how often the
  phone was taken out, alerts received, and an optional daily limit that reminds you once
- Settings

## Trying the phone without Minecraft

The phone's screens do not depend on Minecraft, so they can run on their own with a pretend world.
You need Java 25.

    preview/build.sh          # compile
    preview/run.sh serve      # interactive preview at http://localhost:8080
    preview/run.sh shots      # write a picture of every screen, update docs/preview.png

Checks of the logic (messages, DynaBook, calculator, text editing, saving, both games, screen time,
wallpapers, the picture sent to the browser):

    java -cp preview/out/classes com.dynacrown.pocketphone.preview.SelfTest

With the preview running, this runs the page's own script outside a browser and checks that it
shows what was drawn, that keys reach the games and how many frames arrive (needs Node 22):

    node preview/test/page-test.mjs http://localhost:8080 ws      # or "poll" for the fallback

The preview draws the phone 60 times a second on the computer that runs it and sends only the pixels
that changed, over a WebSocket (plain requests if that is not available). Opened from another
computer, keys and picture still travel over the network; in the game the phone runs on the player's
own computer and there is no such delay.

The preview uses its own lettering that has the same sizes as Minecraft's font; in the game the text
is drawn with the game's font.

## Building the mod

GitHub Actions builds a jar for each supported Minecraft version (26.1.2, 26.4, 26.4.1) on every push.
Open the latest run under the Actions tab and download the artifact `pocketphone-mc<version>`.

## Layout

- `src/main/java/.../core`: code shared by client and server (JSON, protocol, message and DynaBook stores)
- `src/client/java/.../phone`: the phone and its apps, free of Minecraft classes
- `preview/`: the stand-alone preview and checks
- `art/dynabook-icon.png`: the DynaBook icon; after changing it run the preview tool `MakeIcon`

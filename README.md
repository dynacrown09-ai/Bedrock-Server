# Pocket Phone

A phone you can carry in Minecraft: Java Edition (Fabric). Original code and artwork, MIT licence.

![The phone in the preview world](docs/world.png)

![Every screen of the phone](docs/preview.png)

## Status

Work in progress. The phone itself (all screens and apps, the message server logic, saving) is written
and can be tried in the preview below. The part that puts it into the game (the item, the key to open
it, networking, photos) is not written yet, so the jars built from this branch do not contain a
usable phone so far.

## What the phone has

- Lock screen and home screen (two pages: swipe, scroll or use the arrow keys), six accent colours
- Nine wallpapers drawn by code. Six stand still; three are moving 3D scenes (Warp, Neon, Tunnel)
  that you can switch on in Settings. A new phone starts with a still one.
- DynaBook: a feed where players post text and photos taken with the phone camera, like and comment,
  add each other as friends and chat; posts are kept by the server
- Messages and Contacts: write to other players; history is kept by the server
- GPS: coordinates, compass, saved waypoints with distance and direction, share a location in a message
- Notes, Calculator, Clock (world time, timer, stopwatch), Weather
- Camera and Photos: a live viewfinder, photos, selfies, and videos of up to 20 seconds
  (10 pictures a second, 54 x 30 pixels, kept in the `videos` folder of the phone's data);
  Photos plays them back
- DynaAPP Store: get more apps, which then appear on the second home page, and remove them again.
  Everything in it is free and ships with the mod; "downloading" is a short wait.
  - Mob Checker: a radar of the creatures around you and a monster alarm that also warns with the phone put away
  - Mob Tracker: pick a kind of creature and follow the arrow to the closest one
  - Light Meter: whether monsters can spawn where you stand
  - Torch: turns the screen into a lamp
  - Danger Dash (three-lane endless run), Snake, Ore Merge (slide ores together up to netherite)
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

Checks of the logic (messages, DynaBook, calculator, text editing, saving, the games, screen time,
wallpapers, the store and its apps, the world, filming and playing videos, the picture sent to the browser):

    java -cp preview/out/classes com.dynacrown.pocketphone.preview.SelfTest

With the preview running, this runs the page's own script outside a browser and checks that it
shows what was drawn, that keys reach the games and how many frames arrive (needs Node 22):

    node preview/test/page-test.mjs http://localhost:8080 ws      # or "poll" for the fallback
    node preview/test/world-test.mjs                              # the world behind the phone; needs no server

The phone is shown held up in a pretend world that the pretend player walks through: blocky hills,
water, trees, clouds, day and night, rain, the Nether and the End. The page draws that world itself,
in the browser, from a few numbers it is sent five times a second (place, direction, clock, weather),
so the moving world puts no pictures on the line. The phone's camera films the same world:
`World.java` and the script in `page.html` are two copies of the same code, and the page test checks
that they produce the same picture.

The world never gets in the phone's way. It is drawn on its own thread (a worker), at most 30 times a
second, and it measures itself: a picture that takes longer than 6 ms makes the next ones coarser,
spare time makes them finer again. Where a browser has no such worker the page draws it itself under
the same budget. The **World** button under “Sound and speed” switches between auto, low and off, and the
line below it shows what is going on: the delay to the preview, the phone pictures per second, and
what the world costs. A long delay there means the network, not the phone.

A browser or a line that cannot take 60 pictures a second gets fewer, newer ones: the preview
watches how long each picture takes to be shown and slows down for that browser as soon as they
start to pile up.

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
- `art/dynabook-icon.png`, `art/dynastore-icon.png`: the DynaBook and DynaAPP Store icons; after
  changing one run the preview tool `MakeIcon`

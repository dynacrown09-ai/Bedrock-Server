# Pocket Phone

A phone you can carry in Minecraft: Java Edition (Fabric). Original code and artwork, MIT licence.

**by Dynacrown👑**

**Download:** [the latest jars](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/pocket-phone),
one for each supported version of the game. See [In the game](#in-the-game).

**Phone and laptop in one jar:** [Dyna's Device Mod](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynas-device-mod)
carries the Pocket Phone and the [Dyna Laptop](laptop/README.md) together. One file in the `mods`
folder instead of two; see [Dyna's Device Mod](#dynas-device-mod).

![The phone in the preview world](docs/world.png)

![Every screen of the phone](docs/preview.png)

## In the game

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for your version of the game
   (26.1.2, 26.3, 26.4 or 26.4.1) and put [Fabric API](https://modrinth.com/mod/fabric-api) into the
   `mods` folder.
2. Put the Pocket Phone jar for the same version of the game next to it. Take the jar whose name
   ends in your version, for example `pocketphone-0.11.0+mc26.4.1.jar`.
3. Enter a world. The phone is put into your inventory at once, and a line in the chat says so.
   **Hold it and right click** to take it out; the key **K** does the same from anywhere (it can be
   changed in the game's controls under Miscellaneous).
4. The first time, the phone asks for a Dyna Cloud password: make one up, type it twice.

Inside the phone, click, drag and scroll as on a real one. Escape goes back a page, and puts the
phone away from its first page; a click beside the phone puts it away at once. The game goes on
behind the phone.

- The phone comes back when you respawn. If you lose it, type `/phone`.
- On a server, the server needs the mod too: it carries messages, calls, DynaBook, DynaTok,
  streams and Bluetooth between the players, and it keeps the locks. Without it the phone still
  opens, with the apps that need nobody else.
- The phone's files (photos, videos, music, recordings, notes, settings) are kept in
  `.minecraft/pocketphone`; what the server keeps is in the world's folder under `pocketphone`.

GitHub starts the real game for every change, enters a world, right clicks with the phone, unlocks
it, sets it up, opens Settings and the Camera and takes a photo (`src/gametest`). That is how the
item, the right click, the clicks and the keys are checked, on each of the four versions. Since
0.4.0 it also locks a chest and a door, tries to open and to break them, puts a hopper under the
chest, opens both from the phone, plays an .ogg file and starts a stream. Since 0.4.1 it goes at
the locked chest and door the way mobs, redstone, TNT, a piston, a hopper on top and a hopper
minecart do. Since 0.6.0 it pretends a video call, looks for it in the corner with the phone put
away, and presses S for full screen and back, in the call and in a game. Since 0.7.0 it pretends
a call that rings while the phone is put away, walks, answers with Y, mutes with M, ends with U
and presses J for the recorder. The computer it runs on has no microphone, no loudspeaker and no
second player: what is said and heard in a call, and a recording itself, are tried outside the
game (`preview/`), not in it. Since 0.8.0 it films a video for more than twenty seconds as the
owner of its world, mutes and unmutes with M and with the button while it films, and posts the
video to DynaTok through the real server. Without a microphone the camera says "No microphone"
and films on: the voice inside a video is tried outside the game too.

**0.10.0** opens a door for the [Dyna Laptop](#dyna-laptop) mod, for those who have both:

- The laptop's Cloud app asks the phone's server whether a password is the one of your Dyna
  Cloud account. Nothing else of the account leaves the phone's server, and a wrong password
  typed on a laptop counts with the wrong ones typed on the phone.
- **Dyna Drive**, a new app: the notes and pictures of your laptop. It is on the home screen only
  on a server that has the laptop mod, and shows files only after you signed in to Dyna Cloud on a
  laptop. A note can be changed and a new one written; it is on the laptop at once.
- `dynatok.com` in the laptop's browser shows this phone, open on DynaTok.

**0.11.0** makes the laptop's pages what they should be:

- `dynatok.com` on the laptop shows **DynaTok alone**: not the phone around it. No frame, no
  clock, no home bar, no banner of a message over it, and no way from the page to the rest of
  the phone. It is still your account: what you watch, like and post there is on your phone.
- `photos.dyna` on the laptop shows **your photos and videos**, once the laptop is signed in to
  Dyna Cloud: a list on the left, the one you choose large on the right. A video plays there,
  with its sound. They are the files of the phone's Photos app, on your own computer; nothing is
  copied to the server, so they take no room there and nobody else can get at them.
- Settings, About: the version shown is the version of the mod again (it had stayed at 0.4.0).

Without the laptop mod nothing of the phone changes. The door is for Fabric; on a Paper server
(through Dyna's Core) there are no laptops, since a Paper server cannot have a mod's blocks.

**0.9.0** makes the phone work on a **Paper server** (a server that runs plugins, not mods),
through the plugin **Dyna's Core**; see [Dyna's Core](#dynas-core) below.

- The same jar goes two ways now: into the `mods` folder of a player's game (and of a Fabric
  server), and into the folder `dynacore/dyna_mod` of a Paper server that has the plugin.
- On a Paper server the phone in the inventory is a piece of paper that is told to look like the
  phone, because a Paper server cannot have an item of a mod. The mod opens the phone on a right
  click with it, as with the real one; **K** and `/phone` work as always.
- GitHub tries this on a real Paper server (26.1.2 and 26.3) with the real game on every push: the
  game joins, gets its phone, makes a Dyna Cloud account, lights the torch, pays emeralds into the
  bank and takes them out, films a video and sends it to DynaTok, and downloads the textures the
  server offers. **Not tried on a Paper server:** DynaLock at a real chest or door, the Shop, and
  anything that takes two players (calls, Bluetooth, voice): those are built and compile, and are
  tried on a Fabric server and in the preview only.
- For a player's game nothing else changes, and a Fabric server works as before. Phones and
  server still need the same version.

**0.8.0** puts **your voice into your videos**, and gives **admins a minute**.

- **A video has sound now.** In the Camera's VIDEO mode a round microphone button sits at the top
  right, and the line under it says "With sound". Press the red button and talk: your microphone
  is recorded with the pictures.
- **Mute and unmute while you film.** Click the microphone button, or press **M**, as often as
  you like: before you start or in the middle of a video. Muted, the microphone is switched off
  (not just turned down) and that part of the video is silent; unmuted, your voice is back. A
  video that was muted from the first picture to the last is saved without sound, as videos
  were before.
- **Playing it back.** Photos and DynaTok play the sound with the pictures. In Photos a
  loudspeaker button at the top right, or **M**, silences a video and brings the sound back.
  Videos you post to DynaTok or send by Bluetooth keep their sound.
- **Admins film a minute.** An admin is an operator of the server (`/op`), or the owner of a
  single player world. Their Camera says "Up to 1:00, with sound" and films 60 seconds; everyone
  else keeps 20. The server checks it too: it takes a video of more than 20 seconds only from an
  admin and tells anybody else "Only admins can post more than 20 seconds". Somebody who is made
  an operator, or stops being one, gets the new length within a second, without joining again.
- A minute has the same room for its pictures as 20 seconds had (22.4 MB at the very most), so
  where a lot moves, a long video is filmed a little rougher. Most videos are far smaller.
- One microphone: a call that comes in while you film ends the video and keeps what was filmed,
  and the Camera does not use the microphone while the Voice Recorder records or a stream is
  live. With no microphone on the computer the Camera says "No microphone" and films without
  sound.
- Server and phones need 0.8.0 together: a server with an older version does not take a video
  with sound, and an older phone does not play one.
- **Not tried:** a real microphone and a real loudspeaker. The computer that tests the mod in the
  game has neither, so there the Camera says "No microphone". That the voice gets into the video,
  that the muted part is silent and that it plays back in step is tried outside the game
  (`preview/`) with a pretended microphone. An operator on a real multiplayer server was not
  tried either: the test's player is the owner of a single player world.

**0.7.0** is for **walking and talking**, and adds **Minecraft 26.3**.

- **A call reaches you while you walk.** With the phone put away, a call that comes in shows in
  the top left corner of the game: who it is, and two keys. **Y answers, U declines.** The phone
  stays in the pocket and you keep walking, digging and building.
- **The call goes on in the corner**: the name, the time, a bar that moves when the other player
  speaks, and the keys **M** (your microphone off and on) and **U** (end the call). A video call
  shows the other side's picture there as before, S still brings it up full screen, and M and U
  work there too. A call you started in the phone goes on the same way when you put the phone
  away.
- **J starts the Voice Recorder from anywhere** and J again stops and keeps the recording. While
  it runs, the corner shows a red light, the time and how loud the microphone hears you. A
  recording started in the Voice Recorder app goes on when you put the phone away, too. The
  recordings are in the Voice Recorder as before.
- A recording cannot run during a call, and a call that comes in stops the recording and keeps
  what was recorded: both use the one microphone. The phone says so over the game.
- On the call's own screen, with the phone out, Y, M and U do the same.
- All four keys are letters the game does not use as it comes, and each can be changed in the
  game's controls under Miscellaneous. They only count while no screen is open, so typing a Y in
  the chat answers nothing.
- **Minecraft 26.3** has its own jar now, `pocketphone-0.7.0+mc26.3.jar`, built and tried in the
  real game like the others.

**0.6.0** gives the **S** key a job in the phone: full screen.

- **A video call goes on while you walk.** Put the phone away during a video call (Escape, or a
  click beside it) and the call stays on: the other player's picture sits small in the top left
  corner of the game with their name, the time, and "Press S for full screen". You hear each other
  as before. The other player sees what you see meanwhile, because the front camera only works
  with the phone in your hand.
- **S brings the call up full screen** from there, and **S again puts it back** in the corner.
  While a video call is in the pocket S does that instead of walking backwards; with no video
  call S walks backwards as always.
- **With the phone out, S makes a video call or a game full screen and small again.** The little
  button with four corners under your own picture does the same for the mouse. The words "Press
  S for full screen" show for five seconds when a video call begins and when a game opens.
- **What full screen is:** the phone is upright, so its display is made as high as the window and
  the frame is left out; the rest of the window goes dark, in a call with the other side's
  picture spread over it, dimmed. That is about 7% larger in a window 480 pixels high and about
  20% larger at 1080p. The picture is not turned on its side.
- **In games S no longer steers.** Munch, Snake, Ore Merge and Block Drop used S for "down"; use
  the down arrow there. W, A and D still steer.
- The key can be changed in the game's controls under Miscellaneous ("Pocket Phone: full
  screen"); the phone then names the new key instead of S. The game shows it in red beside "Walk
  Backwards" because both are S; both work.
- This needs the mod only on your side. A voice call has no picture and stays as it was.

**0.5.0** makes the phone's pictures finer. Server and players need the same version for calls,
streams and DynaTok; the rest works as before.

| | 0.4 | 0.5.0 |
|---|---|---|
| Video call, stream | 126 x 224 | 252 x 448 |
| Video from the Camera | 126 x 224 | 252 x 448 |
| Photo | at most 405 x 720 | the height of the game's window, up to 1215 x 2160 |
| Viewfinder for photos, a photo in Photos | 126 x 224 | up to 504 x 896 |
| Photo in a DynaBook post | 54 x 30, 16 shades a colour | 216 x 120, full colour |

- Moving pictures travel and are kept as JPEG now. That is what pays for four times the pixels: a
  call's picture of 252 x 448 takes about 8 to 14 kB, where the plain pixels would take 340 kB.
  The phone squeezes harder when the line is slow and less when it is fast.
- A large picture goes to the graphics card whole, as one texture, instead of thousands of small
  coloured rectangles. So the phone shows as many of a picture's pixels as your monitor has for
  it: on a 1080p monitor the phone is drawn four times its count, and a photo shows 504 x 896 of
  its pixels.
- Videos and photos from before still open. A video filmed with 0.5.0 does not play on a phone
  with 0.4, and such a phone shows a 0.5.0 post without its photo.
- Checked: the test in the real game (every version) films a video and reads it back as
  252 x 448, and sees the camera's picture drawn as a texture. That game runs in a window of
  854 x 480 without a graphics card, so it says nothing about how it looks or how fast it is on a
  real one at 1080p. With the viewfinder open in PHOTO mode the phone reads the game's whole
  picture 20 times a second; if that costs you frames, tell me and I make it coarser.

**0.4.1** makes DynaLock hold against everything that is not a player's hand. In 0.4.0 a villager
could open a locked door for a moment and walk through, a zombie could beat it down, TNT and
pistons took a locked block away, and with a mod that speeds hoppers up a hopper could still empty
a locked chest. Now a locked block stays, and a locked door stays shut: see
[what a lock holds against](#what-a-lock-holds-against). Only the server needs the new file (in a
single player world that is your own game).

**0.4.0** brings four apps, on the home screen of every phone. Server and players need the same
version. See [Music, Voice Recorder, DynaStream and DynaLock](#music-voice-recorder-dynastream-and-dynalock).

- **Music.** Plays your own `.ogg` and `.wav` files from `.minecraft/pocketphone/music`. Only you
  hear it, also with the phone put away.
- **Voice Recorder.** Records your microphone into `.wav` files, plays them, renames and deletes
  them.
- **DynaStream.** "Go live" shows your camera, your voice and your music to every player who opens
  the stream; they can write to you and send hearts.
- **DynaLock.** Crouch and right click a door or a chest with the phone in your hand: it is locked.
  Nobody opens it then, you neither, until you open it from the app, for some seconds, for
  everybody or for one player.

**0.3.0** brings four things. Server and players need the same version.

- **A camera that looks.** The viewfinder, videos and video calls show the world as it is this
  moment and move with you; before, they showed one still picture from when the phone was taken
  out. A photo is taken without the phone going away.
- **Full screen.** The camera, a video, a photo and DynaTok fill the whole screen of the phone,
  with the arrow back in the top left corner and the round button at the bottom. Videos and photos
  are upright now, 126 x 224; older ones still play, in their own shape.
- **A torch that lights the world.** Switch it on, put the phone away and walk: the blocks around
  you are lit, under water too, until you switch it off.
- **DynaBank and the Shop.** An account for emeralds ("dollars") and gold nuggets ("coins"): pay
  in, take out, send to another player. In the Shop, put things from your inventory up for sale
  at your price and buy what others offer.

**0.2.2** mends typing on Minecraft 26.4 and 26.4.1, where no letter reached the phone's text
boxes: since 26.4 the game hands out typed text only while it is asked to, and the phone did not
ask. It asks now for as long as it is shown, and should the text still not come, it makes the
letters from the keys themselves.

**0.2.1** mends 0.2.0 on Minecraft 26.4 and 26.4.1, where the phone stayed on its lock screen: it
heard neither the click nor Escape, because those versions number their keys and mouse buttons
differently from 26.1. The phone's key is now **K**: O, the key before, became the game's own
Friends List in 26.4.

## What the phone has

- Lock screen and home screen (two pages: swipe, scroll or use the arrow keys), six accent colours
- Nine wallpapers drawn by code. Six stand still; three are moving 3D scenes (Warp, Neon, Tunnel)
  that you can switch on in Settings. A new phone starts with a still one.
- DynaBook: a feed where players post text and photos taken with the phone camera, like and comment,
  add each other as friends and chat; posts are kept by the server
- Dyna Cloud: a new phone asks its player to sign in with their in-game name and a password; after
  that the face of their skin is their picture in DynaBook, DynaTok, Messages and Phone
- Phone: ring another player, with or without video, and talk: the phone carries the voices itself,
  no voice mod is needed; the list of calls made, taken and missed
- Messages and Contacts: write to other players; history is kept by the server
- GPS: coordinates, compass, saved waypoints with distance and direction, share a location in a message
- Notes, Calculator, Clock (world time, timer, stopwatch), Weather
- Camera and Photos: full screen, a live viewfinder that shows what you look at right now, photos,
  selfies, and videos of up to 20 seconds, a minute for admins, with your voice unless you mute
  it (20 pictures a second, upright, 252 x 448 pixels, kept
  in the `videos` folder of the phone's data); Photos plays them back, full screen too. A photo
  is as high as the game's window (up to 2160 pixels), cut upright
- DynaBank and Shop: an account for emeralds and gold nuggets, paying other players, and a market
  where players sell things from their inventories (needs the mod on the server)
- Music: your own `.ogg` and `.wav` files, with shuffle, repeat and a volume of its own
- Voice Recorder: takes of up to ten minutes from your microphone, kept as `.wav` files
- DynaStream: go live with camera, voice and music, or watch a player who is live (needs the mod
  on the server)
- DynaLock: locks on doors, trapdoors, gates, chests and other containers, opened from the phone
  (needs the mod on the server)
- DynaAPP Store: get more apps, which then appear on the second home page, and remove them again.
  Everything in it is free and ships with the mod; "downloading" is a short wait.
- The list of 100 apps: the store's "100 apps" row opens the whole plan, in nine groups, with a
  filter for what is ready and what is coming. 38 of the 100 can be opened or got today; the other 62
  are listed as SOON, and each says what it waits for. See [The 100 apps](#the-100-apps) below.
- ChatGPT: **coming soon**. The store lists it, marked SOON, but it cannot be got or opened yet.
  The app and its small server in `backend/` are written and stay in the code; see
  [ChatGPT](#chatgpt) below for how it is switched on.
  - Mob Checker: a radar of the creatures around you and a monster alarm that also warns with the phone put away
  - Mob Tracker: pick a kind of creature and follow the arrow to the closest one
  - Light Meter: whether monsters can spawn where you stand
  - Torch: lights the world around you, also with the phone put away (needs the mod on the server)
  - Danger Dash (three-lane endless run), Snake, Ore Merge (slide ores together up to netherite)
- Two games, best scores kept on the phone:
  - Brick Breaker: hold Left/Right to move the paddle (or drag it), Space launches the ball
  - Munch, a maze chase: steer with the arrow keys (W, A, D and swipes work too), P pauses
- Screen Time: time on the phone today and over the last seven days, time per app, how often the
  phone was taken out, alerts received, and an optional daily limit that reminds you once
- Passcode (Settings, Security): four digits that the phone asks for every time it is taken out.
  Five wrong tries cost a wait of 30 seconds, every further one a minute. A locked phone shows who
  wrote, not what. See [Passcode and Bluetooth](#passcode-and-bluetooth) below.
- Bluetooth (Settings, Connections): finds phones within 10 blocks; paired phones send each other
  photos and videos and play four games: Three in a Row, Four in a Row, Sea Battle and Phone Pong.
- DynaTok (from the store): the videos players filmed with their phones, one after the other. Like,
  comment, save a video to the phone, post your own, and send a video as a link that opens it. See
  [DynaTok](#dynatok) below.
- Settings

## Trying the phone without Minecraft

The phone's screens do not depend on Minecraft, so they can run on their own with a pretend world.
You need a Java 25 JDK (https://adoptium.net) and Python 3.10 or newer.

    python preview/start.py   # compiles when needed and opens the phone in your browser

That works the same on Windows, macOS and Linux (`python3` there). Ctrl+C stops it. While ChatGPT is
"coming soon" the script does not start the ChatGPT server; with `CHATGPT_READY = True` in
`preview/start.py` it starts the server when `backend/.env` exists and points the phone at it.

The shell scripts do the same in pieces, on macOS and Linux:

    preview/build.sh          # compile
    preview/run.sh serve      # interactive preview at http://localhost:8080
    preview/run.sh shots      # write a picture of every screen, update docs/preview.png

For the newer apps the page has buttons of its own. Music plays three made-up tunes there (switch
"Sound" on); "Alex goes live / stops" gives DynaStream somebody to watch; and under "DynaLock: a
door and a chest" you crouch and right click, right click, or let Alex try, and a line below says
what the door and the chest are doing.

Checks of the logic (messages, DynaBook, calculator, text editing, saving, the games, screen time,
wallpapers, the store and its apps, the world, filming and playing videos, the ChatGPT app against a
stand-in server, the picture sent to the browser):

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

The preview draws the phone 60 times a second on the computer that runs it, at twice the phone's own
pixels (308 x 504), so that photos, videos and call pictures show as fine as they are. It sends only
the pixels that changed, over a WebSocket (plain requests if that is not available), and a screen
that is all plain shapes and text travels at half the size and is enlarged by the page. Opened from another
computer, keys and picture still travel over the network; in the game the phone runs on the player's
own computer and there is no such delay.

The preview uses its own lettering that has the same sizes as Minecraft's font; in the game the text
is drawn with the game's font.

## Dyna Cloud

![Dyna Cloud](docs/cloud.png)

- **Signing in.** A phone that has not signed in on this server shows one page and nothing else:
  the player's in-game name (fixed, it is who the server says you are) and a password. The first
  time, the password is made up and typed twice; later the same one is asked for. It is a password
  for this server's phones only. Do not use the one of your Minecraft account.
- **What it is for.** The account belongs to the player, so the same password signs in from any
  computer, and nobody else's phone is yours. Until a phone has signed in, the server answers none
  of its other packets: no messages, no DynaBook, no DynaTok, no calls.
- **Once is enough.** After signing in the phone keeps a key, not the password, and signs in by
  itself the next time. Settings, Account, Dyna Cloud signs out; that ends the remembered sign-in
  on every computer of that player.
- **Rules.** 6 to 32 characters, not the player's name, at least three different characters. Five wrong
  tries in a row mean a wait of 30 seconds, every further one a minute.
- **What the server keeps** (`core/CloudBook.java`, file `dynacloud.json`): for each player a salt
  and a slow hash of the password (PBKDF2, HMAC-SHA256), hashes of up to three keys, and the face.
  Never the password or a key itself.
- **Faces.** The phone sends the 8 by 8 pixels of the face of the player's skin; the others get
  it and show it wherever that player appears. Until a face is known, the letter in a circle shows
  as before. In the preview, your skin is the crown and Alex, Steve and Mina_Builds have theirs.
- **No server, or a server without the mod:** the page says "No signal" and "Go on without it"
  opens the phone; everything that needs other players waits until there is one.
- A forgotten password has no reset yet. The server's owner can delete the player's entry from
  `dynacloud.json` while the server is stopped; the player then makes a new one.

## Phone and calls

![Calls](docs/calls.png)

- **The Phone app** is on every phone, in the dock. "People" lists the players; the handset rings
  one of them, the camera rings with video. "Recents" lists calls made, taken and missed (kept in
  `calls.json` with the phone's data); a tap rings back. Missed calls show as a number on the icon
  and as a notice.
- **A call** rings for 30 seconds. The player who is rung sees who it is, over whatever the phone
  was showing, also over the lock screen, and can accept or decline; with the phone put away it
  rings and a notice says who. During a call the phone shows only the call; putting the phone away
  keeps the call going.
- **Video.** Each phone films its player's view, 252 x 448 pixels, 20 times a second, and the
  other phone shows it over the whole screen, four pixels of the picture for each pixel the
  phone counts; your own picture sits small in the corner. Each picture is a JPEG, whole in
  itself, cut into at most four packets; one that loses a packet is left out and the next one
  shows. Buttons: microphone, camera on and off, front or back camera, hang up.
- **The server** (`core/CallBook.java`) is only the exchange: it rings, says when a call starts
  and ends, and passes the pictures and the sound on, at most 24 pictures and 40 pieces of sound a second
  from one phone. It keeps nothing, and
  the caller is always the player of the connection.
- **Sound** goes through the phone itself: it reads the computer's microphone and plays the
  other voice on the speakers, and no voice mod is needed. 16 000 samples a second, in pieces of
  40 milliseconds, each packed to a quarter of its size, which comes to about 8 kB a second while
  someone speaks; silence is not sent. The mute button stops the microphone, and the server
  passes nothing on from a muted phone or outside a call. Without a microphone the phone says
  "No microphone found" and the call is still heard. (`phone/Voice.java` packs the sound,
  `phone/PhoneAudio.java` is the microphone and the speaker; it uses what Java itself brings.)
  In the game this still needs the Minecraft side that is not written (see Status).
- In the preview, Alex and Steve pick up, Mina_Builds declines, and the buttons "A friend calls
  you", "A friend video-calls you" and "The friend hangs up" play the other side. The page is the
  phone's microphone and speaker: "Microphone: on" lets the phone hear you (the browser asks
  first), and the friend says back what it hears, so you can listen to how you arrive. "Speak a
  test sound" does the same without a microphone.

## Smoothness

- Screens slide and fade into place when they open, and come in from the side when you go back
  (190 ms; `Phone.motion`).
- The Camera's viewfinder and its videos run at 20 pictures a second, one for every tick of the
  game, twice what they did.
- In the game the phone is drawn anew with every picture the game draws: at 60 pictures a second
  the phone moves at 60, and faster if the game is faster.
- Lists glide: a turn of the wheel eases to its place instead of jumping there, and a list that is
  let go while it is being dragged coasts on and slows down (`Scroller`).
- Movement is measured in time, not in ticks of the game, so it is as fast and as even at any
  number of pictures a second.

## Passcode and Bluetooth

**Passcode.** Settings, Security, Passcode. Type four digits twice. From then on the phone asks for
them whenever it is taken out; with "Lock screen" switched off the number pad comes at once. Changing
the passcode or turning it off asks for the current one first.

- The phone file (`phone.json`) holds a random salt and a hash of the passcode, never the digits.
- Five wrong tries in a row cost 30 seconds, each further one 60. The count is saved, so restarting
  the game does not end the wait.
- There is no "forgot my passcode". The way back in is to delete the `"passcode"` entry from
  `phone.json` in the phone's data folder, which anyone with access to the computer can do.
- What it is and is not: it stops someone who picks up the phone in the game. It does not encrypt
  anything; notes, photos and videos lie readable in the phone's data folder, and four digits are
  only ten thousand possibilities.

**Bluetooth.** Settings, Connections, Bluetooth. With the switch on, the phone lists the phones
within 10 blocks. A tap asks the other phone to pair; its owner sees "wants to connect" with
Accept and No. Pairing is remembered (up to 12 phones) and can be undone with "Forget this phone".

- Files: from a paired phone's page, "Send a photo" or "Send a video". At most 21 MB, one file at a
  time. Only paired phones can send, and what arrives is kept only if it really reads as a picture
  or a video; anything else is thrown away. Received photos go to Photos, videos to its Videos tab.
- Games: "Play a game" lists four, and a tap invites the other phone. Who invites begins.
  Leaving the page leaves the game.
  - Three in a Row: noughts and crosses.
  - Four in a Row: seven columns, six rows. A tap on a column drops your disc; four in a line,
    in any direction, win.
  - Sea Battle: each phone hides a fleet of four ships (3, 2, 2 and 1 squares; ships never
    touch) in a sea of 6 by 6. You take turns shooting at a square of the other sea; the first
    to hit all eight squares wins. Each phone keeps its own fleet and only answers "hit" or
    "water", so the other phone never holds the places of your ships.
  - Phone Pong: a ball between two paddles, yours at the bottom. Move it with the pointer or with
    the arrow keys (A and D work too). Who misses the ball gives the other a point; seven points
    win. The phone the ball flies towards decides whether it was hit, so each player sees their
    own paddle without delay.

  ![Bluetooth games](docs/bluetooth-games.png)

- Walking out of reach ends a transfer or a game on both phones.
- The server passes the packets on and decides who is in reach (`core/LinkBook.java`), so a phone
  cannot claim to stand next to someone, and cannot pretend to be another phone. One phone may send
  80 Bluetooth packets a second.
- In the preview, Alex (4 blocks away) and Steve (9 blocks) are scripted: they accept pairing, take
  files, and play their moves; Alex sends a photo a few seconds after pairing. Mina stands too far.
  In the game this needs the Minecraft side that is not written yet (see Status): the server must
  tell `PhoneServer` who is near whom, and the client must list the phones nearby.

## DynaTok

A place for the videos players film with the phone's Camera. It is in the DynaAPP Store, under
Social, and is not one of the 100 planned apps.

![DynaTok: a video, its comments, sending the link, the link in a chat](docs/dynatok.png)

- **Watching.** One video fills the page: who posted it, how long ago, the text, likes, comments
  and views. Down, the wheel, a swipe up or the arrow at the bottom shows the next one; Space or a
  tap on the picture pauses. Videos repeat. The phone fetches the video on screen and the one after
  it, in parts of 45 KB, and keeps six in memory.
- **Like, comment, save.** The heart likes and unlikes. The bubble opens the comments (50 a video,
  160 characters each). "Save" puts the video among the phone's own videos in Photos, where it
  plays like one you filmed.
- **Posting.** "+" lists the videos on the phone; choose one, write up to 80 characters, press
  Post. The video goes up in the background, a chunk a tick, and the others on the server see it at
  once. The bin in the header deletes your own video after asking.
- **Links.** "Send" shows the link (`dynatok://v/<number>`), copies it, or sends it to a contact as
  a message. In a chat, a message that is only a link shows as a card, "DynaTok video / Tap to
  watch"; a link inside a sentence makes the whole bubble tappable. The tap opens DynaTok at that
  video. Without the app, the tap leads to its page in the store. A link to a deleted video says
  "This video is gone".
- **Notices.** The author hears when someone likes or comments, and a tap on the notice opens the
  video.
- **The server** (`core/ClipBook.java`) keeps the 60 newest videos, at most 10 for one player and
  23 MB each and 160 MB together, in `dynatok.json` and one file per video. It takes only what is
  a video in the Camera's format (upright JPEG pictures of 252 x 448, or the plain ones of before at 126 x 224 or 216 x 120, at most 400 of them at 20 a second, 1200 from an admin, and after them nothing or
  the video's sound, which may not be longer than the pictures; the smaller and slower videos of earlier versions too), counts each
  player once as a viewer and never the author, lets only the author delete, and limits how often
  a phone may post (every 10 seconds), write and read. The phone checks what the server sends the
  same way before it shows or saves anything.
- "Videos" are what the phone's Camera films: the view of the world, 252 x 448 pixels, 20 pictures
  a second (one for every tick of the game), up to 20 seconds (a minute for admins), with the
  sound of your microphone unless you mute it. The game shows all
  of a video's pixels where it draws the phone at twice its count or more, which is any window
  from about 520 pixels high. Videos filmed before, at 126 x 224, 216 x 120, 108 x 60, 54 x 30 or
  at 10 pictures a second, still play. It is not a recording of the full game screen.
- In the preview, Steve, Mina and Alex have four videos up, filmed in the pretend world. They
  watch, like and comment on what you post, and "A friend sends a video link" makes Steve send
  one. In the game this needs the Minecraft side that is not written yet (see Status).

## Music, Voice Recorder, DynaStream and DynaLock

![Music, the Voice Recorder, DynaStream and DynaLock](docs/media.png)

**Music** plays files of your own; the mod brings no songs.

- Put `.ogg` (Ogg Vorbis) or `.wav` files into `.minecraft/pocketphone/music`. The folder button in
  the app's header opens that folder, the round arrow reads it again. A file named
  `Artist - Title.ogg` is shown with both.
- Play, pause, next, previous (after three seconds it starts the song again), a bar to jump within
  the song, shuffle (every song once before one repeats), repeat all or one, and a volume of its
  own. The music goes on with the phone put away, and a bar at the bottom of the list shows what
  plays.
- Only you hear it. When you are live, your viewers hear it too.
- A song may be up to a quarter of an hour long; it is read whole into memory before it plays. MP3
  files are not played: the game brings no reader for them. Convert them to .ogg.

**Voice Recorder** records the microphone of your computer.

- The red button starts and stops. A take is at most ten minutes long and is kept as a `.wav` file
  (16 000 samples a second, one channel) in `.minecraft/pocketphone/recordings`, named
  "Recording 1", "Recording 2" and so on. Tap a take to hear it; the pencil renames it, the bin
  deletes it.
- A call takes the microphone: the recording stops and is kept. It does not record while you are
  live, and it says "No microphone found" where the computer has none.
- It records your voice, not the sounds of the game.

**DynaStream** is a live broadcast inside the server.

- Type what you are up to and press **Go live**. Everybody who has the app open sees you in the
  list, and the others get a notice. They see what your phone's camera sees, ten pictures a
  second, and hear your microphone and your music. The stream goes on with the phone put away.
- The bar at the bottom mutes the microphone, turns the camera round to yourself, and ends the
  stream. You see how many watch, what they write, and their hearts.
- Watching: tap a player in the list. You can write (80 characters) and send hearts.
- A server carries at most 6 streams at a time and 24 viewers for each. Nothing is sent while
  nobody watches. A stream is not recorded anywhere.
- Not during a call, and not while the recorder runs.

**DynaLock** locks doors, trapdoors, fence gates, chests, barrels, shulker boxes, furnaces, hoppers
and the other blocks that hold things.

![DynaLock in the real game: a locked chest, a door opened from the phone, the lock's page](docs/dynalock-game.png)

- **Locking:** hold the phone, crouch, and right click the block. "Locked" appears above the
  hotbar. A door is shut by the lock.
- **Locked means locked for everybody, its owner too.** A right click does nothing but say
  "Locked by <name>"; the owner then gets a notice that somebody tried. Nobody can break a locked
  block, and nothing else can either: see [what a lock holds against](#what-a-lock-holds-against).
- **Opening:** in DynaLock, tap the lock, choose for how long (10 seconds to an hour) and for whom:
  everyone, only you, or one player who is on the server. With "everyone" a door swings open by
  itself. When the time is up the door swings shut, a chest closes in the face of whoever looks
  into it, and the lock holds again. "Lock now" ends it early.
- Crouch and right click on a lock of your own takes the phone out at that lock's page. The pencil
  gives a lock a name of your own; "Take the lock off" removes it.
- Each player can have 40 locks. They are kept by the server in the world's folder
  (`pocketphone/locks.json`) and hold while you are away.
- A double chest is locked as one. Players in creative mode cannot break a locked block either.
  An operator can still remove a locked block by command (`/setblock`, `/fill`); the lock then
  goes with it and its owner is told.

### What a lock holds against

Since 0.4.1 the lock sits where the game changes a block, whoever asks for the change:

| What tries | What happens |
|---|---|
| A villager, a piglin or any mob that opens doors | The locked door, trapdoor or gate does not move, not even for a moment |
| A button, lever, pressure plate, redstone | The same: it clicks and stays shut |
| A zombie beating a door down, a wither, an ender dragon, a ravager | The block stays and drops nothing |
| TNT, a creeper, a bed in the Nether, any explosion | The locked block is left standing with what is in it; the blocks around it go as usual |
| A piston, sticky or not | It does not move at all when a locked block is among what it would push, pull or break |
| Digging away the block under a locked door, fire, lava | The door stays, hanging where it was |
| A hopper under, beside or on top; a hopper minecart under | Nothing goes into or comes out of a locked chest, furnace, barrel, shulker box, hopper |
| A dropper or crafter pointing at it; a copper golem; pipes of other mods that use Fabric's storage | The same |

A door opened from the phone for one player is moved by that player only; opened for everyone it
stands open until its time is up.

When the server starts, the log says `DynaLock: all guards are in place`. Should another mod or a
later version of the game keep one of them out, it says instead which guard is missing and what a
locked block is then not safe from, rather than a lock quietly holding less than it promises.

Not stopped: an operator's commands, and a player who has the server's files.

What was tried, and where: the real game is started by GitHub on each of the four versions, and
there a chest and a door were locked with the gesture, tried, opened from the phone and shut again
by the clock; breaking was refused; a hopper under the locked chest got nothing; the locked chest
and door were then gone at the way a villager, redstone, a zombie, a wither, TNT, a piston, a hopper
on top and a hopper minecart do it, and stood, while the same TNT blew the door away once its lock
was off (no real zombie or villager was brought: the test makes the very calls they make; a copper
golem and a mod that speeds hoppers up were not tried); an .ogg sound of
the game was read by Music; a stream was started and ended. That computer has neither loudspeaker
nor microphone and only one player. So **hearing** music and recordings, **recording**, and a
stream **watched by a second player** were tried only in the preview, where the same phone code
runs against a pretend sound card and scripted players.

## The 100 apps

The plan is in `Catalog.PLAN` (`src/client/java/.../phone/apps/Catalog.java`), one entry per app.
An entry is either ready, and then it opens a real screen, or it names what it waits for. Nothing
in the list pretends: a planned app has no Get button and shows no made-up data.

Ready, already on every phone (22): Settings, App Store, Clock, Calculator, Notes, Compass (in GPS),
Contacts, Messages, Voice Call (as Phone), Chirp (as DynaBook), Waypoints (in GPS), Weather, Camera, Gallery (as Photos),
Video Recorder (in Camera), Themes & Wallpapers (in Settings), Bank (as DynaBank), Marketplace (as
Shop), Music Player (as Music), Voice Recorder, Live Stream (as DynaStream), Smart Home (as
DynaLock). Where one of these does less than the plan says, its page in the list says what is there
now.

Ready, in the store (16): Flashlight (Torch), Radar (Mob Checker), Pet Tracker (Mob Tracker), Block
Snake (Snake), 2048 (Ore Merge), and written for this list:

| App | What it does |
| --- | --- |
| Block Drop | Falling shapes of four blocks; full rows vanish; faster every 10 rows |
| TNT Sweeper | 9 x 11 blocks, 15 TNT, the first dig is always safe; counts wins and best time |
| Elytra Glide | Flap through gaps between basalt pillars |
| Dice & Coin | One to six dice with 4, 6, 8, 10, 12 or 20 sides, and a coin |
| Depth Gauge | Your height and, for each ore, its best level and how far up or down that is |
| Chunk Grid | The chunk you stand in, the way to its edges and, with the world seed typed in, the slime chunks |
| Converter | Items to stacks, shulker boxes and double chests; Overworld to Nether coordinates and back |
| XP Calculator | Experience points, bottles and monsters between two levels |
| Brewing Guide | 19 potions: ingredients, steps and how long each lasts |
| Farm Timers | Up to six countdowns that ring with the phone put away |
| Death Log | Where and when you died, how long the items lie, and a button that saves the spot to GPS |
| Pixel Paint | Four 16 x 16 pictures in the 16 dye colours |

Waiting (62), by what they wait for:

- A server that runs the mod (25): everything players share, such as Mail, Polls, Auction House,
  Server Stats, the Admin Panel.
- The link to the game (18): what must be read from Minecraft itself, such as Ore Sonar, Biome
  Finder, Recipe Book, Gear Health, Status Effects, Ender Peek.
- New blocks and items (13): the other Smart Base apps, QR Scanner, Vending.
- Nothing but work (6): File Manager, Translate, Enchantment Planner, Bestiary, Slime Pet, Trivia.

Limits of the new apps: the Death Log records where and when, not the cause; Pixel Paint has no
32 x 32 canvas and cannot print to maps; Chunk Grid does not show light levels; Block Drop keeps
your own best score, not a shared leaderboard. The numbers in the Depth Gauge, Brewing Guide and XP
Calculator were written from memory of the game's rules and checked for consistency, not against a
running game.

## ChatGPT

**Coming soon: held back for now.** The store shows ChatGPT with the word SOON; it has no Get
button, cannot be opened, and is kept off the home screen even on a phone that got it earlier.
Nothing was removed: the app, its checks and the server are all still here, and everything below
describes how it works once it is released. To release it, take `CHATGPT` out of the set `SOON` in
`src/client/java/.../phone/apps/Catalog.java` and set `CHATGPT_READY = True` in `preview/start.py`.

![ChatGPT on the phone](docs/chatgpt.png)

*The pictures are made without a network, so the answer bubble holds sample text and says so. In
use, every answer comes from OpenAI; the app has no canned replies.*

The ChatGPT app is in the DynaAPP Store: get it, open it from the second home page, type a question
and press Enter or the send button. It has several chats (the pencil starts a new one, the menu
lists, clears and deletes them), shows three dots while the answer is on its way, lets you copy an
answer, and says plainly what went wrong when no answer comes: nothing is ever made up in its
place. With "Share game info" on (menu), the dimension, biome, time, weather, health, hunger, height
and nearby monsters go along with each question, so "am I safe here?" gets a useful answer. Your
coordinates are not sent.

The phone does not talk to OpenAI itself and never sees an OpenAI key. It talks to a small server,
`backend/`, which holds the key, keeps the conversations, and passes each question to the OpenAI
Responses API together with the conversation so far. It can use a free service instead of
OpenAI: see [Without paying](#without-paying).

### Running the server

You need Python 3.10 or newer and an OpenAI API key (https://platform.openai.com/api-keys; answers
are billed to that account).

    cd backend
    python start.py        # the first run makes the settings file ".env" and stops
                           # put your key after OPENAI_API_KEY= in backend/.env, then:
    python start.py        # sets itself up (about a minute, once) and starts the server

(`python3` instead of `python` on macOS and Linux.) To check it, leave it running and in a second
window run `python ask.py How do I find diamonds?`: it asks the server the way the phone does and
prints the answer, or what is wrong. To try it on the phone itself, `python preview/start.py` (see
"Trying the phone without Minecraft") starts this server and the phone together.

On its first start the server prints an **access code** (also saved in `backend/data/access-code.txt`).
In the app, enter the server's address (`http://localhost:8000` when it runs on your own computer)
and that code. The phone remembers both.

The preview (below) runs the same app against the same server. Instead of typing, the address and
code can also be given to the game or the preview from outside: the environment variables
`POCKETPHONE_AI_URL` and `POCKETPHONE_AI_CODE`, or the Java properties `pocketphone.ai.url` and
`pocketphone.ai.code`.

Everything else is in `backend/.env`, explained line by line in `backend/.env.example`:

| Setting | What it does | Default |
|---|---|---|
| `OPENAI_API_KEY` | the key; only the server ever reads it | none |
| `OPENAI_MODEL` | which model answers | `gpt-5.4-mini` |
| `OPENAI_BASE_URL` | another service than OpenAI, see "Without paying" | OpenAI |
| `PHONE_ACCESS_TOKEN` | the access code(s) players type in; empty = made up on first start | empty |
| `HOST`, `PORT` | where the server listens | `127.0.0.1`, `8000` |
| `RATE_LIMIT_PER_MINUTE` | messages per player in a minute | 6 |
| `RATE_LIMIT_PER_DAY` | answered questions per player in 24 hours; kept across restarts | 10 |
| `OPENAI_TIMEOUT_SECONDS` | how long to wait for an answer | 60 |
| `PERSONAS_FILE` | a file with extra personalities | none |

### Without paying

OpenAI's API is billed per answer. The server can instead ask a service that is free and speaks
the same language; the app on the phone does not change. In `backend/.env`, put that service's
key, address and model in place of the OpenAI ones (`.env.example` has each block ready to
uncomment):

| Service | Key from | `OPENAI_BASE_URL` | `OPENAI_MODEL`, for example |
|---|---|---|---|
| Groq (fast, no card) | https://console.groq.com | `https://api.groq.com/openai/v1` | `openai/gpt-oss-120b` |
| Google Gemini (no card) | https://aistudio.google.com | `https://generativelanguage.googleapis.com/v1beta/openai/` | a Flash model, such as `gemini-3.8-flash` |
| Ollama (your own computer) | none: any word | `http://localhost:11434/v1` | what you fetched, such as `llama3.2` |

Things to know:

- These are real models giving real answers, but they are not ChatGPT, and the server tells the
  model so. Groq's `gpt-oss` models are OpenAI's open models, which is the closest.
- Free plans have limits, and they change. Groq's is counted for your whole account, so all players
  on your server share it; its console shows the current numbers under Limits. When the limit is
  reached the phone says so, with the time to wait. Set `RATE_LIMIT_PER_DAY` so that one player
  cannot use up everybody's share.
- On Gemini's free plan Google may use what is sent to improve its products.
- Ollama has no limits and nothing leaves your computer, but the speed is your computer's. A small
  model answers in a few seconds on a recent machine; allow more time with `OPENAI_TIMEOUT_SECONDS`.
- Model names come and go. If the phone says the model is not known, look up the current name on
  the service's site and change `OPENAI_MODEL`.

For friends on other computers, set `HOST=0.0.0.0` and give them your address. Over the internet,
put the server behind HTTPS (a reverse proxy such as Caddy does this): with plain `http://` the
access code travels unprotected. Ten wrong codes from one address lock that address for a while.

To test the server: `pip install -r requirements-dev.txt`, then `python -m pytest` in `backend/`.
The tests use a stand-in for OpenAI (`tests/fake_openai.py`); the server itself never does.

### Prepared, not built yet

The server and the app were laid out so these can be added without rebuilding what is there:

- **Personalities:** the server already takes a `persona` with each question and reads more of them
  from `PERSONAS_FILE`; the app has no picker yet and always uses the default one.
- **Memory across chats:** the instructions sent to the model have a slot for remembered facts; nothing
  fills it yet.
- **Pictures and voice:** stored messages carry a kind, so a photo from the phone's camera or a
  spoken message can be added beside text. The phone records sound only during calls today.
- **Inventory:** the server accepts an `inventory` list in the game info; the phone does not read the
  inventory yet, because nothing in the phone does.

## Dyna's Core

A plugin for a **Paper** server, in the folder [`dynacore`](dynacore/README.md). A Paper server
runs plugins and no mods; Dyna's Core runs the server half of the mods there: Pocket Phone, and
the sign-in below.

1. Put `DynaCore-<version>.jar` from the page
   [Dyna's Core](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-core) into the
   server's `plugins` folder and start the server once. It makes the folder `dynacore`, with
   `dyna_mod` in it.
2. Put the Pocket Phone jar for the server's version into `dynacore/dyna_mod`. Within seconds,
   without a restart, the plugin makes the phone's folder (`dynacore/data/pocketphone`, with
   `dynatok` in it) and starts the phones' server.
3. Players put Pocket Phone into their own game, as above.

The plugin also puts the mods' textures together as a resource pack and offers it to players
whose game does not have a mod (port 8127), and it can pass a mod's video and audio packets from
one player to the others. All of it, the settings and how to make a mod for it:
[dynacore/README.md](dynacore/README.md).

## Dyna👑Realm sign-in

A second mod in this repository, in the folder [`login`](login/README.md): the sign-in of the
Dyna👑Realm server. Everybody who joins is asked for a password (a new player chooses one), and
can do nothing at all until it is right. It goes on the server only: players need no mod. It is
separate from Pocket Phone; either works without the other. On a Fabric server it goes into
`mods`; on a Paper server (from 1.1.0, with Dyna's Core 1.1.0) into `dynacore/dyna_mod`, beside
the phone. Its jars are on a download page of their own,
[Dyna Realm sign-in](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-realm-login).

![The sign-in screen](login/docs/1-new-player.jpg)

## Dyna Laptop

A third mod in this repository, in the folder [`laptop`](laptop/README.md): a laptop to put on a
table, with DynaOS on its screen: notes, a paint program, mail between the players, and a market
with more apps. Every player has a desk of their own, kept by the server. Since 0.2.0 there is a
**router** block: the laptops around it share a network with a name and a password, and on it a
game for two to four (Trails), a browser, a chat and a board to draw on together. Since 0.3.0
there are a **printer** (a note comes out as a book, a picture as a map), **switches** that a
laptop turns for your redstone, **speakers**, a **monitor**, laptops in the sixteen colours, a
**USB drive**, a password for your desk, and nine more apps, among them a bank for diamonds and
emeralds and a search through the chests around the router. Since 0.4.0 the router has
five games, the **Arcade**: Trails, Tank Battle, Ping Pong for four, Snakes and Painters, each
for two to four players, with bots for the empty seats. Since 0.5.0 the **news** of the
operators reaches everybody: a headline is in the chat of all who are on the server, whoever was
away reads it when they come back, and `/laptop news <headline>` publishes without a laptop.

It works without Pocket Phone. With Pocket Phone 0.10.0 or later beside it, the laptop signs in
to Dyna Cloud with the phone's password, the laptop's files are on the phone in the app **Dyna
Drive**, and `dynatok.com` in the laptop's browser shows DynaTok. With Pocket Phone 0.11.0,
`photos.dyna` shows the phone's photos and videos. It needs Fabric, on the server
and in every player's game. Its jars are on a download page of their own,
[Dyna Laptop](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dyna-laptop).

![The laptop](laptop/docs/game-block.png)

![The things around a router](laptop/docs/game-things.png)

## Dyna's Device Mod

The phone and the laptop in one jar, in the folder [`device`](device/README.md). The jar has no
code of its own: it carries the two finished mods inside it, and Fabric Loader takes them out when
the game starts. Put it into the `mods` folder **instead of** `pocketphone-…` and `dyna-laptop-…`,
on the server and in every player's game. A world made with the two separate jars goes on with it.

GitHub builds it after the phone and the laptop were used together in the real game, then starts a
real Minecraft server with only that one jar and looks whether both mods are there
(`device/smoke.sh`). Only then it goes on its
[download page](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynas-device-mod).

## DynaHost

A Windows program that runs Minecraft servers on your own PC: create one (Paper, Purpur, Fabric,
NeoForge, Vanilla or your own file), press Start, and give your friends the address it shows. With a
console, players, plugins and mods from Modrinth, Bedrock players by one switch, files, and backups.
It has nothing to do with the phone or the sign-in mod, and lives in its own folder:
see [dynahost/README.md](dynahost/README.md). Download: the release page
[dynahost](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/dynahost).

## Building the mod

GitHub Actions builds a jar for each supported Minecraft version (26.1.2, 26.3, 26.4, 26.4.1) on every
push, tries it in the real game, and puts the three jars on the
[download page](https://github.com/dynacrown09-ai/Bedrock-Server/releases/tag/pocket-phone).

On your own computer: `./gradlew build` (Java 25) makes `build/libs/pocketphone-<version>.jar`;
`./gradlew runClientGameTest` starts the game and tries the phone in it.
`./gradlew -p dynacore build` makes the plugin, `dynacore/build/libs/DynaCore-<version>.jar`.

## Layout

- `src/paper/java/.../paper`: the phones' side of a Paper server (`PaperSide`, `PaperPockets`,
  `PaperLocks`), run by Dyna's Core; `src/main/resources/dyna.mod.json` tells the plugin about it
- `dynacore/`: the plugin Dyna's Core, a Gradle project of its own
- `device/`: Dyna's Device Mod, the phone and the laptop put into one jar (`build.py`), and the
  start of a real server with that jar alone (`smoke.sh`)
- `src/main/java/.../core`: code shared by client and server (JSON, protocol, message and DynaBook stores,
  the Bluetooth relay, the DynaTok videos)
- `src/client/java/.../phone`: the phone and its apps, free of Minecraft classes
- `src/main/java/...` (`PocketPhone`, `PhoneItem`, `PhonePackets`, `ServerSide`): the item, the packets,
  and the server's side: who gets a phone, and the phone server of each world; `McLocks` and
  `mixin/` are DynaLock in the world (the right click, breaking, hoppers)
- `src/client/java/.../client`: the phone in the game: its screen, its drawing, and everything it asks of
  the game (`McHost`); `Mc` holds the few calls that differ between versions of the game
- `src/gametest`: the phone tried in the real game
- `preview/`: the stand-alone preview and checks
- `backend/`: the ChatGPT server (Python, FastAPI): `app/` the server, `tests/` its tests
- `art/dynabook-icon.png`, `art/dynastore-icon.png`, `art/chatgpt-icon.png`: the DynaBook, DynaAPP Store and ChatGPT icons; after
  changing one run the preview tool `MakeIcon`

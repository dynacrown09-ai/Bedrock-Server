package com.dynacrown.pocketphone.phone.apps;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.dynacrown.pocketphone.phone.App;

/**
 * What the DynaAPP Store offers. Every app here ships with the mod; "downloading" one puts it on
 * the home screen. To add an app, write its screen and add a line to {@link #ITEMS}.
 */
public final class Catalog {
	public static final String STORE_NAME = "DynaAPP Store";
	public static final String GAMES = "Games";
	public static final String TOOLS = "Tools";

	public static final String RADAR = "radar";
	public static final String TRACKER = "tracker";
	public static final String DASH = "dash";
	public static final String SNAKE = "snake";
	public static final String MERGE = "merge";
	public static final String TORCH = "torch";
	public static final String LIGHT = "light";
	public static final String CHATGPT = "chatgpt";
	public static final String SWEEPER = "sweeper";
	public static final String DROP = "drop";
	public static final String GLIDE = "glide";
	public static final String DICE = "dice";
	public static final String XP = "xp";
	public static final String DEPTH = "depth";
	public static final String BREW = "brew";
	public static final String CHUNK = "chunk";
	public static final String PAINT = "paint";
	public static final String DEATHS = "deaths";
	public static final String CONVERT = "convert";
	public static final String TIMERS = "timers";
	public static final String TOK = "tok";
	public static final String TOK_NAME = "DynaTok";
	public static final String SOCIAL = "Social";

	/**
	 * @param name     full name, as shown in the store and in Screen Time
	 * @param label    short name under the home screen icon
	 * @param sizeKb   size shown in the store; larger apps take a little longer to download
	 * @param controls how to play, for games; for other apps something worth knowing before use; or null
	 */
	public record Item(String id, String name, String label, String icon, int top, int bottom, String category, int sizeKb,
			String tagline, String about, String controls, Supplier<App> make) {
	}

	public static final List<Item> ITEMS = List.of(
		new Item(CHATGPT, "ChatGPT", "ChatGPT", "chatgpt", 0xFF21C7A0, 0xFF0B8466, TOOLS, 940,
			"Ask anything, without leaving the game.",
			"The real ChatGPT on your phone. Ask about crafting recipes, redstone, commands, mobs and building ideas, or anything else: homework, code, a story. It remembers the conversation, keeps your chats, and can take your surroundings into account.",
			"Needs a ChatGPT server: its owner gives you the address and an access code. Answers come from OpenAI.", GptApp::new),
		new Item(TOK, TOK_NAME, TOK_NAME, "tok", 0xFF2FD8D0, 0xFFE0387F, SOCIAL, 1200,
			"Short videos from everyone on the server.",
			"Watch the videos other players filmed with their phones, one after the other. Like them, comment, save them to your phone, and post your own. Send a video to a friend as a link: a tap on it opens the video.",
			"Down, scroll or swipe up: next video. Up: the one before. Space or a tap: pause. Videos are the ones your Camera films: up to 20 seconds.", TokApp::new),
		new Item(DASH, "Danger Dash", "Dash", "dash", 0xFFFF6B9A, 0xFFB81E5A, GAMES, 860,
			"Run, dodge and jump. How far can you get?",
			"An endless run down a three-lane road at dusk. Change lanes to get past the creepers, jump the lava and grab the emeralds. The further you get, the faster it goes. Three hearts, then it is over.",
			"A / D or Left / Right: change lane. Space or W: jump. P: pause. On a touch screen: tap a side or swipe.", DashApp::new),
		new Item(RADAR, "Mob Checker", "Mobs", "radar", 0xFF4BE08A, 0xFF138A4A, TOOLS, 420,
			"See what is creeping up on you.",
			"A radar of every creature around you: monsters in red, animals in green. It tells you how close the nearest danger is. The monster alarm warns you when one comes within 10 blocks, even while the phone is in your pocket.",
			null, RadarApp::new),
		new Item(TRACKER, "Mob Tracker", "Tracker", "tracker", 0xFFFFA24A, 0xFFD6541E, TOOLS, 380,
			"Pick a creature and follow the arrow.",
			"Lists the kinds of creatures within 64 blocks. Tap one and an arrow leads you to the closest, with the distance and whether it is above or below you. Good for finding the last sheep, or the creeper you can hear but not see.",
			null, TrackerApp::new),
		new Item(SNAKE, "Snake", "Snake", "snake", 0xFF9BE15D, 0xFF3E9A2A, GAMES, 240,
			"Eat apples, grow longer, don't bite yourself.",
			"The classic. Every apple makes the snake longer and a little faster. Hitting the wall or your own tail ends the run.",
			"The arrow keys steer. P: pause. S: full screen. On a touch screen: swipe.", SnakeApp::new),
		new Item(MERGE, "Ore Merge", "Merge", "merge", 0xFF5ED4F5, 0xFF1C7FB8, GAMES, 310,
			"Slide the ores together, all the way to netherite.",
			"Slide every ore on the board one way. Two of a kind fuse into the next: coal, copper, iron, gold, redstone, lapis, emerald, diamond, obsidian, netherite. No timer, just thinking.",
			"The arrow keys. S: full screen. On a touch screen: swipe.", MergeApp::new),
		new Item(LIGHT, "Light Meter", "Light", "light", 0xFF8C9BFF, 0xFF3A3FC8, TOOLS, 200,
			"Can monsters appear where you stand?",
			"Reads the light at your feet and tells you whether monsters can spawn there. Walk through your base with it and put a torch wherever it turns red.",
			null, LightApp::new),
		new Item(TORCH, "Torch", "Torch", "torch", 0xFFFFE08A, 0xFFE06A1E, TOOLS, 120,
			"Lights the world around you.",
			"A lamp that lights the blocks around you, like a lantern in your hand. Switch it on, put the phone away and walk: the light comes along, in caves and under water too. It stays on until you switch it off.",
			null, TorchApp::new),
		new Item(DROP, "Block Drop", "Drop", "drop", 0xFFB48CFF, 0xFF5A2FC8, GAMES, 330,
			"Falling shapes. Fill a row and it is gone.",
			"Shapes of four blocks fall into the well. Turn them and slide them so that they fill whole rows: a full row disappears and scores. Four rows at once score the most. Every ten rows it falls faster.",
			"A / D or Left / Right: slide. W or Up: turn. Down: one row down. Space: drop. P: pause. S: full screen. On a touch screen: the buttons below the well.", DropApp::new),
		new Item(SWEEPER, "TNT Sweeper", "Sweeper", "mine", 0xFFFF7A6B, 0xFFB8231E, GAMES, 260,
			"Dig up every block that hides no TNT.",
			"Fifteen TNT are hidden under 99 blocks. A number tells you how many TNT touch that block. Work out where they are, mark them with flags and dig up everything else. The first dig is always safe.",
			"Tap a block to dig. Turn Flag on (or press Space) and tap to mark TNT.", SweeperApp::new),
		new Item(GLIDE, "Elytra Glide", "Glide", "glide", 0xFFE0655A, 0xFF7A1F24, GAMES, 290,
			"Flap through the basalt pillars.",
			"You sink all the time; every flap lifts you. Slip through the gap in each pair of basalt pillars. One touch and the flight is over.",
			"Tap, Space, W or Up: flap. P: pause.", GlideApp::new),
		new Item(DICE, "Dice & Coin", "Dice", "dice", 0xFF35D6C2, 0xFF0E8F8A, GAMES, 90,
			"Roll up to six dice, or flip a coin.",
			"Dice with 4, 6, 8, 10, 12 or 20 sides, up to six at a time, with the total and your last rolls. And a coin, for when two of you want the same bed.",
			"Space or Enter rolls again.", DiceApp::new),
		new Item(DEPTH, "Depth Gauge", "Depth", "depth", 0xFF7C8AA5, 0xFF2D3648, TOOLS, 150,
			"How deep you are, and where each ore is.",
			"Shows the height you stand at and, for every ore, the level where it is most common and how far up or down that is from you. Ores that can be found at your height are lit. Knows the Overworld and the Nether.",
			"The levels are those of worlds made since the caves got deeper (1.18).", DepthApp::new),
		new Item(CHUNK, "Chunk Grid", "Chunks", "chunk", 0xFF6FD27A, 0xFF1F7A3A, TOOLS, 180,
			"Chunk borders, and where slimes spawn.",
			"A map of the chunks around you with your place inside your own, and how many blocks it is to each edge. Type in the world's seed and the slime chunks light up green.",
			"Slime chunks follow the rule of Java Edition. The seed is kept per world on your phone.", ChunkApp::new),
		new Item(CONVERT, "Converter", "Convert", "convert", 0xFF5B9DFF, 0xFF1F4FB8, TOOLS, 100,
			"Items to stacks and boxes; Overworld to Nether.",
			"Type a number of items and see it as stacks, shulker boxes and double chests. The Portal page turns the place you stand at into its twin in the other dimension, so that portals link up.",
			null, ConvertApp::new),
		new Item(XP, "XP Calculator", "XP", "xp", 0xFFB6F25A, 0xFF4E9A1E, TOOLS, 110,
			"How much experience to the level you want.",
			"Set your level and the level you want. You get the experience points in between, and what that means in bottles o' enchanting and in monsters.",
			"The phone cannot read your level yet, so you set it yourself.", XpApp::new),
		new Item(BREW, "Brewing Guide", "Brewing", "brew", 0xFFE879D9, 0xFF8A2A9A, TOOLS, 210,
			"Every potion and what goes into it.",
			"Nineteen potions: the ingredient, the steps from a water bottle, how long each lasts, and what redstone and glowstone do to it.",
			null, BrewApp::new),
		new Item(TIMERS, "Farm Timers", "Timers", "sprout", 0xFF8FD15A, 0xFF3E7A2A, TOOLS, 130,
			"Countdowns for breeding, growing and smelting.",
			"Start a timer for the things in the game that take a fixed time: animals ready to breed again, babies growing up, bees in the hive, a furnace working through a stack. Up to six at once; each rings when it is done, with the phone put away too.",
			"Timers count real minutes. Crops grow by chance, so there is no timer for them.", TimersApp::new),
		new Item(DEATHS, "Death Log", "Deaths", "skull", 0xFF8A93A6, 0xFF3A3F4B, TOOLS, 140,
			"Remembers where you died.",
			"When you die, the place, the dimension and the time are saved. The log shows how long your things are still safe on the ground and can put the spot into GPS as a waypoint.",
			"It only records deaths that happen while it is installed. It cannot see what killed you yet.", DeathApp::new),
		new Item(PAINT, "Pixel Paint", "Paint", "paint", 0xFFFFA65A, 0xFFE0477A, TOOLS, 230,
			"Draw 16 by 16 pictures in sixteen colours.",
			"A small canvas, the sixteen dye colours and an eraser. Tap or drag to paint. Four pictures are kept on your phone.",
			"Pictures cannot be put on maps or banners yet.", PaintApp::new)
	);

	// ------------------------------------------------------------------ the list of one hundred

	public static final String[] GROUPS = {
		"Core & System", "Communication", "Navigation & World", "Camera & Media", "Economy & Work",
		"Smart Base & Tech", "Survival & Crafting", "Games", "Admin & Roleplay",
	};
	/** First number of each group; the last entry is one past the end. */
	private static final int[] GROUP_FROM = {1, 11, 23, 35, 47, 59, 71, 83, 95, 101};
	public static final int[][] GROUP_COLORS = {
		{0xFF9AA3B2, 0xFF5B6475}, {0xFF5EE07A, 0xFF1FA84B}, {0xFF41C7F5, 0xFF1E7FD6}, {0xFFFF8FB0, 0xFFE0477A}, {0xFFFFD866, 0xFFF0A21E},
		{0xFFFF8B5A, 0xFFC8431E}, {0xFF8FD15A, 0xFF3E7A2A}, {0xFFB48CFF, 0xFF5A2FC8}, {0xFF35D6C2, 0xFF0E8F8A},
	};

	/** Why an app of the list is not on the phone yet. */
	public static final int READY = 0;
	public static final int NEEDS_GAME = 1;
	public static final int NEEDS_SERVER = 2;
	public static final int NEEDS_BLOCKS = 3;
	public static final int NEEDS_WORK = 4;

	public static String waitsFor(int why) {
		return switch (why) {
			case NEEDS_GAME -> "The phone inside Minecraft. Today it runs only in the preview, and this app needs things only the game can give it.";
			case NEEDS_SERVER -> "A server that runs the mod, so that the players' phones can reach each other. That part is not written yet.";
			case NEEDS_BLOCKS -> "Blocks that you place in the world and link to the phone. They come with the Minecraft part of the mod, which is not written yet.";
			case NEEDS_WORK -> "Nothing but work: it can run on the phone alone, and has not been written yet.";
			default -> "";
		};
	}

	/**
	 * One app of the list of a hundred.
	 *
	 * @param does  what it is meant to do
	 * @param open  for an app every phone has: how to open it; else null
	 * @param item  for an app of this store: its id; else null
	 * @param why   {@link #READY}, or what it waits for
	 * @param note  for a ready app: what is different from the plan, or null
	 */
	public record Planned(int number, String name, String does, Supplier<App> open, String item, int why, String note) {
		public boolean ready() {
			return why == READY;
		}

		public int group() {
			int g = 0;
			while (number >= GROUP_FROM[g + 1]) g++;
			return g;
		}
	}

	private static Planned have(int n, String name, String does, Supplier<App> open, String note) {
		return new Planned(n, name, does, open, null, READY, note);
	}

	private static Planned get(int n, String name, String does, String item, String note) {
		return new Planned(n, name, does, null, item, READY, note);
	}

	private static Planned soon(int n, String name, String does, int why) {
		return new Planned(n, name, does, null, null, why, null);
	}

	public static final List<Planned> PLAN = List.of(
		have(1, "Settings", "Volume, wallpaper, theme, notification toggles and keybinds.", SettingsApp::new,
			"Wallpaper, accent colour, sounds, pop-up alerts and the lock screen are there. Volume and keybinds are not yet."),
		have(2, "App Store", "Unlock new apps, or install them from craftable disks, so progress feels earned.", StoreApp::new,
			"This is the store you are in. Everything is free for now; unlocking and disks come with the game part."),
		soon(3, "File Manager", "Browse saved photos, voice memos, blueprints and downloaded data.", NEEDS_WORK),
		have(4, "Clock", "Game time, real time, stopwatch, countdown timers and mob-night alarms.", ClockApp::new,
			"World time, real time, a timer and a stopwatch. An alarm for nightfall is not there yet."),
		have(5, "Calculator", "Standard maths plus stack-to-shulker and Nether/Overworld converters.", CalcApp::new,
			"The converters are an app of their own: get Converter from this store."),
		have(6, "Notes", "Rich checklists, pinned coordinates and shareable text pages.", NotesApp::new,
			"Plain notes for now. Checklists, pinned coordinates and sharing are not there yet."),
		soon(7, "Battery & Diagnostics", "Power draw breakdown, signal strength and a TPS and ping monitor.", NEEDS_GAME),
		have(8, "Compass", "Bearing, pitch, biome name, light level and spawn direction.", GpsApp::new,
			"On your phone it is called GPS: where you face, where you are, and your waypoints. Biome and light are in the Light Meter app; pitch and spawn direction are not there yet."),
		get(9, "Flashlight", "Toggles dynamic lighting when held or tucked into an offhand slot.", TORCH,
			"In the store as Torch. It lights your screen, not the cave: real light needs the game part."),
		have(10, "Contacts", "Player directory with online status, server nicknames and favourites.", ContactsApp::new,
			"Players and whether they are online. Nicknames and favourites are not there yet."),

		have(11, "Messages", "One-to-one messages, group threads, read receipts and typing indicators.", MessagesApp::new,
			"One-to-one messages. Groups, read receipts and typing dots are not there yet."),
		have(12, "Voice Call / Walkie", "Direct calls or push-to-talk channels, with hooks for proximity voice mods.", PhoneApp::new,
			"On your phone it is called Phone: voice and video calls, with the sound carried by the phone itself. Push-to-talk channels are not there yet."),
		soon(13, "Mail", "Long messages that can carry items or printed books.", NEEDS_SERVER),
		have(14, "Chirp / Social Feed", "Server-wide microblog with photo posts, likes and hashtags.", DynaBookApp::new,
			"On your phone it is called DynaBook: posts with photos, friends and likes. Hashtags are not there yet."),
		soon(15, "Server Bulletin", "Rules, event schedules and maintenance alerts pinned by the admins.", NEEDS_SERVER),
		soon(16, "Polls", "Quick votes on builds, skipping the night, or server decisions.", NEEDS_SERVER),
		soon(17, "Burner Chat", "Anonymous temporary threads for espionage and roleplay.", NEEDS_SERVER),
		soon(18, "Party Finder", "Listings for raids, End cities, ocean monuments or bosses.", NEEDS_SERVER),
		soon(19, "Status / Mood", "A badge others see on your lock screen: Mining, AFK, Trading.", NEEDS_SERVER),
		soon(20, "Translate", "Translates chat messages, or the writing of the enchanting table.", NEEDS_WORK),
		soon(21, "Emergency SOS", "Sends your coordinates to trusted contacts when you are low on hearts.", NEEDS_SERVER),
		soon(22, "Guestbook", "Comments tied to a place, to read when you visit someone's build.", NEEDS_SERVER),

		soon(23, "Maps", "Live map of explored chunks with your own pins and route lines.", NEEDS_GAME),
		have(24, "Waypoints", "Saved coordinates with dimension tags and death-spot history.", GpsApp::new,
			"Inside GPS: saved places for each world, with their dimension. Death spots come from the Death Log app."),
		get(25, "Radar", "Short-range pulse showing players, hostiles or passive mobs.", RADAR,
			"In the store as Mob Checker: creatures around you, monsters in red. Other players are not shown yet."),
		soon(26, "Ore Sonar", "Uses battery or amethyst charge to ping nearby valuables.", NEEDS_GAME),
		soon(27, "Biome Finder", "Points toward a biome or structure you ask for.", NEEDS_GAME),
		get(28, "Slime & Chunk Grid", "Chunk borders, slime chunks and light levels for spawn-proofing.", CHUNK,
			"In the store as Chunk Grid. Light levels are in the Light Meter app."),
		have(29, "Weather", "Forecasts rain and thunderstorms and tracks the moon for slime and cat spawns.", WeatherApp::new,
			"The weather now and the phase of the moon. It cannot look ahead yet."),
		soon(30, "Transit / Nether Hub", "Subway-style map of ice-boat tunnels and portals.", NEEDS_GAME),
		get(31, "Pet Tracker", "Finds collared wolves, cats, parrots and named horses.", TRACKER,
			"In the store as Mob Tracker: an arrow to the nearest creature of a kind. It cannot tell your pets from wild ones yet."),
		soon(32, "Bed Locator", "Coordinates and state of your respawn point.", NEEDS_GAME),
		get(33, "Height / Depth Gauge", "Altimeter showing the best Y level for each ore.", DEPTH, null),
		soon(34, "Border & Claim Viewer", "Shows chunk claims, factions, or the distance to the world border.", NEEDS_SERVER),

		have(35, "Camera", "Zoom, FOV slider, gridlines, timers and selfie mode.", CameraApp::new,
			"Photos, selfies and short videos. Zoom, gridlines and a self-timer are not there yet."),
		have(36, "Gallery", "View, favourite, crop and print screenshots onto map frames.", GalleryApp::new,
			"On your phone it is called Photos: your photos and videos. Favourites, cropping and printing are not there yet."),
		have(37, "Video / Clip Recorder", "Saves short replays or marks timestamps for replay mods.", CameraApp::new,
			"Film with the Camera in VIDEO mode and watch the clips in Photos."),
		have(38, "Music Player", "Plays unlocked music discs, note-block tracks or server playlists.", MusicApp::new,
			"Plays your own songs: the .ogg and .wav files in the phone's music folder. Music discs and note-block tracks are not in it."),
		soon(39, "Radio", "Live server stations or ambient biome soundscapes.", NEEDS_SERVER),
		have(40, "Voice Recorder", "Records short clips onto playable cassette or disc items.", RecorderApp::new,
			"Records your microphone, up to ten minutes. Recordings are kept as .wav files on your computer, not as items."),
		soon(41, "QR Scanner", "Scans QR blocks and maps in the world to open links, coordinates or shops.", NEEDS_BLOCKS),
		have(42, "Live Stream", "Shows followers a small status and view count while you play.", StreamApp::new,
			"DynaStream is a real stream: your camera, your voice and your music, live, for everybody who opens it."),
		get(43, "Pixel Paint", "A 16x16 or 32x32 canvas for icons, flags or map art.", PAINT,
			"16 by 16 for now, kept on the phone."),
		soon(44, "Soundboard", "Plays mob, villager or meme sounds, to yourself or to those nearby.", NEEDS_GAME),
		soon(45, "Book Reader", "Reads written books without carrying them.", NEEDS_GAME),
		soon(46, "Poster Maker", "Turns photos and text into printable signs or banners.", NEEDS_GAME),

		have(47, "Bank", "Balance, savings vaults, transfer history and interest.", BankApp::new,
			"On your phone it is called DynaBank. Emeralds paid in are dollars, gold nuggets are coins; both can be taken out again or sent to a player. Vaults and interest are not there."),
		soon(48, "Tap-to-Pay", "Instant payment when you tap a player's shop chest.", NEEDS_SERVER),
		have(49, "Marketplace", "Server-wide classifieds: items with photos and prices.", ShopApp::new,
			"On your phone it is called Shop. Put things from your inventory on sale for dollars, coins or both; buyers pay from their DynaBank account."),
		soon(50, "Auction House", "Timed bidding on rare gear, enchanted books and heads.", NEEDS_SERVER),
		soon(51, "Delivery", "Order supplies from player couriers, with live drop-off pins.", NEEDS_SERVER),
		soon(52, "Bounty Board", "Post or claim PvP contracts and monster-hunting jobs.", NEEDS_SERVER),
		soon(53, "Job Board", "Work orders made by players: clear four chunks, bring ten shulkers of quartz.", NEEDS_SERVER),
		soon(54, "Price Guide", "Average trade values on the server and emerald to diamond rates.", NEEDS_SERVER),
		soon(55, "Receipts", "A log of every shop purchase and trade you made.", NEEDS_SERVER),
		soon(56, "Vending", "Order ahead from linked redstone vending machines.", NEEDS_BLOCKS),
		soon(57, "Real Estate", "Plots, apartments and shops for rent or sale.", NEEDS_SERVER),
		soon(58, "Tax & Upkeep", "Land-claim bills, shop rent and when they are due.", NEEDS_SERVER),

		have(59, "Smart Home", "Remote switches for linked doors, gates, lights and piston bridges.", LockApp::new,
			"DynaLock locks doors, trapdoors, gates, chests and other containers; they open from the phone, for some seconds, for everybody or for one player. Lights and pistons are not in it."),
		soon(60, "Security Cameras", "Live pictures from camera blocks around your base.", NEEDS_BLOCKS),
		soon(61, "Motion Alerts", "A notification when a tripwire, sculk sensor or camera triggers.", NEEDS_BLOCKS),
		soon(62, "Storage Monitor", "Search linked chests or storage networks from afar.", NEEDS_BLOCKS),
		soon(63, "Farm Control", "Turn mob grinders, auto-smelters and sugarcane farms on and off.", NEEDS_BLOCKS),
		soon(64, "Power Grid", "Energy made, stored and used, for tech packs.", NEEDS_BLOCKS),
		soon(65, "Redstone Debugger", "Live signal strength and pulse timing from linked nodes.", NEEDS_BLOCKS),
		soon(66, "Intercom", "Voice or text announcements to speaker blocks in your base.", NEEDS_BLOCKS),
		soon(67, "Lockdown", "One tap seals doors, arms defences and sounds alarms.", NEEDS_BLOCKS),
		soon(68, "Drone Pilot", "Flies small camera or delivery drones from the screen.", NEEDS_BLOCKS),
		soon(69, "Spawner Manager", "Switches linked spawners and shows how full the mob cap is.", NEEDS_BLOCKS),
		soon(70, "Portal Controller", "Lights, puts out or redirects linked portals.", NEEDS_BLOCKS),

		soon(71, "Recipe Book", "Look up how to craft something without a crafting table.", NEEDS_GAME),
		soon(72, "Enchantment Planner", "Anvil costs and the best order to combine books.", NEEDS_WORK),
		get(73, "Brewing Guide", "Potion tree with ingredients and how long effects last.", BREW, null),
		soon(74, "Villager Trades", "Remembers which villager sells which book, and for how much.", NEEDS_GAME),
		soon(75, "Armor & Gear Health", "Exact durability and mending progress.", NEEDS_GAME),
		soon(76, "Status Effects", "Timers for active beacons, potions and cooldowns.", NEEDS_GAME),
		soon(77, "Blueprint Viewer", "Shopping lists of blocks for planned builds.", NEEDS_GAME),
		soon(78, "Ender Peek", "A look into your ender chest without opening it.", NEEDS_GAME),
		soon(79, "Bestiary / Mob Dex", "Mobs you have met, with their drops and health.", NEEDS_WORK),
		get(80, "Crop & Breeding Timer", "Countdowns for villager cooldowns, bees and turtles.", TIMERS,
			"In the store as Farm Timers. Turtle eggs and crops hatch and grow by chance, so they have no timer."),
		get(81, "XP & Level Calculator", "How many levels or bottles you need for an enchantment.", XP, null),
		get(82, "Death Log", "Cause of death, time, coordinates and despawn timer.", DEATHS,
			"Everything but the cause: the phone cannot see what killed you yet."),

		get(83, "Block Snake", "Classic snake with creeper and apple themes.", SNAKE, "In the store as Snake."),
		get(84, "Minesweeper", "TNT-themed logic puzzle for waiting out storms.", SWEEPER, "In the store as TNT Sweeper."),
		get(85, "Tetris / Block Drop", "Falling shapes, with high scores.", DROP,
			"Your own best score is kept. A leaderboard needs a server."),
		get(86, "2048", "Merge tiers from wooden pickaxe up to netherite.", MERGE, "In the store as Ore Merge: ores instead of pickaxes."),
		get(87, "Flappy Elytra", "Endless flight through basalt pillars.", GLIDE, "In the store as Elytra Glide."),
		soon(88, "Note-Block Hero", "Rhythm game: tap along to the music discs.", NEEDS_GAME),
		soon(89, "Slime Pet", "A slime to feed, clean and raise.", NEEDS_WORK),
		soon(90, "Trivia", "Quiz on how Minecraft works, and on your server's lore.", NEEDS_WORK),
		soon(91, "Chess / Checkers", "Board games played turn by turn over messages.", NEEDS_SERVER),
		get(92, "Dice & Coin", "Random rolls for roleplay and friendly bets.", DICE, null),
		soon(93, "Fishing Companion", "Rarest catches, luck stats and bite alerts.", NEEDS_GAME),
		soon(94, "Daily Scratch-Off", "A reward card for logging in each day, set up by the server.", NEEDS_SERVER),

		have(95, "Themes & Wallpapers", "Whole skins for the phone: Retro Flip, Sci-Fi Holo, Fantasy Slate, Dark Mode.", SettingsApp::new,
			"Wallpapers, some of them moving, and accent colours are in Settings. Whole skins are not there yet."),
		soon(96, "Ringtone Studio", "Compose notification chimes from note-block pitches.", NEEDS_GAME),
		soon(97, "ID Card / License", "A server passport with your skin, title and faction badge.", NEEDS_SERVER),
		soon(98, "Law & Ticket Book", "Citations and court summons for roleplay police and moderators.", NEEDS_SERVER),
		soon(99, "Server Stats", "Leaderboards for playtime, blocks mined, mobs slain and deaths.", NEEDS_SERVER),
		soon(100, "Mod Admin Panel", "For operators: switch apps off per dimension, ban burner IDs, push alerts.", NEEDS_SERVER)
	);

	public static int planReady() {
		int n = 0;
		for (Planned p : PLAN) {
			if (p.ready()) n++;
		}
		return n;
	}

	private Catalog() {
	}

	/** The store item with this id, or null (for example an app from a newer version of the mod). */
	/**
	 * Apps the store announces but does not hand out yet: they are listed with SOON, cannot be got or
	 * opened, and are kept off the home screen even on a phone that got them earlier.
	 * ChatGPT is one for now; the app and its server are finished and stay in the code.
	 */
	private static final Set<String> SOON = new HashSet<>(Set.of(CHATGPT));
	private static int soonStamp;

	public static boolean soon(String id) {
		return SOON.contains(id);
	}

	/** Holds an app back, or releases it. Meant for the day an app is ready, and for the checks. */
	public static void soon(String id, boolean held) {
		if (held ? SOON.add(id) : SOON.remove(id)) soonStamp++;
	}

	/** Changes whenever {@link #soon(String, boolean)} changed something. */
	public static int soonStamp() {
		return soonStamp;
	}

	/** The store's apps that can be got today. */
	public static int available() {
		int n = 0;
		for (Item i : ITEMS) {
			if (!soon(i.id())) n++;
		}
		return n;
	}

	public static Item find(String id) {
		for (Item i : ITEMS) {
			if (i.id().equals(id)) return i;
		}
		return null;
	}

	public static Item byName(String name) {
		for (Item i : ITEMS) {
			if (i.name().equals(name)) return i;
		}
		return null;
	}

	public static String sizeText(int kb) {
		return kb >= 1000 ? kb / 1000 + "." + kb % 1000 / 100 + " MB" : kb + " KB";
	}
}

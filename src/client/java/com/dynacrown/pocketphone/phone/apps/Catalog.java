package com.dynacrown.pocketphone.phone.apps;

import java.util.List;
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
			"W A S D or the arrow keys. P: pause. On a touch screen: swipe.", SnakeApp::new),
		new Item(MERGE, "Ore Merge", "Merge", "merge", 0xFF5ED4F5, 0xFF1C7FB8, GAMES, 310,
			"Slide the ores together, all the way to netherite.",
			"Slide every ore on the board one way. Two of a kind fuse into the next: coal, copper, iron, gold, redstone, lapis, emerald, diamond, obsidian, netherite. No timer, just thinking.",
			"W A S D or the arrow keys. On a touch screen: swipe.", MergeApp::new),
		new Item(LIGHT, "Light Meter", "Light", "light", 0xFF8C9BFF, 0xFF3A3FC8, TOOLS, 200,
			"Can monsters appear where you stand?",
			"Reads the light at your feet and tells you whether monsters can spawn there. Walk through your base with it and put a torch wherever it turns red.",
			null, LightApp::new),
		new Item(TORCH, "Torch", "Torch", "torch", 0xFFFFE08A, 0xFFE06A1E, TOOLS, 120,
			"A bright lamp in five colours.",
			"Turns the screen into a lamp, in five colours and with a slow beacon mode. It lights up your screen, not the cave: it will not keep monsters away.",
			null, TorchApp::new)
	);

	private Catalog() {
	}

	/** The store item with this id, or null (for example an app from a newer version of the mod). */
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

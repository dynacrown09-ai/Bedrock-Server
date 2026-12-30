package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.apps.BrewApp;
import com.dynacrown.pocketphone.phone.apps.Catalog;
import com.dynacrown.pocketphone.phone.apps.ChunkApp;
import com.dynacrown.pocketphone.phone.apps.ConvertApp;
import com.dynacrown.pocketphone.phone.apps.DeathApp;
import com.dynacrown.pocketphone.phone.apps.DepthApp;
import com.dynacrown.pocketphone.phone.apps.DiceApp;
import com.dynacrown.pocketphone.phone.apps.DropApp;
import com.dynacrown.pocketphone.phone.apps.GlideApp;
import com.dynacrown.pocketphone.phone.apps.PaintApp;
import com.dynacrown.pocketphone.phone.apps.StoreApp;
import com.dynacrown.pocketphone.phone.apps.StoreItemApp;
import com.dynacrown.pocketphone.phone.apps.StoreListApp;
import com.dynacrown.pocketphone.phone.apps.StoreSoonApp;
import com.dynacrown.pocketphone.phone.apps.SweeperApp;
import com.dynacrown.pocketphone.phone.apps.TimersApp;
import com.dynacrown.pocketphone.phone.apps.XpApp;

/** Checks of the list of a hundred apps in the store and of the apps written for it. Run by {@link SelfTest}. */
final class AppsTest {
	private AppsTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void tap(Sim sim, int x, int y) {
		sim.renderPixels(-100, -100);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		sim.renderPixels(-100, -100);
	}

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		return sim;
	}

	static void run(Path tmp) throws Exception {
		list(tmp);
		heldBack(tmp);
		tools(tmp);
		keepers(tmp);
		games(tmp);
	}

	private static void list(Path tmp) throws Exception {
		eq("the list has a hundred apps", 100, Catalog.PLAN.size());
		boolean ordered = true, opens = true, honest = true, fits = true;
		Set<String> names = new HashSet<>();
		int ready = 0;
		for (int i = 0; i < Catalog.PLAN.size(); i++) {
			Catalog.Planned q = Catalog.PLAN.get(i);
			ordered &= q.number() == i + 1;
			names.add(q.name());
			fits &= q.name().chars().allMatch(c -> c >= 32 && c < 127) && q.does().chars().allMatch(c -> c >= 32 && c < 127);
			if (q.ready()) {
				ready++;
				opens &= q.open() != null ? q.open().get() != null && q.item() == null : Catalog.find(q.item()) != null;
			} else {
				honest &= q.open() == null && q.item() == null && q.note() == null && !Catalog.waitsFor(q.why()).isEmpty();
			}
		}
		eq("numbered 1 to 100", true, ordered);
		eq("a hundred different names", 100, names.size());
		eq("names and texts can be drawn by the phone's font", true, fits);
		eq("every ready app opens something real", true, opens);
		eq("every other app has nothing to open and says what it waits for", true, honest);
		eq("thirty-eight of them are ready", "38 38", ready + " " + Catalog.planReady());
		eq("groups", "0 0 1 2 6 7 8 8", Catalog.PLAN.get(0).group() + " " + Catalog.PLAN.get(9).group() + " " + Catalog.PLAN.get(10).group() + " "
				+ Catalog.PLAN.get(22).group() + " " + Catalog.PLAN.get(81).group() + " " + Catalog.PLAN.get(82).group() + " "
				+ Catalog.PLAN.get(94).group() + " " + Catalog.PLAN.get(99).group());
		eq("nine groups, nine colours", "9 9", Catalog.GROUPS.length + " " + Catalog.GROUP_COLORS.length);

		Sim sim = phone(tmp, "list");
		Phone p = sim.phone;
		p.launch(new StoreApp());
		eq("the store points to the whole list", true, sim.textDrawn("100 apps") && sim.textDrawn("38 ready >"));
		tap(sim, 60, 80);
		eq("a tap opens it", "All apps", p.current().title());
		eq("it starts with the first group", true, sim.textDrawn("CORE & SYSTEM") && sim.textDrawn("8/10") && sim.textDrawn("Settings") && sim.textDrawn("Manager"));
		eq("planned apps are marked", true, sim.textDrawn("SOON") && sim.textDrawn("OPEN"));
		StoreListApp all = (StoreListApp) p.current();
		all.showFilter(2);
		eq("only what is coming", true, sim.textDrawn("Manager") && sim.textDrawn("Diagnostics") && !sim.textDrawn("Settings") && !sim.textDrawn("OPEN"));
		all.showFilter(1);
		eq("only what is ready", true, sim.textDrawn("Settings") && !sim.textDrawn("Manager") && !sim.textDrawn("SOON"));
		// The first row is Settings; its OPEN button is at the right.
		tap(sim, 104, Phone.TOP + 4 + 18 + 20 + 8);
		eq("OPEN opens an app every phone has", "Settings", p.current().title());
		p.back();
		tap(sim, 50, Phone.TOP + 4 + 18 + 20 + 8);
		eq("the row opens its page", true, p.current() instanceof StoreSoonApp && sim.textDrawn("Built in") && sim.textDrawn("Open"));

		Catalog.Planned bank = Catalog.PLAN.get(49);
		p.launch(new StoreSoonApp(bank));
		eq("a planned app says so", true, "Auction House".equals(p.current().title()) && sim.textDrawn("Coming soon") && sim.textDrawn("Not available yet") && sim.textDrawn("WAITS FOR"));
		eq("and offers nothing to open or get", false, sim.textDrawn("Open") || sim.textDrawn("Get") || sim.textDrawn("GET"));
		int before = p.store.apps().size();
		for (int y = Phone.TOP; y < Phone.BOTTOM; y += 6) tap(sim, 63, y);
		eq("tapping all over it installs nothing and stays there", true, p.store.apps().size() == before && p.current() instanceof StoreSoonApp);
	}

	/** ChatGPT is announced in the store, but cannot be got or opened for now. */
	private static void heldBack(Path tmp) throws Exception {
		Catalog.Item gpt = Catalog.find(Catalog.CHATGPT);
		eq("soon: ChatGPT is held back, and nothing else", "true 20", Catalog.soon(Catalog.CHATGPT) + " " + Catalog.available());
		Sim sim = phone(tmp, "soon");
		Phone p = sim.phone;
		p.launch(new StoreApp());
		eq("soon: the store still lists it, marked", true, sim.textDrawn("ChatGPT") && sim.textDrawn("SOON"));
		// Its row is the first one; the place of the button is where GET is for the others.
		int rowY = Phone.TOP + 4 + 41 + 20 + 18;
		tap(sim, 103, rowY + 22);
		for (int i = 0; i < 50; i++) {
			sim.host.manualNow += 1000;
			sim.tick();
		}
		eq("soon: tapping where the button would be gets nothing", "false false StoreApp", p.store.installed(Catalog.CHATGPT) + " " + p.installer.busy() + " " + p.current().getClass().getSimpleName());
		tap(sim, 60, rowY + 10);
		eq("soon: the row opens its page", true, "ChatGPT".equals(p.current().title()) && sim.textDrawn("Coming soon") && sim.textDrawn("Not available yet"));
		eq("soon: the page offers nothing to get or open", false, sim.textDrawn("Get") || sim.textDrawn("Open") || sim.textDrawn("Remove"));
		for (int y = Phone.TOP; y < Phone.BOTTOM; y += 5) tap(sim, 63, y);
		for (int i = 0; i < 50; i++) {
			sim.host.manualNow += 1000;
			sim.tick();
		}
		eq("soon: tapping all over the page gets nothing either", "false false", p.store.installed(Catalog.CHATGPT) + " " + p.installer.busy());

		// A phone that got the app before it was held back.
		p.store.install(Catalog.CHATGPT);
		p.store.install(Catalog.SNAKE);
		p.goHome();
		eq("soon: an earlier download is kept off the home screen", "3 false true", p.home().pages() + " " + homeShows(sim, "ChatGPT") + " " + homeShows(sim, "Snake"));
		p.launch(new StoreItemApp(gpt));
		eq("soon: and its page does not open it", false, sim.textDrawn("Open") || sim.textDrawn("Installed") || sim.textDrawn("Remove"));
		p.launch(new StoreApp());
		eq("soon: the count leaves it out", true, sim.textDrawn("1/20 installed"));
		Catalog.soon(Catalog.CHATGPT, false);
		try {
			p.goHome();
			eq("released: it is back on the home screen", true, homeShows(sim, "ChatGPT"));
			p.launch(new StoreItemApp(gpt));
			eq("released: and can be opened", true, sim.textDrawn("Open") && sim.textDrawn("Installed") && !sim.textDrawn("Coming soon"));
		} finally {
			Catalog.soon(Catalog.CHATGPT, true);
		}
		p.goHome();
		eq("soon: held back again, gone again", false, homeShows(sim, "ChatGPT"));
	}

	/** Whether the second home page shows an app of that name. */
	private static boolean homeShows(Sim sim, String label) {
		Phone p = sim.phone;
		p.goHome();
		p.key(Key.RIGHT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		boolean shown = sim.textDrawn(label);
		p.key(Key.LEFT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		return shown;
	}

	private static void tools(Path tmp) throws Exception {
		Sim sim = phone(tmp, "tools");
		Phone p = sim.phone;

		// --- XP
		eq("xp: totals at levels 16, 17, 30, 32", "352 394 1395 1628", XpApp.pointsAt(16) + " " + XpApp.pointsAt(17) + " " + XpApp.pointsAt(30) + " " + XpApp.pointsAt(32));
		eq("xp: never goes down", true, java.util.stream.IntStream.range(0, 200).allMatch(l -> XpApp.pointsAt(l + 1) > XpApp.pointsAt(l)));
		eq("xp: from 27 back to 30", 306L, XpApp.between(27, 30));
		eq("xp: nothing needed downwards", 0L, XpApp.between(30, 10));
		eq("xp: bottles are rounded up", "200 1 0", XpApp.bottles(1395) + " " + XpApp.bottles(1) + " " + XpApp.bottles(0));
		XpApp xp = new XpApp();
		p.launch(xp);
		eq("xp: shown for 0 to 30", true, sim.textDrawn("1395") && sim.textDrawn("about 200"));
		xp.set(30, 30);
		eq("xp: already there", true, sim.textDrawn("You are there already."));
		tap(sim, 113, Phone.TOP + 5 + 11 + 22 + 11 + 8);
		eq("xp: +5 on the wanted level", true, sim.textDrawn("35"));

		// --- depth
		DepthApp.Ore diamond = DepthApp.ORES.stream().filter(o -> o.name().equals("Diamond")).findFirst().orElseThrow();
		DepthApp.Ore coal = DepthApp.ORES.stream().filter(o -> o.name().equals("Coal")).findFirst().orElseThrow();
		DepthApp.Ore quartz = DepthApp.ORES.stream().filter(o -> o.name().equals("Quartz")).findFirst().orElseThrow();
		eq("depth: diamond at -59", "here|true", DepthApp.way(diamond, -59) + "|" + diamond.foundAt(-59));
		eq("depth: coal from -59", "155 up|false", DepthApp.way(coal, -59) + "|" + coal.foundAt(-59));
		eq("depth: diamond from the surface", "130 down", DepthApp.way(diamond, 71));
		eq("depth: quartz has no best level", "here|5 up|3 down", DepthApp.way(quartz, 50) + "|" + DepthApp.way(quartz, 5) + "|" + DepthApp.way(quartz, 120));
		eq("depth: ores per dimension", "8 3 0", DepthApp.oresOf("minecraft:overworld").size() + " " + DepthApp.oresOf("minecraft:the_nether").size() + " " + DepthApp.oresOf("minecraft:the_end").size());
		eq("depth: best levels lie inside the range", true, DepthApp.ORES.stream().allMatch(o -> o.foundAt(o.best())));
		sim.host.py = -58.4;
		p.goHome();
		p.launch(new DepthApp());
		eq("depth: reads the height, rounding down", true, sim.textDrawn("Y -59") && sim.textDrawn("here") && sim.textDrawn("155 up"));
		sim.host.dim = "minecraft:the_end";
		eq("depth: nothing to dig in the End", true, sim.textDrawn("Y -59") && !sim.textDrawn("Diamond"));
		sim.host.dim = "minecraft:overworld";
		sim.host.py = 71;

		// --- converter
		eq("convert: 1234 items", "19 18", ConvertApp.split(1234, 64)[0] + " " + ConvertApp.split(1234, 64)[1]);
		eq("convert: to the Nether rounds down", "16 -43", ConvertApp.toNether(128.5, -342.5)[0] + " " + ConvertApp.toNether(128.5, -342.5)[1]);
		eq("convert: and back", "128 -344", ConvertApp.toOverworld(16, -43)[0] + " " + ConvertApp.toOverworld(16, -43)[1]);
		ConvertApp conv = new ConvertApp();
		p.goHome();
		p.launch(conv);
		p.typed("12x34");
		eq("convert: digits only", 1234L, conv.items());
		p.key(Key.BACKSPACE);
		eq("convert: backspace", 123L, conv.items());
		eq("convert: 123 items shown as stacks", true, sim.textDrawn("1 + 59"));
		tap(sim, 20, Phone.TOP + 4 + 19 + 30 + 17 + 46 + 8);
		eq("convert: the pad types too", 1231L, conv.items());
		for (int i = 0; i < 20; i++) p.typed("9");
		eq("convert: the number stays small enough to show", true, conv.items() < 10_000_000_000L);
		sim.host.px = 128.5;
		sim.host.pz = -342.5;
		conv.showTab(1);
		eq("convert: portal page", true, sim.textDrawn("OVERWORLD") && sim.textDrawn("NETHER") && sim.textDrawn("16") && sim.textDrawn("-43"));
		sim.host.dim = "minecraft:the_end";
		eq("convert: no portal maths in the End", false, sim.textDrawn("NETHER"));
		sim.host.dim = "minecraft:overworld";

		// --- brewing
		Set<String> names = new HashSet<>();
		for (BrewApp.Potion q : BrewApp.POTIONS) names.add(q.name());
		eq("brew: nineteen different potions", "19 19", BrewApp.POTIONS.size() + " " + names.size());
		eq("brew: invisibility starts from night vision", "Night Vision potion", BrewApp.find("Invisibility").from());
		eq("brew: healing in three steps, by way of nether wart", true, BrewApp.steps(BrewApp.find("Healing")).size() == 3 && BrewApp.steps(BrewApp.find("Healing")).get(1).contains("nether wart"));
		eq("brew: weakness needs no nether wart", true, BrewApp.steps(BrewApp.find("Weakness")).size() == 2 && BrewApp.steps(BrewApp.find("Weakness")).stream().noneMatch(l -> l.contains("nether wart")));
		eq("brew: every potion that starts from another names one that exists", true, BrewApp.POTIONS.stream().allMatch(q ->
				q.from().equals("Awkward potion") || q.from().equals("Water bottle") || java.util.Arrays.stream(q.from().replace(" potion", "").split(" or ")).allMatch(n -> BrewApp.find(n) != null)));
		BrewApp brew = new BrewApp();
		p.goHome();
		p.launch(brew);
		eq("brew: the list", true, sim.textDrawn("Healing") && sim.textDrawn("Ghast tear"));
		tap(sim, 60, Phone.TOP + 10);
		eq("brew: a tap opens the potion", true, "Healing".equals(p.current().title()) && sim.textDrawn("HOW TO BREW IT") && sim.textDrawn("nether wart"));
		p.back();
		eq("brew: back returns to the list", true, p.current() == brew && "Brewing Guide".equals(brew.title()));

		// --- chunks
		eq("chunk: of a block", "8 -1 -1 0", ChunkApp.chunk(128.5) + " " + ChunkApp.chunk(-0.5) + " " + ChunkApp.chunk(-16) + " " + ChunkApp.chunk(15.9));
		eq("chunk: place inside", "0 15 0 9", ChunkApp.inChunk(128.5) + " " + ChunkApp.inChunk(-0.5) + " " + ChunkApp.inChunk(-16) + " " + ChunkApp.inChunk(-342.5));
		eq("chunk: seeds", "123 -45 " + (long) "abc".hashCode() + " null", ChunkApp.seedOf(" 123 ") + " " + ChunkApp.seedOf("-45") + " " + ChunkApp.seedOf("abc") + " " + ChunkApp.seedOf("  "));
		int slimy = 0, differ = 0;
		for (int x = -50; x < 50; x++) {
			for (int z = -50; z < 50; z++) {
				if (ChunkApp.slime(12345L, x, z)) slimy++;
				if (ChunkApp.slime(12345L, x, z) != ChunkApp.slime(54321L, x, z)) differ++;
			}
		}
		eq("chunk: about one chunk in ten is a slime chunk", true, slimy > 850 && slimy < 1150);
		eq("chunk: another seed, other chunks", true, differ > 1000);
		// The rule written out once more, independently, for one chunk with large numbers.
		long seed = 987654321L;
		int cx = -1234, cz = 4321;
		long mixed = seed + (long) (int) (cx * cx * 4987142) + (long) (int) (cx * 5947611) + (long) (int) (cz * cz) * 4392871L + (long) (int) (cz * 389711) ^ 987234911L;
		eq("chunk: the rule of Java Edition", new Random(mixed).nextInt(10) == 0, ChunkApp.slime(seed, cx, cz));
		ChunkApp chunks = new ChunkApp();
		p.goHome();
		p.launch(chunks);
		eq("chunk: where you are", true, sim.textDrawn("8, -22") && sim.textDrawn("at 0, 9") && sim.textDrawn("N 9 E 15 S 6 W 0"));
		p.focus(chunks.seedField());
		p.typed("12345");
		p.key(Key.ENTER);
		eq("chunk: the seed is kept for this world", "12345", p.store.data("seed:preview"));
		eq("chunk: and nothing is typed into it any more", false, p.wantsText());
		sim.host.dim = "minecraft:the_nether";
		eq("chunk: no slime chunks outside the Overworld", true, sim.textDrawn("Slimes: Overworld only"));
		sim.host.dim = "minecraft:overworld";
	}

	/** The apps that keep something: timers, deaths, drawings. */
	private static void keepers(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "keepers");
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();

		// --- what apps keep
		Store st = p.store;
		eq("data: kept and read back", "true v", st.data("k", "v") + " " + st.data("k"));
		eq("data: nothing under an unknown key", "", st.data("nope"));
		eq("data: too long is refused", false, st.data("big", "x".repeat(Store.MAX_DATA_CHARS + 1)));
		eq("data: an empty text forgets the key", "true ", st.data("k", "") + " " + st.data("k"));

		// --- timers
		eq("timers: clock text", "0:00 0:01 2:00 20:00 1:00:05", TimersApp.clock(0) + " " + TimersApp.clock(1) + " " + TimersApp.clock(120_000) + " " + TimersApp.clock(1_200_000) + " " + TimersApp.clock(3_605_000));
		eq("timers: presets are whole seconds", true, java.util.Arrays.stream(TimersApp.PRESETS).allMatch(q -> Long.parseLong(q[1]) > 0));
		p.launch(new TimersApp());
		eq("timers: none running at first", true, p.timers.list(p).isEmpty() && !sim.textDrawn("RUNNING"));
		// "Bees come out" is the fourth preset.
		tap(sim, 60, Phone.TOP + 5 + 11 + 3 * 18 + 8);
		eq("timers: a tap starts one", "1 Bees come out 120000", p.timers.list(p).size() + " " + p.timers.list(p).get(0).label() + " " + p.timers.list(p).get(0).length());
		eq("timers: it is shown counting", true, sim.textDrawn("RUNNING") && sim.textDrawn("2:00"));
		sim.host.manualNow += 119_000;
		sim.host.events.clear();
		for (int i = 0; i < 20; i++) sim.tick();
		eq("timers: not yet", true, p.timers.list(p).size() == 1 && !sim.host.events.contains("sound:alarm") && sim.textDrawn("0:01"));
		p.goHome();
		sim.closePhone();
		sim.host.manualNow += 1_000;
		for (int i = 0; i < 20; i++) sim.tick();
		eq("timers: rings with the phone put away", true, p.timers.list(p).isEmpty() && sim.host.events.contains("sound:alarm"));
		eq("timers: and says which one", "Farm Timers|Bees come out", sim.host.alertTitle + "|" + sim.host.alertBody);
		for (int i = 0; i < 8; i++) p.timers.start(p, "t" + i, 600);
		eq("timers: six at most", 6, p.timers.list(p).size());
		p.timers.stop(p, p.timers.list(p).get(0));
		eq("timers: one stopped", "5 t1", p.timers.list(p).size() + " " + p.timers.list(p).get(0).label());
		eq("timers: a bar in a name cannot break the list", true, p.timers.start(p, "a|b", 600) && p.timers.list(p).get(5).label().equals("a b"));

		// --- deaths
		sim.host.px = 128.5;
		sim.host.py = 71;
		sim.host.pz = -342.5;
		sim.host.hp = 0;
		for (int i = 0; i < 5; i++) sim.tick();
		eq("deaths: nothing is recorded without the app", 0, DeathApp.load(p.store).size());
		sim.host.hp = 20;
		sim.tick();
		p.store.install(Catalog.DEATHS);
		sim.host.hp = 0;
		for (int i = 0; i < 5; i++) sim.tick();
		List<DeathApp.Death> deaths = DeathApp.load(p.store);
		eq("deaths: one death, one entry", 1, deaths.size());
		eq("deaths: where and when", "128 71 -343 minecraft:overworld preview " + sim.host.manualNow,
				deaths.get(0).x() + " " + deaths.get(0).y() + " " + deaths.get(0).z() + " " + deaths.get(0).dim() + " " + deaths.get(0).world() + " " + deaths.get(0).time());
		eq("deaths: told outside the phone", "Death Log|Saved: 128 71 -343", sim.host.alertTitle + "|" + sim.host.alertBody);
		sim.host.hp = 20;
		sim.tick();
		sim.host.dim = "minecraft:the_nether";
		sim.host.py = 30;
		sim.host.manualNow += 60_000;
		sim.host.hp = 0;
		sim.tick();
		sim.host.hp = 20;
		sim.tick();
		sim.host.dim = "minecraft:overworld";
		sim.host.py = 71;
		eq("deaths: the second one comes first", "2 30", DeathApp.load(p.store).size() + " " + DeathApp.load(p.store).get(0).y());
		sim.openPhone();
		p.unlock();
		p.goHome();
		p.launch(new DeathApp());
		eq("deaths: the list", true, sim.textDrawn("128 30 -343") && sim.textDrawn("Nether, just now") && sim.textDrawn("Overworld, 1 min ago"));
		eq("deaths: how long the things are safe", true, sim.textDrawn("Items safe for 5:00") && sim.textDrawn("Items safe for 4:00"));
		sim.host.manualNow += 4 * 60_000 + 30_000;
		eq("deaths: later", true, sim.textDrawn("Items safe for 0:30") && sim.textDrawn("Items may be gone"));
		int pins = p.store.waypoints("preview").size();
		tap(sim, 45, Phone.TOP + 5 + 37 + 6);
		List<Store.Waypoint> wps = p.store.waypoints("preview");
		eq("deaths: saved to GPS", "1 Death 2 128 30 -343 minecraft:the_nether", (wps.size() - pins) + " " + wps.get(wps.size() - 1).name + " " + wps.get(wps.size() - 1).x + " "
				+ wps.get(wps.size() - 1).y + " " + wps.get(wps.size() - 1).z + " " + wps.get(wps.size() - 1).dim);
		tap(sim, 100, Phone.TOP + 5 + 37 + 6);
		eq("deaths: one dropped from the log", "1 71", DeathApp.load(p.store).size() + " " + DeathApp.load(p.store).get(0).y());

		// --- paint
		int[] cells = PaintApp.decode("");
		eq("paint: an empty picture", true, cells.length == 256 && java.util.Arrays.stream(cells).allMatch(c -> c == PaintApp.EMPTY));
		cells[0] = 0;
		cells[17] = 15;
		eq("paint: written and read back", true, java.util.Arrays.equals(cells, PaintApp.decode(PaintApp.encode(cells))) && PaintApp.encode(cells).startsWith("a....") && PaintApp.encode(cells).charAt(17) == 'p');
		eq("paint: odd letters are empty cells", PaintApp.EMPTY, PaintApp.decode("Z")[0]);
		PaintApp paint = new PaintApp();
		p.goHome();
		p.launch(paint);
		paint.pick(3);
		tap(sim, 10, Phone.TOP + 4 + 18 + 3);
		eq("paint: a tap paints the cell under it", 3, paint.at(0, 0));
		sim.renderPixels(-100, -100);
		p.mouseDown(10, Phone.TOP + 4 + 18 + 3);
		for (int x = 10; x <= 45; x += 3) p.mouseMove(x, Phone.TOP + 4 + 18 + 3 + 7);
		p.mouseUp(45, Phone.TOP + 4 + 18 + 3 + 7);
		eq("paint: dragging paints a line", true, paint.at(1, 1) == 3 && paint.at(3, 1) == 3 && paint.at(5, 1) == 3 && paint.at(7, 1) == PaintApp.EMPTY);
		paint.openSlot(1);
		eq("paint: the second picture is empty", PaintApp.EMPTY, paint.at(0, 0));
		paint.pick(8);
		paint.paint(15, 15);
		paint.openSlot(0);
		eq("paint: the first one is still there", "3 " + PaintApp.EMPTY, paint.at(0, 0) + " " + paint.at(15, 15));
		p.goHome();
		eq("paint: both are kept on the phone", "d i", p.store.data("paint1").charAt(0) + " " + p.store.data("paint2").charAt(255));
		// The notice of the last death lies over the top of the screen for a while and would take the tap.
		for (int i = 0; i < 400; i++) sim.tick();
		PaintApp again = new PaintApp();
		p.launch(again);
		tap(sim, 100, Phone.TOP + 10);
		eq("paint: Clear asks first", true, again.at(0, 0) == 3 && sim.textDrawn("Sure?"));
		tap(sim, 100, Phone.TOP + 10);
		eq("paint: the second tap clears", true, again.at(0, 0) == PaintApp.EMPTY && p.store.data("paint1").isEmpty() && !p.store.data("paint2").isEmpty());

		// --- all of it survives a restart
		p.save();
		Sim back = new Sim(dir, 1);
		back.host.manualNow = sim.host.manualNow;
		eq("restart: timers, deaths and pictures are still there", "6 1 true",
				back.phone.timers.list(back.phone).size() + " " + DeathApp.load(back.phone.store).size() + " " + !back.phone.store.data("paint2").isEmpty());
	}

	private static void games(Path tmp) throws Exception {
		Sim sim = phone(tmp, "games");
		Phone p = sim.phone;

		// --- dice
		DiceApp dice = new DiceApp(new Random(7));
		p.launch(dice);
		dice.choose(5, 6);
		int[] r = dice.roll();
		eq("dice: six d20", true, r.length == 6 && java.util.Arrays.stream(r).allMatch(v -> v >= 1 && v <= 20) && dice.total() == java.util.Arrays.stream(r).sum());
		eq("dice: remembered", "6d20: " + dice.total(), dice.history().get(0));
		eq("dice: shown", true, sim.textDrawn("Total " + dice.total()));
		dice.choose(1, 1);
		Set<Integer> faces = new HashSet<>();
		for (int i = 0; i < 300; i++) faces.add(dice.roll()[0]);
		eq("dice: a d6 shows all six faces and nothing else", "[1, 2, 3, 4, 5, 6]", new java.util.TreeSet<>(faces).toString());
		eq("dice: only the last six are kept", 6, dice.history().size());
		dice.choose(99, 99);
		eq("dice: no more than six dice", 6, dice.roll().length);
		Set<String> sides = new HashSet<>();
		for (int i = 0; i < 40; i++) sides.add(dice.flip());
		eq("dice: the coin has two sides", "[Heads, Tails]", new java.util.TreeSet<>(sides).toString());
		eq("dice: the coin is shown", true, sim.textDrawn(dice.history().get(0).substring(6)));
		p.key(Key.SPACE);
		eq("dice: Space rolls", true, dice.history().get(0).startsWith("6d20"));

		// --- sweeper
		SweeperApp sw = new SweeperApp(new Random(3));
		p.goHome();
		p.launch(sw);
		sw.dig(4, 5);
		int tnt = 0;
		boolean clearStart = true;
		for (int row = 0; row < SweeperApp.ROWS; row++) {
			for (int col = 0; col < SweeperApp.COLS; col++) {
				if (!sw.hasTnt(col, row)) continue;
				tnt++;
				if (Math.abs(col - 4) <= 1 && Math.abs(row - 5) <= 1) clearStart = false;
			}
		}
		eq("sweeper: fifteen TNT, none at or next to the first dig", "15 true", tnt + " " + clearStart);
		eq("sweeper: the first dig opens an area", true, sw.state() == SweeperApp.State.PLAYING && sw.isOpen(4, 5) && sw.isOpen(3, 4) && sw.near(4, 5) == 0);
		boolean numbers = true;
		for (int row = 0; row < SweeperApp.ROWS; row++) {
			for (int col = 0; col < SweeperApp.COLS; col++) {
				int n = 0;
				for (int dr = -1; dr <= 1; dr++) {
					for (int dc = -1; dc <= 1; dc++) {
						int c2 = col + dc, r2 = row + dr;
						if ((dc != 0 || dr != 0) && c2 >= 0 && r2 >= 0 && c2 < SweeperApp.COLS && r2 < SweeperApp.ROWS && sw.hasTnt(c2, r2)) n++;
					}
				}
				numbers &= sw.near(col, row) == n;
			}
		}
		eq("sweeper: every number counts the TNT around it", true, numbers);
		int[] hidden = null;
		for (int row = 0; row < SweeperApp.ROWS && hidden == null; row++) {
			for (int col = 0; col < SweeperApp.COLS; col++) {
				if (sw.hasTnt(col, row)) {
					hidden = new int[] {col, row};
					break;
				}
			}
		}
		sw.flag(hidden[0], hidden[1]);
		sw.dig(hidden[0], hidden[1]);
		eq("sweeper: a flagged block cannot be dug", true, sw.flagged(hidden[0], hidden[1]) && sw.state() == SweeperApp.State.PLAYING && sw.flagsLeft() == 14);
		sim.host.manualNow += 42_000;
		for (int row = 0; row < SweeperApp.ROWS; row++) {
			for (int col = 0; col < SweeperApp.COLS; col++) {
				if (!sw.hasTnt(col, row)) sw.dig(col, row);
			}
		}
		eq("sweeper: everything else dug up wins", "WON 1 42", sw.state() + " " + p.store.score(SweeperApp.WINS_KEY) + " " + p.store.score(SweeperApp.TIME_KEY));
		eq("sweeper: said", true, sim.textDrawn("Cleared! New best time"));
		tap(sim, 60, Phone.TOP + 60);
		eq("sweeper: a tap on the field starts over", SweeperApp.State.READY, sw.state());
		sw.dig(0, 0);
		for (int row = 0; row < SweeperApp.ROWS && sw.state() == SweeperApp.State.PLAYING; row++) {
			for (int col = 0; col < SweeperApp.COLS; col++) {
				if (sw.hasTnt(col, row)) {
					sw.dig(col, row);
					break;
				}
			}
		}
		eq("sweeper: digging TNT loses, and the win count stays", "LOST 1", sw.state() + " " + p.store.score(SweeperApp.WINS_KEY));
		eq("sweeper: said too", true, sim.textDrawn("Boom. That was TNT."));

		// --- glide
		GlideApp glide = new GlideApp(new Random(5));
		p.goHome();
		p.launch(glide);
		glide.fly(300, false);
		eq("glide: waits for the first flap", GlideApp.State.READY, glide.state());
		glide.flap();
		glide.fly(600, false);
		eq("glide: without flapping it falls", "OVER 0", glide.state() + " " + glide.score());
		glide.flap();
		eq("glide: a flap after a crash gets ready again", GlideApp.State.READY, glide.state());
		glide.fly(4000, true);
		eq("glide: flown with care it gets through the pillars", true, glide.score() >= 20);
		int reached = glide.score();
		glide.fly(100_000, false);
		eq("glide: the best flight is kept", true, glide.state() == GlideApp.State.OVER && p.store.score(GlideApp.SCORE_KEY) >= reached && reached > 0);
		p.key(Key.SPACE);
		p.key(Key.SPACE);
		eq("glide: Space flaps", GlideApp.State.FLYING, glide.state());

		// --- block drop
		DropApp squares = new DropApp(new Random() {
			@Override
			public int nextInt(int bound) {
				return DropApp.SQUARE;
			}
		});
		p.goHome();
		p.launch(squares);
		squares.start();
		for (int i = 0; i < 5; i++) {
			int target = i * 2;
			for (int m = 0; m < Math.abs(target - 4); m++) squares.move(target < 4 ? -1 : 1);
			squares.drop();
		}
		eq("drop: five squares side by side clear two rows", "2 100", squares.lines() + " " + squares.score());
		boolean emptyBoard = true;
		for (int col = 0; col < DropApp.COLS; col++) emptyBoard &= !squares.filled(col, DropApp.ROWS - 1) && !squares.filled(col, DropApp.ROWS - 2);
		eq("drop: and the rows are gone", true, emptyBoard);
		eq("drop: a shape cannot leave the well", true, java.util.stream.IntStream.range(0, 12).filter(i -> squares.move(-1)).count() == 4);
		squares.drop();
		eq("drop: it rests in the corner", true, squares.filled(0, 17) && squares.filled(1, 16) && !squares.filled(2, 17));
		for (int i = 0; i < 12 && squares.state() == DropApp.State.PLAYING; i++) squares.drop();
		eq("drop: a full well ends the game, with the score kept", "OVER 100", squares.state() + " " + p.store.score(DropApp.SCORE_KEY));
		DropApp bars = new DropApp(new Random() {
			@Override
			public int nextInt(int bound) {
				return 0;
			}
		});
		p.goHome();
		p.launch(bars);
		bars.start();
		eq("drop: a bar turns upright", true, bars.rotate());
		bars.drop();
		eq("drop: and stands four high in one column", true, bars.filled(5, 17) && bars.filled(5, 14) && !bars.filled(5, 13) && !bars.filled(4, 17) && !bars.filled(6, 17));
		int before = bars.fallen();
		for (int i = 0; i < 120; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		eq("drop: it falls by itself as time passes", true, bars.fallen() > before && bars.state() == DropApp.State.PLAYING);
		p.key(Key.P);
		eq("drop: P pauses", true, sim.textDrawn("Paused"));
	}
}

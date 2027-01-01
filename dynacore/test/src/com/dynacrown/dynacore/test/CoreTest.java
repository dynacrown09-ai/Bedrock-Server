package com.dynacrown.dynacore.test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import com.dynacrown.dynacore.api.DynaText;
import com.dynacrown.dynacore.core.Core;
import com.dynacrown.dynacore.core.ModFile;
import com.dynacrown.dynacore.core.Pack;
import com.dynacrown.dynacore.core.Settings;

/** Dyna's Core without a server around it. Run by {@code test/run.sh}. */
public final class CoreTest {
	private static int passed, failed;

	private static void eq(String what, Object expected, Object actual) {
		if (java.util.Objects.equals(expected, actual)) {
			passed++;
		} else {
			failed++;
			System.out.println("FAIL " + what + ": expected <" + expected + "> but got <" + actual + ">");
		}
	}

	private static void ok(String what, boolean ok) {
		eq(what, true, ok);
	}

	/** A pretended server. */
	private static final class Fake implements Core.Wire {
		final List<String> log = new ArrayList<>(), warnings = new ArrayList<>(), sent = new ArrayList<>(), offers = new ArrayList<>();
		final Set<String> in = new HashSet<>(), out = new HashSet<>();
		final Map<UUID, String> players = new LinkedHashMap<>();
		final Map<UUID, Set<String>> listening = new HashMap<>();
		final Map<UUID, double[]> places = new HashMap<>();
		final Map<UUID, String> addresses = new HashMap<>();
		final List<byte[]> packets = new ArrayList<>();

		UUID join(Core core, String name, String... channels) {
			UUID id = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
			players.put(id, name);
			listening.put(id, new HashSet<>(List.of(channels)));
			places.put(id, new double[] {0, 0});
			addresses.put(id, "play.example.org");
			core.joined(id, name);
			return id;
		}

		void leave(Core core, UUID id) {
			core.left(id);
			players.remove(id);
			listening.remove(id);
		}

		@Override
		public void open(String channel, boolean fromPlayers, boolean toPlayers) {
			if (fromPlayers) in.add(channel);
			if (toPlayers) out.add(channel);
		}

		@Override
		public boolean send(UUID player, String channel, byte[] data) {
			if (!listens(player, channel)) return false;
			String text = DynaText.read(data);
			sent.add(players.get(player) + " " + channel + " " + (text == null ? data.length + " bytes" : text));
			packets.add(data);
			return true;
		}

		@Override
		public boolean listens(UUID player, String channel) {
			return players.containsKey(player) && listening.get(player).contains(channel);
		}

		@Override
		public double distance(UUID a, UUID b) {
			double[] one = places.get(a), other = places.get(b);
			if (one == null || other == null || one[1] != other[1]) return -1;
			return Math.abs(one[0] - other[0]);
		}

		@Override
		public Collection<UUID> players() {
			return new ArrayList<>(players.keySet());
		}

		@Override
		public String name(UUID player) {
			return players.getOrDefault(player, "");
		}

		@Override
		public String address(UUID player) {
			return addresses.get(player);
		}

		@Override
		public void offer(UUID player, String url, byte[] hash, String prompt, boolean required) {
			offers.add(players.get(player) + " " + url + " " + hash.length + " " + required + " " + prompt);
		}

		@Override
		public void log(String text) {
			log.add(text);
		}

		@Override
		public void warn(String text) {
			warnings.add(text);
		}

		boolean logged(String part) {
			for (String s : log) if (s.contains(part)) return true;
			return false;
		}

		boolean warned(String part) {
			for (String s : warnings) if (s.contains(part)) return true;
			return false;
		}
	}

	private static Path classes;

	/** Writes a jar: the texts given as name and content, and the sample mod's classes when {@code code}. */
	private static void jar(Path file, boolean code, Object... entries) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			for (int i = 0; i < entries.length; i += 2) {
				zip.putNextEntry(new ZipEntry((String) entries[i]));
				zip.write(entries[i + 1] instanceof byte[] b ? b : ((String) entries[i + 1]).getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
			if (code) {
				List<Path> all;
				try (var walk = Files.walk(classes)) {
					all = walk.filter(Files::isRegularFile).toList();
				}
				for (Path p : all) {
					zip.putNextEntry(new ZipEntry(classes.relativize(p).toString().replace('\\', '/')));
					zip.write(Files.readAllBytes(p));
					zip.closeEntry();
				}
			}
		}
		// In one go, as a finished copy is.
		Files.write(file, bytes.toByteArray());
	}

	private static void ticks(Core core, int n) {
		for (int i = 0; i < n; i++) core.tick();
	}

	private static int freePort() throws IOException {
		try (ServerSocket s = new ServerSocket(0)) {
			return s.getLocalPort();
		}
	}

	private static final String SAMPLE = """
			{"id": "sample", "name": "Sample Mod", "version": "1.2.3", "server": "sample.EchoSide",
			 "channels": {"in": ["sample:up"], "out": ["sample:down"]},
			 "folders": ["clips", "deep/er"]}""";
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4, 5};

	public static void main(String[] args) throws Exception {
		classes = Path.of(args[0]).toAbsolutePath();
		Path tmp = Files.createTempDirectory("dynacore-test");
		text();
		files(tmp.resolve("files"));
		first(tmp.resolve("first"));
		relay(tmp.resolve("relay"));
		textures(tmp.resolve("textures"));
		hold(tmp.resolve("hold"));
		trouble(tmp.resolve("trouble"));
		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}

	private static void text() {
		for (String s : List.of("", "a", "{\"t\":\"hello\"}", "\u00e4\u20ac\uD83D\uDC51", "x".repeat(127), "x".repeat(128), "y".repeat(20_000), "z".repeat(600_000))) {
			eq("text: " + s.length() + " letters come back as they went", s, DynaText.read(DynaText.write(s)));
		}
		eq("text: 127 bytes have a length of one byte", 128, DynaText.write("x".repeat(127)).length);
		eq("text: 128 bytes have a length of two", 130, DynaText.write("x".repeat(128)).length);
		eq("text: the game's own way for \"hi\"", "[2, 104, 105]", java.util.Arrays.toString(DynaText.write("hi")));
		eq("text: nothing is no text", null, DynaText.read(new byte[0]));
		eq("text: a length that lies is no text", null, DynaText.read(new byte[] {5, 'a'}));
		eq("text: something after the text is no text", null, DynaText.read(new byte[] {1, 'a', 'b'}));
		eq("text: a length that never ends is no text", null, DynaText.read(new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80}));
	}

	private static String refused(Path jar) {
		try {
			ModFile.read(jar);
			return "taken";
		} catch (IOException e) {
			return e.getMessage();
		}
	}

	private static void files(Path dir) throws Exception {
		Files.createDirectories(dir);
		Path jar = dir.resolve("a.jar");
		jar(jar, false, ModFile.MANIFEST, SAMPLE, "assets/sample/textures/item/thing.png", PNG, "assets/sample/lang/en_us.json", "{}", "sample/Other.class", "x");
		ModFile f = ModFile.read(jar);
		eq("file: what the mod says of itself", "sample Sample Mod 1.2.3 sample.EchoSide [sample:up] [sample:down] [clips, deep/er] true 2",
				f.id + " " + f.name + " " + f.version + " " + f.server + " " + f.in + " " + f.out + " " + f.folders + " " + f.made + " " + f.assets);
		jar(jar, false, "fabric.mod.json", "{\"id\":\"plainmod\",\"name\":\"Plain \\u00a7cMod\\n\",\"version\":\"2.0\"}", "assets/plainmod/textures/a.png", PNG);
		f = ModFile.read(jar);
		eq("file: any Fabric mod is known by its fabric.mod.json, its name made plain", "plainmod|Plain cMod|2.0||false|1", f.id + "|" + f.name + "|" + f.version + "|" + f.server + "|" + f.made + "|" + f.assets);
		jar(jar, false, "readme.txt", "hello");
		ok("file: a jar that is no mod is refused (" + refused(jar) + ")", refused(jar).contains("not a mod"));
		Files.writeString(jar, "this is no jar at all");
		ok("file: a file that is no jar is refused (" + refused(jar) + ")", refused(jar).contains("not a jar"));
		String[][] bad = {
				{"{\"id\": \"Has Capitals\"}", "id"},
				{"{\"id\": \"../up\"}", "id"},
				{"{\"id\": \"m\", \"server\": \"not a class\"}", "class"},
				{"{\"id\": \"m\", \"channels\": {\"in\": [\"nocolon\"]}}", "name:path"},
				{"{\"id\": \"m\", \"channels\": {\"out\": [\"minecraft:register\"]}}", "game's own"},
				{"{\"id\": \"m\", \"folders\": [\"../../world\"]}", "plain name"},
				{"{\"id\": \"m\", \"folders\": [\"/etc\"]}", "plain name"},
				{"{\"id\": \"m\", \"folders\": [\"a/../../b\"]}", "plain name"},
				{"{\"id\": \"m\", \"folders\": [\"C:stuff\"]}", "plain name"},
				{"{\"id\": \"m\", \"relay\": [{\"channel\": \"Bad:Channel\"}]}", "name:path"},
				{"{\"id\": \"m\", \"channels\": {\"in\": [\"m:x\"]}, \"relay\": [\"m:x\"]}", "at once"},
				{"[1, 2]", "JSON object"},
				{"{\"id\": ", "cannot be read"},
		};
		for (String[] b : bad) {
			jar(jar, false, ModFile.MANIFEST, b[0]);
			ok("file: " + b[0] + " is refused (" + refused(jar) + ")", refused(jar).contains(b[1]));
		}
		jar(jar, false, ModFile.MANIFEST, "{\"id\": \"m\", \"relay\": [\"m:voice\", {\"channel\": \"m:near\", \"reach\": 24}]}");
		f = ModFile.read(jar);
		eq("file: relays, for everybody and within a reach", "[Relay[channel=m:voice, reach=0], Relay[channel=m:near, reach=24]] [m:voice, m:near]", f.relay + " " + f.channels());
		for (String name : List.of("assets/m/textures/a.png", "assets/m/models/item/a.json", "assets/m/sounds/x.ogg", "assets/m/sounds.json")) ok("pack: " + name + " belongs in it", Pack.wanted(name));
		for (String name : List.of("assets/../pack.mcmeta", "assets/m/Upper.png", "data/m/recipe.json", "pack.mcmeta", "assets/m/a b.png", "assets\\m\\a.png", "assets/m/", "assets//m/a.png", "fabric.mod.json", "com/x/A.class", "assets/m/icon.png", "assets/icon.png")) {
			ok("pack: " + name + " does not", !Pack.wanted(name));
		}
		eq("pack: what a game of today is told", "{\"pack\":{\"description\":\"d\",\"min_format\":75,\"max_format\":75}}", Pack.meta(75, "d"));
		eq("pack: what an older game is told", "{\"pack\":{\"description\":\"d\",\"pack_format\":46}}", Pack.meta(46, "d"));
	}

	private static void first(Path dir) throws Exception {
		Fake fake = new Fake();
		Path folder = dir.resolve("dynacore");
		Core core = new Core(folder, fake, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		ok("first start: the folder and dyna_mod in it are made", Files.isDirectory(folder.resolve("dyna_mod")) && Files.isDirectory(folder.resolve("data")) && Files.isDirectory(folder.resolve("pack")));
		ok("first start: with a note of what they are for and the settings", Files.readString(folder.resolve("README.txt")).contains("dyna_mod") && Files.readString(folder.resolve("config.properties")).contains("textures.port=8127"));
		ok("first start: the log says where mods go", fake.logged("First start") && fake.logged("No mod in"));
		eq("first start: no mod, no channel, no textures", "0 [] [] true", core.mods().size() + " " + fake.in + " " + fake.out + " " + (core.pack() == null));
		UUID early = fake.join(core, "Early", "sample:down");

		// A jar is put in while the server runs.
		Path jar = folder.resolve("dyna_mod").resolve("sample-1.2.3.jar");
		Files.write(jar, new byte[] {'P', 'K'});
		ticks(core, 100);
		jar(jar, true, ModFile.MANIFEST, SAMPLE);
		ticks(core, 100);
		eq("live: a jar that was still growing at the last look is not read yet", 0, core.mods().size());
		ticks(core, 100);
		eq("live: once it stands still it is taken in, without a restart", 1, core.mods().size());
		Core.Loaded mod = core.mods().iterator().next();
		Path data = folder.resolve("data").resolve("sample");
		eq("live: the mod's half for the server runs", "running", mod.state());
		ok("live: its folder and the folders it asked for are made", Files.isDirectory(data.resolve("clips")) && Files.isDirectory(data.resolve("deep").resolve("er")) && data.equals(mod.folder()));
		ok("live: with a note of whose they are", Files.readString(data.resolve("about.txt")).contains("Sample Mod 1.2.3") && Files.readString(data.resolve("about.txt")).contains("sample:up, sample:down"));
		eq("live: the mod was started in its folder", "sample", Files.readString(data.resolve("started.txt")));
		eq("live: its channels are open, each its own way", "[sample:up] [sample:down]", fake.in + " " + fake.out);
		ok("live: the mod writes to the log under its name", fake.logged("[Sample Mod] the echo is up") && fake.logged("Sample Mod 1.2.3 is running"));
		ok("live: a player who was on already is told to the mod", Files.exists(data.resolve("joined-Early.txt")));
		ticks(core, 10);
		eq("live: and their game, which has the mod, is greeted", List.of("Early sample:down hello true"), fake.sent);

		// Players.
		fake.sent.clear();
		UUID alex = fake.join(core, "Alex", "sample:down");
		UUID bare = fake.join(core, "Bare");
		ok("players: the mod hears of both", Files.exists(data.resolve("joined-Alex.txt")) && Files.exists(data.resolve("joined-Bare.txt")));
		core.registered(alex, "sample:down");
		ticks(core, 20);
		eq("players: the one whose game has the mod is greeted, once", List.of("Alex sample:down hello true"), fake.sent);
		eq("players: the mod knows who has it", "2 true false", mod.players() + " " + mod.has(alex) + " " + mod.has(bare));
		fake.sent.clear();
		core.received(alex, "sample:up", DynaText.write("video and audio"));
		eq("packets: what a player's game sends reaches the mod, and its answer the player", List.of("Alex sample:down oidua dna oediv"), fake.sent);
		fake.sent.clear();
		core.received(bare, "sample:up", DynaText.write("abc"));
		eq("packets: nothing is sent to a game that does not listen", List.of(), fake.sent);
		core.received(alex, "sample:up", DynaText.write("wrong"));
		ok("packets: a mod cannot send on a channel that is not its own", fake.logged("sent on another's channel: false"));
		core.received(alex, "nobody:up", DynaText.write("abc"));
		core.received(alex, "sample:up", DynaText.write("boom"));
		ok("packets: a mod that stumbles over a packet is written down, and the server goes on", fake.warned("stumbled while reading a packet") && fake.warned("the echo broke"));
		fake.sent.clear();
		core.received(alex, "sample:up", DynaText.write("still here"));
		eq("packets: and it still works after", List.of("Alex sample:down ereh llits"), fake.sent);
		eq("packets: more than the game carries is not sent", false, mod.send(alex, "sample:down", new byte[Core.MAX_PACKET + 1]));
		ok("packets: the largest the game carries is", mod.send(alex, "sample:down", new byte[Core.MAX_PACKET]));
		fake.leave(core, alex);
		eq("players: who left does not have the mod any more", "1 false", mod.players() + " " + mod.has(alex));
		ok("players: and the mod heard it", fake.logged("left " + alex));

		ok("console: the list names the mod, how it does and who has it", String.join("\n", core.status()).contains("Sample Mod 1.2.3 (sample): running; 1 player(s) have it"));

		// A second jar of the same mod, a changed jar, a removed jar.
		jar(folder.resolve("dyna_mod").resolve("sample-copy.jar"), true, ModFile.MANIFEST, SAMPLE);
		ticks(core, 200);
		ok("live: a second jar of the same mod is not taken in", core.mods().size() == 1 && fake.warned("sample-copy.jar is not taken in: the mod \"sample\" is there already"));
		jar(jar, true, ModFile.MANIFEST, SAMPLE.replace("1.2.3", "1.2.4 and longer"));
		ticks(core, 200);
		ok("live: a changed jar needs a restart, and the log says so once", fake.warnings.stream().filter(w -> w.contains("sample-1.2.3.jar was changed")).count() == 1 && mod.file.version.equals("1.2.3"));
		Files.delete(folder.resolve("dyna_mod").resolve("sample-copy.jar"));
		Files.delete(jar);
		ticks(core, 200);
		ok("live: a jar taken out runs until the restart, and its folder stays", fake.warned("sample-1.2.3.jar was taken out") && core.mods().size() == 1 && Files.exists(data.resolve("started.txt")));
		fake.sent.clear();
		core.received(early, "sample:up", DynaText.write("on"));
		eq("live: it still answers", List.of("Early sample:down no"), fake.sent);

		core.stop();
		ok("stop: the mod is told, and writes its last things down", Files.exists(data.resolve("stopped.txt")) && Integer.parseInt(Files.readString(data.resolve("stopped.txt"))) > 500);
		int before = fake.sent.size();
		core.tick();
		core.received(early, "sample:up", DynaText.write("late"));
		eq("stop: after it nothing is done", before, fake.sent.size());

		// The next start of the server: the jar is there from the first moment.
		jar(jar, true, ModFile.MANIFEST, SAMPLE);
		Fake again = new Fake();
		core = new Core(folder, again, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		ok("restart: the mod runs at once, in the same folder", core.mods().size() == 1 && core.mods().iterator().next().state().equals("running") && !again.logged("First start"));
		eq("restart: nothing in its folder was lost", "sample", Files.readString(data.resolve("started.txt")));
		eq("restart: reading the settings again finds nothing new", "settings read again; 0 new mod(s), 1 in all", core.reload());
		core.stop();
	}

	private static void relay(Path dir) throws Exception {
		Fake fake = new Fake();
		Path folder = dir.resolve("dynacore");
		Files.createDirectories(folder.resolve("dyna_mod"));
		Files.writeString(folder.resolve("config.properties"), "relay.bytes-per-second=5000\ntextures.port=0\n");
		jar(folder.resolve("dyna_mod").resolve("talk.jar"), false, ModFile.MANIFEST,
				"{\"id\": \"talk\", \"name\": \"Talk\", \"version\": \"1\", \"relay\": [\"talk:all\", {\"channel\": \"talk:near\", \"reach\": 10}]}");
		Core core = new Core(folder, fake, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		Core.Loaded mod = core.mods().iterator().next();
		eq("relay: a mod without a half of its own only has its packets passed on", "passing its packets between players", mod.state());
		eq("relay: its channels are open both ways", "[talk:all, talk:near] [talk:all, talk:near]", new java.util.TreeSet<>(fake.in) + " " + new java.util.TreeSet<>(fake.out));
		UUID a = fake.join(core, "A", "talk:all", "talk:near"), b = fake.join(core, "B", "talk:all", "talk:near"), c = fake.join(core, "C", "talk:all", "talk:near"),
				d = fake.join(core, "D");
		fake.places.put(b, new double[] {8, 0});
		fake.places.put(c, new double[] {30, 0});
		ticks(core, 10);
		eq("relay: who has the mod is known without a half on the server", 3, mod.players());
		byte[] voice = {1, 2, 3, 4, 5};
		core.received(a, "talk:all", voice);
		eq("relay: what one sends reaches every other player who has the mod, not the sender, not those without", List.of("B talk:all 21 bytes", "C talk:all 21 bytes"), fake.sent);
		byte[] got = fake.packets.get(0);
		java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(got);
		ok("relay: each gets who it is from, then what was sent", new UUID(buf.getLong(), buf.getLong()).equals(a) && java.util.Arrays.equals(voice, java.util.Arrays.copyOfRange(got, 16, got.length)));
		fake.sent.clear();
		core.received(a, "talk:near", voice);
		eq("relay: with a reach, only those near", List.of("B talk:near 21 bytes"), fake.sent);
		fake.places.put(b, new double[] {8, 1});
		fake.sent.clear();
		core.received(a, "talk:near", voice);
		eq("relay: and nobody in another world", List.of(), fake.sent);
		core.received(d, "talk:all", voice);
		eq("relay: without a reach, another world is no bar", List.of("A talk:all 21 bytes", "B talk:all 21 bytes", "C talk:all 21 bytes"), fake.sent);
		// One second's worth and no more.
		fake.sent.clear();
		ticks(core, 20);
		for (int i = 0; i < 10; i++) core.received(a, "talk:all", new byte[1000]);
		eq("relay: more than a player may send in a second is dropped", 10, fake.sent.size());
		ticks(core, 20);
		core.received(a, "talk:all", new byte[1000]);
		eq("relay: the next second it goes on", 12, fake.sent.size());
		fake.sent.clear();
		core.received(b, "talk:all", new byte[Core.MAX_PACKET]);
		eq("relay: a packet that would be too large with its sender before it is not passed on", 0, fake.sent.size());
		core.stop();
	}

	private static void textures(Path dir) throws Exception {
		Fake fake = new Fake();
		Path folder = dir.resolve("dynacore");
		Files.createDirectories(folder.resolve("dyna_mod"));
		int port = freePort();
		Files.writeString(folder.resolve("config.properties"), "textures.port=" + port + "\nmods.scan-seconds=1\n");
		jar(folder.resolve("dyna_mod").resolve("a-sample.jar"), true, ModFile.MANIFEST, SAMPLE,
				"assets/sample/textures/item/thing.png", PNG, "assets/sample/items/thing.json", "{\"model\":{}}", "assets/sample/Bad Name.png", PNG, "data/sample/x.json", "{}");
		jar(folder.resolve("dyna_mod").resolve("b-plain.jar"), false, "fabric.mod.json", "{\"id\":\"plainmod\",\"name\":\"Plain Mod\",\"version\":\"2.0\"}",
				"assets/plainmod/textures/block/b.png", PNG, "assets/sample/textures/item/thing.png", new byte[] {9, 9});
		Core core = new Core(folder, fake, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		eq("textures: both mods are taken in, the plain Fabric mod with a folder only", "[running, a folder and its textures]", core.mods().stream().map(Core.Loaded::state).toList().toString());
		ok("textures: the plain mod has its folder, and the log says its own half cannot run", Files.isDirectory(folder.resolve("data").resolve("plainmod")) && fake.logged("Plain Mod 2.0 (b-plain.jar) has no dyna.mod.json"));
		Pack pack = core.pack();
		ok("textures: the mods' textures are one pack in the folder pack", pack != null && pack.file.getParent().equals(folder.resolve("pack")) && pack.name.matches("dyna-textures-[0-9a-f]{8}\\.zip"));
		Map<String, byte[]> inside = new java.util.TreeMap<>();
		try (ZipFile zip = new ZipFile(pack.file.toFile())) {
			for (var e = zip.entries(); e.hasMoreElements();) {
				ZipEntry entry = e.nextElement();
				try (InputStream in = zip.getInputStream(entry)) {
					inside.put(entry.getName(), in.readAllBytes());
				}
			}
		}
		eq("textures: it holds what is under assets, and what the game needs to take it as a pack", "[assets/plainmod/textures/block/b.png, assets/sample/items/thing.json, assets/sample/textures/item/thing.png, pack.mcmeta]", inside.keySet().toString());
		ok("textures: a file two mods have is the first mod's", java.util.Arrays.equals(PNG, inside.get("assets/sample/textures/item/thing.png")) && fake.warned("is in more than one mod"));
		ok("textures: the pack says which game it is for", new String(inside.get("pack.mcmeta"), StandardCharsets.UTF_8).contains("\"min_format\":75"));
		eq("textures: the count and the hash are the file's", "3 " + hex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(pack.file))), pack.files + " " + pack.hash);
		ok("textures: the log says where they are handed out", fake.logged("handed out on port " + port));

		// Over the web, as the game fetches it.
		HttpURLConnection get = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/" + pack.name).toURL().openConnection();
		byte[] body;
		try (InputStream in = get.getInputStream()) {
			body = in.readAllBytes();
		}
		ok("web: the pack comes as it is on the disk", get.getResponseCode() == 200 && java.util.Arrays.equals(body, Files.readAllBytes(pack.file)) && "application/zip".equals(get.getContentType()));
		for (String path : List.of("/", "/config.properties", "/../config.properties", "/dyna-textures-00000000.zip", "/" + pack.name + "/x", "/%2e%2e/config.properties")) {
			HttpURLConnection no = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
			eq("web: " + path + " is not found", 404, no.getResponseCode());
		}
		HttpURLConnection post = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/" + pack.name).toURL().openConnection();
		post.setRequestMethod("POST");
		eq("web: the pack can only be fetched", 404, post.getResponseCode());
		eq("web: it counts what it handed out", 1, core.texturesServed());

		// Who is asked.
		UUID has = fake.join(core, "HasBoth", "sample:down");
		UUID none = fake.join(core, "HasNone");
		ticks(core, 59);
		eq("offer: nobody is asked in the first moments", List.of(), fake.offers);
		ticks(core, 2);
		eq("offer: then every player who lacks a mod with textures is asked, by the address they joined with (a plain mod cannot say who has it)", 2, fake.offers.size());
		ok("offer: with the address, the hash and words that name the mods (" + fake.offers + ")",
				fake.offers.contains("HasNone http://play.example.org:" + port + "/" + pack.name + " 20 false This server uses Sample Mod, Plain Mod. These textures make their things look right. (Dyna's Core)"));
		ticks(core, 200);
		eq("offer: once", 2, fake.offers.size());
		fake.addresses.put(none, "evil.example.org/\"><x");
		eq("offer: an address that is no name of a server is not used", true, core.offer(none) != null && core.offer(none).contains("no address"));
		fake.addresses.put(none, "Play.Example.org.");
		eq("offer: a name as some games send it", "http://Play.Example.org:" + port + "/" + pack.name, core.texturesUrl(none));
		fake.addresses.put(none, null);
		eq("offer: unknown address, nothing offered", null, core.texturesUrl(none));
		String[][] hosts = {{"play.example.org", "play.example.org"}, {"play.example.org:25565", "play.example.org"}, {"10.0.0.7", "10.0.0.7"}, {"::1", "[::1]"},
				{"fe80::1:2", "[fe80::1:2]"}, {"[::1]", "[::1]"}, {" mc.example.org. ", "mc.example.org"}, {"", null}, {"a b", null}, {"x/y", null}, {"host:port", null},
				{"127.0.0.1\u0000FML", null}, {null, null}};
		for (String[] h : hosts) eq("offer: the address \"" + (h[0] == null ? "null" : h[0].replace('\u0000', '?')) + "\" in a web address", h[1], Core.host(h[0]));
		core.stop();
		try {
			URI.create("http://127.0.0.1:" + port + "/" + pack.name).toURL().openConnection().getInputStream().close();
			ok("web: stopped with the server", false);
		} catch (IOException e) {
			ok("web: stopped with the server", true);
		}

		// Only the mod every player has: nobody is asked. And the same jars give the same pack.
		Files.delete(folder.resolve("dyna_mod").resolve("b-plain.jar"));
		Files.writeString(folder.resolve("config.properties"), "textures.port=" + port + "\ntextures.address=mc.dyna.example\n");
		Fake two = new Fake();
		core = new Core(folder, two, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		String hash = core.pack().hash;
		ok("textures: another set of mods is another pack, and the old one is gone", !hash.equals(pack.hash) && !Files.exists(pack.file) && Files.exists(core.pack().file));
		has = two.join(core, "HasIt", "sample:down");
		none = two.join(core, "HasNone");
		ticks(core, 80);
		eq("offer: a player whose game has the mod is not asked; the address from the settings is used",
				List.of("HasNone http://mc.dyna.example:" + port + "/" + core.pack().name + " 20 false This server uses Sample Mod. These textures make its things look right. (Dyna's Core)"), two.offers);
		core.stop();
		core = new Core(folder, new Fake(), CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		eq("textures: the same jars give the same pack, so a game that has it does not fetch it again", hash, core.pack().hash);
		core.stop();

		// Elsewhere on the web, and not at all.
		Files.writeString(folder.resolve("config.properties"), "textures.url=https://cdn.example.org/pack.zip\ntextures.required=true\n");
		Fake three = new Fake();
		core = new Core(folder, three, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		none = three.join(core, "HasNone");
		ticks(core, 80);
		ok("offer: from an address of the owner's own, and required when the owner says so", core.texturesPort() == 0 && three.offers.size() == 1 && three.offers.get(0).startsWith("HasNone https://cdn.example.org/pack.zip 20 true"));
		core.stop();
		Files.writeString(folder.resolve("config.properties"), "textures.offer=false\n");
		Fake four = new Fake();
		core = new Core(folder, four, CoreTest.class.getClassLoader(), 75, "1.0.0");
		core.start();
		four.join(core, "HasNone");
		ticks(core, 80);
		ok("offer: switched off, nobody is asked and nothing is handed out, but the pack is there", four.offers.isEmpty() && core.texturesPort() == 0 && core.pack() != null);
		core.stop();

		// A port that is taken.
		try (ServerSocket taken = new ServerSocket(0)) {
			Files.writeString(folder.resolve("config.properties"), "textures.port=" + taken.getLocalPort() + "\n");
			Fake five = new Fake();
			core = new Core(folder, five, CoreTest.class.getClassLoader(), 75, "1.0.0");
			core.start();
			five.join(core, "HasNone");
			ticks(core, 80);
			ok("offer: a port that cannot be opened is said in the log, with what to do, and the mods run all the same",
					five.warned("cannot be handed out on port " + taken.getLocalPort()) && five.warned("textures.url") && five.offers.isEmpty() && core.mods().iterator().next().state().equals("running"));
			core.stop();
		}
	}

	/** A mod at the door (a sign-in) holds players back: the other mods do not hear them until it lets them go. */
	private static void hold(Path dir) throws Exception {
		Fake fake = new Fake();
		Path folder = dir.resolve("dynacore");
		Path mods = folder.resolve("dyna_mod");
		Files.createDirectories(mods);
		int port = freePort();
		Files.writeString(folder.resolve("config.properties"), "textures.port=" + port + "\n");
		jar(mods.resolve("a-sample.jar"), true, ModFile.MANIFEST, SAMPLE, "assets/sample/textures/item/thing.png", PNG);
		jar(mods.resolve("b-gate.jar"), true, ModFile.MANIFEST,
				"{\"id\": \"gate\", \"name\": \"Gate\", \"version\": \"1\", \"server\": \"sample.GateSide\", \"channels\": {\"in\": [\"gate:up\"], \"out\": [\"gate:down\"]}, \"textures\": false}",
				"assets/gate/icon.png", PNG, "assets/gate/textures/gui/background.png", PNG);
		jar(mods.resolve("c-talk.jar"), false, ModFile.MANIFEST, "{\"id\": \"talk\", \"name\": \"Talk\", \"version\": \"1\", \"relay\": [\"talk:all\"]}");
		Core core = new Core(folder, fake, CoreTest.class.getClassLoader(), 75, "1.1.0");
		core.start();
		eq("hold: three mods run side by side", "[running, running, passing its packets between players]", core.mods().stream().map(Core.Loaded::state).toList().toString());
		ok("hold: a mod can say its textures are of no use without it (and an icon for the list of mods is none): only the other mod's are in the pack",
				core.pack() != null && core.pack().files == 1 && core.mods().stream().filter(m -> m.file.assets > 0).count() == 1);
		UUID free = fake.join(core, "Free", "sample:down", "talk:all");
		UUID bare = fake.join(core, "FreeAndBare");
		UUID held = fake.join(core, "Held", "talk:all");
		ticks(core, 10);
		ok("hold: the mod at the door holds who it wants, and nobody else", core.held(held) && !core.held(free) && !core.held(bare));
		ok("hold: the console's list says so", core.status().stream().anyMatch(l -> l.contains("Gate") && l.contains("it holds 1 player(s) back")));
		fake.sent.clear();
		core.received(held, "sample:up", DynaText.write("abc"));
		eq("hold: another mod does not hear a player who is held back", List.of(), fake.sent);
		core.received(held, "talk:all", new byte[] {1, 2, 3});
		eq("hold: nothing of theirs is passed on to other players", List.of(), fake.sent);
		core.received(free, "talk:all", new byte[] {1, 2, 3});
		eq("hold: and nothing of the others is passed on to them", List.of(), fake.sent);
		core.received(free, "sample:up", DynaText.write("abc"));
		eq("hold: a player who is not held is heard as ever", List.of("Free sample:down cba"), fake.sent);
		ticks(core, 200);
		eq("hold: of the two who lack the textures, only the one who is not held is offered them (" + fake.offers + ")", true, fake.offers.size() == 1 && fake.offers.get(0).startsWith("FreeAndBare "));
		// The mod that holds them hears them, and lets them go.
		core.received(held, "gate:up", DynaText.write("knock"));
		ok("hold: the mod that holds a player does hear them", fake.logged("[Gate] the gate heard knock") && core.held(held));
		core.received(held, "gate:up", DynaText.write("open"));
		ok("hold: it lets them go", !core.held(held));
		fake.sent.clear();
		core.received(held, "sample:up", DynaText.write("xyz"));
		core.received(held, "talk:all", new byte[] {1, 2, 3});
		core.received(free, "talk:all", new byte[] {1, 2, 3});
		eq("hold: from then on the other mods hear them, and packets pass both ways", List.of("Free talk:all 19 bytes", "Held talk:all 19 bytes"), fake.sent);
		eq("hold: the textures are not offered in the same moment", 1, fake.offers.size());
		ticks(core, 30);
		ok("hold: but soon after (" + fake.offers + ")", fake.offers.size() == 2 && fake.offers.get(1).startsWith("Held "));
		// Held again (a /logout), and gone while held: nothing of the hold stays.
		core.received(held, "gate:up", DynaText.write("shut"));
		ok("hold: a mod can hold a player again", core.held(held));
		fake.leave(core, held);
		ok("hold: it ends when the player leaves", !core.held(held));
		held = fake.join(core, "Held", "talk:all");
		ok("hold: and starts anew when they come back", core.held(held));
		// The mod at the door is taken away: nobody stays held by a mod that is not there.
		core.stop();
		ok("hold: nothing is held once the core has stopped", !core.held(held));
	}

	private static String hex(byte[] b) {
		StringBuilder s = new StringBuilder();
		for (byte x : b) s.append(String.format("%02x", x));
		return s.toString();
	}

	private static void trouble(Path dir) throws Exception {
		Fake fake = new Fake();
		Path folder = dir.resolve("dynacore");
		Path mods = folder.resolve("dyna_mod");
		Files.createDirectories(mods);
		Files.writeString(folder.resolve("config.properties"), "textures.port=99999\nrelay.bytes-per-second=many\ntextures.url=ftp://x\ntextures.address=a b\n");
		jar(mods.resolve("1-broken.jar"), true, ModFile.MANIFEST, "{\"id\": \"broken\", \"name\": \"Broken\", \"server\": \"sample.BrokenSide\", \"folders\": [\"kept\"]}");
		jar(mods.resolve("2-stumbler.jar"), true, ModFile.MANIFEST, "{\"id\": \"stumbler\", \"name\": \"Stumbler\", \"server\": \"sample.BrokenSide\"}");
		jar(mods.resolve("3-none.jar"), true, ModFile.MANIFEST, "{\"id\": \"none\", \"name\": \"None\", \"server\": \"sample.NotASide\"}");
		jar(mods.resolve("4-missing.jar"), false, ModFile.MANIFEST, "{\"id\": \"missing\", \"name\": \"Missing\", \"server\": \"sample.Nowhere\"}");
		jar(mods.resolve("5-good.jar"), true, ModFile.MANIFEST, SAMPLE);
		jar(mods.resolve("6-thief.jar"), false, ModFile.MANIFEST, "{\"id\": \"thief\", \"channels\": {\"in\": [\"sample:up\"]}}");
		Files.writeString(mods.resolve("7-junk.jar"), "junk");
		Files.writeString(mods.resolve("notes.txt"), "not a jar, not looked at");
		Files.createDirectories(mods.resolve("folder.jar"));
		Core core = new Core(folder, fake, CoreTest.class.getClassLoader(), 0, "1.0.0");
		core.start();
		Settings s = core.settings();
		ok("settings: what cannot be is said, and the usual is used", s.port == 8127 && s.relayBytes == 400_000 && s.url.isEmpty() && s.address.isEmpty()
				&& fake.warned("textures.port") && fake.warned("relay.bytes-per-second") && fake.warned("textures.url") && fake.warned("textures.address"));
		Map<String, String> states = new LinkedHashMap<>();
		for (Core.Loaded m : core.mods()) states.put(m.id(), m.state().replaceAll(":.*", ""));
		eq("trouble: each mod for itself: the good one runs whatever the others do", "{broken=failed, stumbler=running, none=failed, missing=failed, sample=running}", states.toString());
		ok("trouble: a mod that cannot start keeps its folder", Files.isDirectory(folder.resolve("data").resolve("broken").resolve("kept")) && fake.warned("no luck today") && fake.warned("Broken does not run on this server"));
		ok("trouble: a class that is no half of a mod is said", fake.warned("does not implement"));
		ok("trouble: a class that is not in the jar is said", fake.warned("ClassNotFoundException"));
		ok("trouble: a mod that wants another's channel is not taken in", fake.warned("6-thief.jar is not taken in: its channel sample:up belongs to Sample Mod already"));
		ok("trouble: a file that is no jar is said, what is not called .jar is left alone", fake.warned("7-junk.jar is not taken in") && !fake.warnings.toString().contains("notes.txt") && !fake.warnings.toString().contains("folder.jar"));
		int before = fake.warnings.size();
		ticks(core, 400);
		long tripped = fake.warnings.stream().filter(w -> w.contains("stumbled while ticking")).count();
		ok("trouble: a mod that stumbles at every tick fills no log (" + tripped + " lines of it, " + (fake.warnings.size() - before) + " in all)", tripped == 5 && fake.warnings.size() - before < 45);
		UUID p = fake.join(core, "P", "sample:down");
		ticks(core, 10);
		fake.sent.clear();
		core.received(p, "sample:up", DynaText.write("ok"));
		eq("trouble: and the good mod works beside it", List.of("P sample:down ko"), fake.sent);
		// A refused jar that is replaced by a good one is looked at again.
		jar(mods.resolve("7-junk.jar"), false, ModFile.MANIFEST, "{\"id\": \"fixed\", \"name\": \"Fixed\"}");
		ticks(core, 300);
		ok("trouble: a refused jar that is put right is taken in", core.mods().stream().anyMatch(m -> m.id().equals("fixed")));
		eq("textures: a server that cannot say its number still gets a pack description", "{\"pack\":{\"description\":\"d\",\"min_format\":65,\"max_format\":9999}}", Pack.meta(0, "d"));
		core.stop();
	}
}

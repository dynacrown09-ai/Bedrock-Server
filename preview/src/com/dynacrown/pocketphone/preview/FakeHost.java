package com.dynacrown.pocketphone.preview;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Social;

/**
 * Pretend game for the preview. The world data is made up, but messages go through the real
 * server-side code ({@link PhoneServer}), with a few scripted players answering.
 */
final class FakeHost implements Host {
	static final String ME = "00000000-0000-0000-0000-000000000001";
	/** Whether the player is an admin of the pretended server: their camera films a minute. */
	boolean admin;
	static final String ALEX = "00000000-0000-0000-0000-000000000002";
	static final String STEVE = "00000000-0000-0000-0000-000000000003";
	static final String MINA = "00000000-0000-0000-0000-000000000004";
	static final String OLD = "00000000-0000-0000-0000-000000000005";

	private record Later(long at, Runnable run) {
	}

	/** A pretend creature: it wanders round a spot near where the player started. */
	private static final class Wanderer {
		final String type;
		final String name;
		final boolean hostile;
		final double ax, az, reach, pace, phase, dy;

		Wanderer(String type, String name, boolean hostile, double ax, double az, double reach, double pace, double phase, double dy) {
			this.type = type;
			this.name = name;
			this.hostile = hostile;
			this.ax = ax;
			this.az = az;
			this.reach = reach;
			this.pace = pace;
			this.phase = phase;
			this.dy = dy;
		}
	}

	private static final Wanderer[] CREATURES = {
		new Wanderer("minecraft:cow", "Cow", false, 9, 6, 3, 0.011, 0.4, 0),
		new Wanderer("minecraft:cow", "Cow", false, 12, 9, 2.5, 0.009, 2.1, 0),
		new Wanderer("minecraft:sheep", "Sheep", false, -14, 5, 4, 0.012, 1.2, 0),
		new Wanderer("minecraft:sheep", "Sheep", false, -18, 9, 3, 0.008, 3.3, 1),
		new Wanderer("minecraft:sheep", "Sheep", false, -11, 12, 3, 0.010, 5.0, 0),
		new Wanderer("minecraft:chicken", "Chicken", false, 4, -7, 2, 0.02, 0.9, 0),
		new Wanderer("minecraft:pig", "Pig", false, 21, -16, 4, 0.01, 2.6, -1),
		new Wanderer("minecraft:villager", "Villager", false, -27, -30, 5, 0.007, 4.2, 2),
		new Wanderer("minecraft:zombie", "Zombie", true, -6, -21, 5, 0.013, 0.2, -3),
		new Wanderer("minecraft:skeleton", "Skeleton", true, 24, 19, 6, 0.011, 1.7, 4),
		new Wanderer("minecraft:creeper", "Creeper", true, 5, 17, 4, 0.009, 3.9, 0),
		new Wanderer("minecraft:spider", "Spider", true, -38, 22, 7, 0.014, 5.5, -6),
		new Wanderer("minecraft:enderman", "Enderman", true, 44, -31, 6, 0.006, 2.9, 1),
	};

	private static final String[] REPLIES = {
		"ok!", "on my way", "haha nice", "where are you?", "bring some torches", "found diamonds at y -58",
		"brb, creeper", "meet at spawn?", "sure", "sounds good",
	};

	final Path dir;
	final List<String> events = new ArrayList<>();
	private final Deque<String> inbox = new ArrayDeque<>();
	private final List<Later> later = new ArrayList<>();
	private final List<String> photos = new ArrayList<>();
	final PhoneServer book;
	/** The land the pretend player walks through; the page draws the same one behind the phone. */
	final World world = new World();
	/** Photos taken in the preview: what the camera saw, {@link #SHOT_W} by {@link #SHOT_H}. */
	private final Map<String, int[]> shots = new java.util.HashMap<>();
	/** Photos the camera took here: upright, the whole of what the screen showed. */
	private final Map<String, int[]> tall = new java.util.HashMap<>();
	/** A photo is kept four times as fine as the screen counts, each way. */
	private static final int TALL_W = 504, TALL_H = 896;
	private final Map<String, int[]> cutPhotos = new java.util.HashMap<>();
	private static final int SHOT_W = 116;
	private static final int SHOT_H = 72;
	/** Blocks walked and degrees turned in one tick while {@link #moving}. */
	static final double PACE = 0.16;
	static final double TURN = 0.3;
	private long skew;
	private boolean seeding = true;
	private int replyIdx;
	private int photoSeq = 4;
	private int postSeq;

	long clock = 1000 + 24000L * 11;
	boolean rain;
	boolean thunder;
	String dim = "minecraft:overworld";
	double px = 128.5, py = 71, pz = -342.5;
	float yawDeg = 205;
	int foodLevel = 17;
	float hp = 18;
	boolean moving = true;
	boolean serverMod = true;
	long tick;
	/** Where the pretend creatures live: around the spot the player started from. */
	private final double homeX = px, homeY = py, homeZ = pz;
	/** A zombie that walks up to the player when {@link #lurk()} is called; -1 when it is not about. */
	private long lurkFrom = -1;
	/** For the tests: none of the creatures that live here, only the visitor of {@link #lurk()}. */
	boolean emptyWorld;
	/** When not negative, the time the phone sees; lets tests and screenshots control game time. */
	long manualNow = -1;
	/** Set by the phone; the preview window reacts to them. */
	boolean wantClose;
	boolean wantOpen;
	boolean photoRequested;
	boolean photoSelfie;
	String alertTitle;
	String alertBody;
	int alertTicks;

	/** Faces of 8 by 8 pixels, as on a skin: a letter stands for a colour. */
	private static int[] faceOf(String art, Object... palette) {
		int[] px = new int[64];
		String rows = art.replace(" ", "");
		for (int i = 0; i < 64; i++) {
			char c = rows.charAt(i);
			for (int k = 0; k < palette.length; k += 2) {
				if ((char) palette[k] == c) px[i] = (int) palette[k + 1];
			}
		}
		return px;
	}

	/** Our own: the crown on blue. */
	static final int[] MY_FACE = faceOf("YBYRRYBY YYYYYYYY BBBBBBBB LLLLLLLL LLLLLLLL BBLLLLBB BBBBBBBB BBBBBBBB",
			'Y', 0xEDB508, 'B', 0x0428FF, 'R', 0xED0808, 'L', 0x0486FF);
	private static final int[] STEVE_FACE = faceOf("HHHHHHHH HHHHHHHH HSSSSSSH SSSSSSSS SWESSEWS SSSNNSSS SSBMMBSS SSBBBBSS",
			'H', 0x2F1F0F, 'S', 0xB58D6E, 'W', 0xFFFFFF, 'E', 0x523D89, 'N', 0x6A4030, 'B', 0x41210C, 'M', 0x77422D);
	private static final int[] ALEX_FACE = faceOf("OOOOOOOO OOOOOOSO OSSSSSSO OSSSSSSS SWGSSGWS SSSSSSSS SSSPPSSS SSSSSSSS",
			'O', 0xE0863B, 'S', 0xF2D2B4, 'W', 0xFFFFFF, 'G', 0x2E7D32, 'P', 0xD9A08A);
	private static final int[] MINA_FACE = faceOf("VVVVVVVV VVVVVVVV VSSSSSSV VSSSSSSV SWKSSKWS SSSSSSSS SSSRRSSS VSSSSSSV",
			'V', 0x7B3FD1, 'S', 0xE8B998, 'W', 0xFFFFFF, 'K', 0x2B2B2B, 'R', 0xC0504D);

	/** False: the phone counts as signed in to Dyna Cloud from the start, as the checks want it. */
	private final boolean signInFirst;
	/** The face the game would read from our skin; null while it is not known. */
	int[] myFace = MY_FACE;

	@Override
	public int[] skinFace() {
		return myFace;
	}

	/** What the players of the pretend server carry. */
	final FakePockets pockets = new FakePockets();

	FakeHost(Path dir) {
		this(dir, false);
	}

	/** With {@code signInFirst}, the phone starts as a new one does: it has to sign in to Dyna Cloud. */
	FakeHost(Path dir, boolean signInFirst) {
		this.dir = dir;
		this.signInFirst = signInFirst;
		book = new PhoneServer(this::deliver, () -> nowMillis() + skew, this::btNear, pockets, doors);
		book.join(ME, "Dynacrown");
		book.join(ALEX, "Alex");
		book.join(STEVE, "Steve");
		book.join(MINA, "Mina_Builds");
		book.join(OLD, "RedstoneRob");
		// The scripted players need no password: the pretend server speaks for them. We are let in
		// too while the history is made up; a phone that has to sign in is shown the door again below.
		for (String who : new String[] {ME, ALEX, STEVE, MINA, OLD}) book.cloud.admit(who);
		book.cloud.face(ALEX, ALEX_FACE);
		book.cloud.face(STEVE, STEVE_FACE);
		book.cloud.face(MINA, MINA_FACE);
		// Some history, so the app is not empty.
		seed(ALEX, ME, "hey, are you on?", -3 * 3600_000L);
		seed(ME, ALEX, "yes! building the bridge", -3 * 3600_000L + 60_000);
		seed(ALEX, ME, "nice, I found a village. sharing it", -3 * 3600_000L + 120_000);
		seed(ALEX, ME, Protocol.LOCATION_PREFIX + "412,68,-120,minecraft:overworld,Village", -3 * 3600_000L + 130_000);
		seed(ME, ALEX, "saved, thanks", -3 * 3600_000L + 200_000);
		seed(ALEX, ME, "bring some wood when you come over, the blacksmith chest was empty", -40 * 60_000L);
		seed(OLD, ME, "the iron farm is done", -2 * 86400_000L);
		seed(ME, OLD, "amazing, thank you", -2 * 86400_000L + 60_000);
		seed(STEVE, ME, "want to go mining later?", -5 * 60_000L);
		// DynaBook: a few posts, one friend, one request waiting.
		social(ALEX, -26 * 3600_000L, Protocol.DB_FRIEND, "to", ME, "op", "add");
		social(ME, -25 * 3600_000L, Protocol.DB_FRIEND, "to", ALEX, "op", "accept");
		social(MINA, -2 * 3600_000L, Protocol.DB_FRIEND, "to", ME, "op", "add");
		social(OLD, -50 * 3600_000L, Protocol.DB_POST, "text", "Iron farm is finished. 400 ingots an hour, help yourselves from the chest by the portal.");
		social(STEVE, -9 * 3600_000L, Protocol.DB_POST, "text", "Sunset from the top of the mountain", "img", Social.pack(photoPixels("steve-sunset-1.png", Protocol.IMG_HD_W, Protocol.IMG_HD_H)));
		social(ALEX, -9 * 3600_000L + 60_000, Protocol.DB_LIKE, "id", 2);
		social(MINA, -8 * 3600_000L, Protocol.DB_LIKE, "id", 2);
		social(MINA, -8 * 3600_000L + 5000, Protocol.DB_COMMENT, "id", 2, "text", "wow, where is that?");
		social(STEVE, -7 * 3600_000L, Protocol.DB_COMMENT, "id", 2, "text", "north of spawn, around -200 900");
		social(ME, -6 * 3600_000L, Protocol.DB_POST, "text", "Bridge is done at last!", "img", Social.pack(photoPixels("my-bridge-4.png", Protocol.IMG_HD_W, Protocol.IMG_HD_H)));
		social(ALEX, -5 * 3600_000L, Protocol.DB_LIKE, "id", 3);
		social(ALEX, -5 * 3600_000L + 5000, Protocol.DB_COMMENT, "id", 3, "text", "looks great");
		social(MINA, -90 * 60_000L, Protocol.DB_POST, "text", "Looking for builders for a castle project. Bring stone bricks and ideas!");
		social(ALEX, -12 * 60_000L, Protocol.DB_POST, "text", "Found a village with a blacksmith", "img", Social.pack(photoPixels("alex-village-2.png", Protocol.IMG_HD_W, Protocol.IMG_HD_H)));
		social(STEVE, -10 * 60_000L, Protocol.DB_LIKE, "id", 5);
		// Money and things to sell. Dollars are emeralds and coins are gold nuggets.
		pockets.put(ME, "minecraft:emerald", 24, "");
		pockets.put(ME, "minecraft:gold_nugget", 40, "");
		pockets.put(ME, "minecraft:diamond_sword", 1, "Sharpness III, Unbreaking II");
		pockets.put(ME, "minecraft:oak_log", 48, "");
		pockets.put(ME, "minecraft:bread", 12, "");
		pockets.put(ME, "minecraft:diamond", 5, "");
		pockets.put(ME, "minecraft:iron_pickaxe", 1, "");
		pockets.put(ALEX, "minecraft:emerald", 60, "");
		pockets.put(ALEX, "minecraft:iron_ingot", 32, "");
		pockets.put(ALEX, "minecraft:enchanted_book", 1, "Mending");
		pockets.put(STEVE, "minecraft:emerald", 30, "");
		pockets.put(STEVE, "minecraft:golden_carrot", 16, "");
		pockets.put(MINA, "minecraft:emerald", 10, "");
		pockets.put(MINA, "minecraft:stone_bricks", 64, "");
		pockets.put(MINA, "minecraft:diamond_chestplate", 1, "Protection IV");
		social(ALEX, -5 * 3600_000L, Protocol.BANK_PUT, "d", 40, "c", 0);
		social(ALEX, -4 * 3600_000L, Protocol.SHOP_SELL, "slot", 1, "item", "minecraft:iron_ingot", "n", 32, "d", 6, "c", 0);
		social(ALEX, -3 * 3600_000L, Protocol.SHOP_SELL, "slot", 2, "item", "minecraft:enchanted_book", "n", 1, "d", 18, "c", 0);
		social(STEVE, -2 * 3600_000L, Protocol.SHOP_SELL, "slot", 1, "item", "minecraft:golden_carrot", "n", 16, "d", 2, "c", 5);
		social(MINA, -70 * 60_000L, Protocol.SHOP_SELL, "slot", 1, "item", "minecraft:stone_bricks", "n", 64, "d", 0, "c", 30);
		social(MINA, -30 * 60_000L, Protocol.SHOP_SELL, "slot", 2, "item", "minecraft:diamond_chestplate", "n", 1, "d", 45, "c", 0);
		social(ME, -26 * 3600_000L, Protocol.BANK_PUT, "d", 12, "c", 15);
		social(ALEX, -20 * 3600_000L, Protocol.BANK_PAY, "to", ME, "d", 3, "c", 0);
		book.leave(OLD);
		if (signInFirst) {
			try {
				book.cloud.load(dir.resolve("server"));
			} catch (java.io.IOException e) {
				System.err.println("Dyna Cloud: " + e.getMessage());
			}
			book.cloud.dismiss(ME);
		}
		skew = 0;
		seeding = false;
		later.clear();
		for (int i = 1; i <= 4; i++) photos.add(String.format("2026-12-2%d_14.0%d.1%d.png", i, i, i));
		java.util.Collections.reverse(photos);
		inbox.clear();
	}

	private void seed(String from, String to, String text, long offset) {
		skew = offset;
		book.handle(from, Json.write(Json.map("t", Protocol.SEND, "to", to, "text", text)));
	}

	private void social(String from, long offset, String type, Object... kv) {
		skew = offset;
		Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		book.handle(from, Json.write(m));
	}

	/** One of the scripted players asks the bank or the shop for something, as their phone would. */
	void bankSay(String who, String type, Object... kv) {
		social(who, 0, type, kv);
	}

	/** One of the scripted players posts something new. */
	void friendPosts() {
		String[] texts = {"Anyone want to trade emeralds?", "New house, what do you think?", "Just beat the Ender Dragon!", "Lost in a cave again..."};
		int n = postSeq++;
		String who = new String[] {ALEX, STEVE, MINA}[n % 3];
		boolean pic = n % 2 == 1;
		social(who, 0, Protocol.DB_POST, "text", texts[n % texts.length], "img", pic ? Social.pack(photoPixels("friend-post-" + n + ".png", Protocol.IMG_HD_W, Protocol.IMG_HD_H)) : "");
	}

	/** Packets from the server arrive here; ours go to the phone, the rest to the scripted players. */
	private void deliver(String id, String json) {
		if (id.equals(ME)) {
			inbox.add(json);
			return;
		}
		Map<String, Object> p = Json.readObject(json);
		if (Json.str(p.get("t"), "").startsWith(Protocol.CALL)) {
			callBot(id, p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.BT)) {
			btBot(id, p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.LIVE)) {
			liveBot(id, p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.LOCK)) return;
		if (!seeding) {
			react(id, p);
			tokReact(id, p);
		}
		if (!Protocol.MSG.equals(Json.str(p.get("t"), "")) || !ME.equals(Json.str(p.get("f"), ""))) return;
		if (seeding || id.equals(OLD)) return;
		// A link to a video: the friend taps it, which counts as watching, and likes it.
		long video = com.dynacrown.pocketphone.phone.Tok.linkIn(Json.str(p.get("x"), ""));
		if (video > 0) {
			later.add(new Later(tick + 25, () -> tokSay(id, Protocol.TOK_VIEW, "id", video)));
			later.add(new Later(tick + 60, () -> tokLike(id, video)));
			later.add(new Later(tick + 70, () -> book.handle(id, Json.write(Json.map("t", Protocol.SEND, "to", ME, "text", "haha, watched it twice")))));
			return;
		}
		String reply = REPLIES[replyIdx++ % REPLIES.length];
		later.add(new Later(tick + 30, () -> book.handle(id, Json.write(Json.map("t", Protocol.SEND, "to", ME, "text", reply)))));
	}

	/** How the scripted players respond to what we do on DynaBook. */
	private void react(String bot, Map<String, Object> p) {
		String type = Json.str(p.get("t"), "");
		if (type.equals(Protocol.DB_NEW) && ME.equals(Json.str(p.get("a"), ""))) {
			long post = Json.num(p.get("id"), 0);
			if (bot.equals(ALEX)) later.add(new Later(tick + 30, () -> social(ALEX, 0, Protocol.DB_LIKE, "id", post)));
			if (bot.equals(STEVE)) later.add(new Later(tick + 70, () -> social(STEVE, 0, Protocol.DB_COMMENT, "id", post, "text", "nice one!")));
			if (bot.equals(MINA)) later.add(new Later(tick + 110, () -> social(MINA, 0, Protocol.DB_LIKE, "id", post)));
		}
		if (type.equals(Protocol.DB_NOTE) && "request".equals(Json.str(p.get("kind"), "")) && !bot.equals(OLD)) {
			later.add(new Later(tick + 50, () -> social(bot, 0, Protocol.DB_FRIEND, "to", ME, "op", "accept")));
		}
	}

	/** A message from another player, as if they had just written. */
	void incoming(String from, String text) {
		book.handle(from, Json.write(Json.map("t", Protocol.SEND, "to", ME, "text", text)));
	}

	String poll() {
		return inbox.poll();
	}

	void tick() {
		tick++;
		clock++;
		callFilm();
		callVoice();
		liveTick();
		for (FakeLine l : lines) l.tick();
		book.locks.tick();
		if (signInFirst && book.cloud.dirty()) {
			try {
				book.cloud.save(dir.resolve("server"));
			} catch (java.io.IOException e) {
				System.err.println("Dyna Cloud: " + e.getMessage());
			}
		}
		if (alertTicks > 0) alertTicks--;
		// As the game does once a second: the server is told who its admins are.
		book.admin(ME, admin);
		if (moving) {
			yawDeg = (float) ((yawDeg + TURN) % 360);
			px += -Math.sin(Math.toRadians(yawDeg)) * PACE;
			pz += Math.cos(Math.toRadians(yawDeg)) * PACE;
		}
		for (int i = 0; i < later.size(); i++) {
			if (later.get(i).at <= tick) later.remove(i--).run.run();
		}
		btPongTick();
	}

	// ---------------------------------------------------------------- Host

	@Override
	public String playerName() {
		return "Dynacrown";
	}

	@Override
	public String playerId() {
		return ME;
	}

	@Override
	public String worldId() {
		return "preview";
	}

	@Override
	public double x() {
		return px;
	}

	@Override
	public double y() {
		return py;
	}

	@Override
	public double z() {
		return pz;
	}

	@Override
	public float yaw() {
		return yawDeg;
	}

	@Override
	public String dimension() {
		return dim;
	}

	@Override
	public long clockTicks() {
		return clock;
	}

	@Override
	public boolean raining() {
		return rain || thunder;
	}

	@Override
	public boolean thundering() {
		return thunder;
	}

	@Override
	public float health() {
		return hp;
	}

	@Override
	public float maxHealth() {
		return 20;
	}

	@Override
	public int food() {
		return foodLevel;
	}

	@Override
	public List<Player> onlinePlayers() {
		return List.of(new Player(ME, "Dynacrown"), new Player(ALEX, "Alex"), new Player(STEVE, "Steve"), new Player(MINA, "Mina_Builds"));
	}

	@Override
	public boolean serverHasMod() {
		return serverMod;
	}

	@Override
	public void send(String json) {
		if (!serverMod) return;
		boolean tok = json.startsWith("{\"t\":\"" + Protocol.TOK);
		if (tok && tokDeaf) return;
		if (tok) tokSeed();
		book.handle(ME, json);
	}

	// ------------------------------------------------------------------ DynaTok
	// The scripted players have videos up: flights through the same pretend world, filmed by the
	// preview itself the first time the app is used, and put up through the same server code a
	// phone uses. They like, comment on and watch what we post.

	private static List<byte[]> botClips;
	private boolean tokSeeded;
	/** False: the scripted players leave our videos alone. */
	boolean tokReacts = true;
	/** True: the server swallows everything about DynaTok, as one that hangs would. */
	boolean tokDeaf;

	/** One flight: where it starts, which way it looks, how it moves and turns per picture. */
	private static byte[] film(World world, int frames, double x, double z, double yaw, double pace, double turn, int dim, long clock, boolean rain) {
		List<int[]> out = new ArrayList<>();
		for (int f = 0; f < frames; f++) {
			int[] px = new int[Clip.PW * Clip.PH];
			world.render(px, Clip.PW, Clip.PH, x, z, yaw, dim, clock + 2L * f, rain);
			for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
			out.add(px);
			yaw += turn;
			x += -Math.sin(Math.toRadians(yaw)) * pace;
			z += Math.cos(Math.toRadians(yaw)) * pace;
		}
		// Drawn for ten pictures a second, the speed videos had at first: such videos still play.
		return Clip.bytes(1_766_000_000_000L, out, Protocol.CLIP_FPS_OLD);
	}

	private static synchronized List<byte[]> botClips() {
		if (botClips == null) {
			World w = new World();
			botClips = List.of(
				film(w, 60, 128.5, -342.5, 140, 0.55, 0.0, World.dimOf("minecraft:overworld"), 12_300, false),
				film(w, 70, 90.5, -300.5, 20, 0.0, 5.2, World.dimOf("minecraft:the_nether"), 6000, false),
				film(w, 50, 160.5, -380.5, 250, 0.35, -1.1, World.dimOf("minecraft:overworld"), 6000, true),
				film(w, 80, 128.5, -342.5, 0, 0.25, 2.4, World.dimOf("minecraft:overworld"), 1000, false));
		}
		return botClips;
	}

	// ---------------------------------------------------------------- calls

	/** False: the scripted players let the phone ring. */
	boolean callAnswers = true;
	/** The scripted player we are in a call with; null when none. */
	String callWith;
	private boolean callVideo;
	private com.dynacrown.pocketphone.phone.Calls.Sender callSender = new com.dynacrown.pocketphone.phone.Calls.Sender();
	/** Pictures of ours that reached the other side, and what the phone last told the game about voices. */
	int callFramesSeen;
	/** The picture the other side of the call filmed last. */
	int[] callBotView;
	private long callLastN;
	String voicePeer;
	boolean voiceMuted;

	@Override
	public void voice(String peerId, boolean muted) {
		voicePeer = peerId;
		voiceMuted = muted;
	}

	// ---- music and recordings: a line that takes sound of any speed and lets the page hear it

	/** Lines opened since the start, and those open now. */
	int linesOpened;
	final List<FakeLine> lines = new ArrayList<>();
	/** Samples of sound (of one channel) that lines have played, at the speed of voices. */
	long lineSamples;
	/** The loudest sample a line has played. */
	int linePeak;

	/**
	 * A pretend sound card: what is handed to it is "heard" at the pace of the ticks, 50 ms each,
	 * and goes to the page's speaker at the speed and in the one channel that voices have.
	 */
	final class FakeLine implements Host.Line {
		final int rate, channels;
		private int waiting;
		private int phase;
		private long sum;
		private int count;
		private short last;
		boolean closed;
		private final short[] out = new short[RATE];

		FakeLine(int rate, int channels) {
			this.rate = rate;
			this.channels = channels;
		}

		@Override
		public int write(short[] pcm, int at, int n) {
			if (closed) return 0;
			int have = 0;
			for (int i = at; i + channels <= at + n; i += channels) {
				int v = channels == 2 ? (pcm[i] + pcm[i + 1]) / 2 : pcm[i];
				linePeak = Math.max(linePeak, Math.abs(v));
				sum += v;
				count++;
				phase += RATE;
				while (phase >= rate) {
					phase -= rate;
					short sample = count > 0 ? (short) (sum / count) : last;
					last = sample;
					sum = 0;
					count = 0;
					if (have == out.length) {
						speaker(out, have);
						lineSamples += have;
						have = 0;
					}
					out[have++] = sample;
				}
			}
			if (have > 0) {
				speaker(out, have);
				lineSamples += have;
			}
			waiting += n / channels * channels;
			return n / channels * channels;
		}

		@Override
		public int waiting() {
			return waiting;
		}

		@Override
		public void flush() {
			waiting = 0;
		}

		@Override
		public void close() {
			closed = true;
			lines.remove(this);
		}

		void tick() {
			waiting = Math.max(0, waiting - rate / 20 * channels);
		}
	}

	/** False: this computer has no speaker for music; the checks of a silent phone set it. */
	boolean hasSpeaker = true;

	@Override
	public Host.Line line(int rate, int channels) {
		if (!hasSpeaker) return null;
		FakeLine l = new FakeLine(rate, channels);
		lines.add(l);
		linesOpened++;
		return l;
	}

	/** A tune made of plain tones, written as a .wav file: the preview has no songs of anybody's. */
	static void tune(Path file, int rate, boolean stereo, double seconds, int[] notes, double beat, double wobble) throws java.io.IOException {
		int n = (int) (rate * seconds);
		short[] pcm = new short[n * (stereo ? 2 : 1)];
		for (int i = 0; i < n; i++) {
			double t = i / (double) rate;
			int step = (int) (t / beat);
			double in = t - step * beat;
			int note = notes[step % notes.length];
			double f = 220 * Math.pow(2, note / 12.0);
			double env = Math.min(1, in * 40) * Math.exp(-in * 3.2 / beat * 0.6);
			double lead = Math.sin(2 * Math.PI * f * t) * 0.55 + Math.sin(4 * Math.PI * f * t) * 0.18 + Math.sin(6 * Math.PI * f * t + wobble) * 0.08;
			// A bass that follows every fourth note, an octave and more below.
			int root = notes[step / 4 * 4 % notes.length];
			double bass = Math.sin(2 * Math.PI * 55 * Math.pow(2, root / 12.0) * t) * 0.35;
			double fade = Math.min(1, Math.min(t * 2, (seconds - t) * 1.5));
			double v = (lead * env + bass) * fade;
			double pan = 0.5 + 0.35 * Math.sin(t * wobble);
			if (stereo) {
				pcm[i * 2] = (short) (v * (1 - pan * 0.5) * 20000);
				pcm[i * 2 + 1] = (short) (v * (0.5 + pan * 0.5) * 20000);
			} else {
				pcm[i] = (short) (v * 18000);
			}
		}
		java.nio.file.Files.createDirectories(file.getParent());
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + pcm.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		int ch = stereo ? 2 : 1;
		b.putInt(0x46464952).putInt(36 + pcm.length * 2).putInt(0x45564157).putInt(0x20746D66).putInt(16).putShort((short) 1).putShort((short) ch)
				.putInt(rate).putInt(rate * 2 * ch).putShort((short) (2 * ch)).putShort((short) 16).putInt(0x61746164).putInt(pcm.length * 2);
		for (short v : pcm) b.putShort(v);
		java.nio.file.Files.write(file, b.array());
	}

	/** Puts three tunes into the phone's music folder, unless it has songs already. */
	void demoSongs() {
		Path music = dir.resolve("music");
		try {
			if (java.nio.file.Files.isDirectory(music)) {
				try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(music)) {
					if (files.findAny().isPresent()) return;
				}
			}
			tune(music.resolve("Preview Band - Sunrise Mine.wav"), 22050, true, 24, new int[] {0, 4, 7, 12, 7, 4, 5, 9, 12, 9, 5, 2, 7, 11, 14, 11}, 0.25, 1.3);
			tune(music.resolve("Preview Band - Redstone Groove.wav"), 22050, true, 20, new int[] {0, 0, 3, 5, 0, 0, 7, 5, 3, 3, 5, 7, 10, 7, 5, 3}, 0.18, 2.1);
			tune(music.resolve("Night Shift.wav"), 22050, false, 28, new int[] {0, 7, 3, 10, 5, 12, 8, 3, 0, 7, 2, 9, 5, 8, 7, 2}, 0.4, 0.7);
		} catch (java.io.IOException e) {
			System.err.println("Music: " + e.getMessage());
		}
	}

	// ---- DynaLock: a few blocks of a pretend world, and the hands that try them

	/** A block that can carry a lock. */
	static final class FakeBlock {
		final String key, dim, id, title;
		final int x, y, z;
		final boolean swings;
		boolean open;

		FakeBlock(String key, String id, String title, int x, int y, int z, boolean swings) {
			this.key = key;
			this.dim = "minecraft:overworld";
			this.id = id;
			this.title = title;
			this.x = x;
			this.y = y;
			this.z = z;
			this.swings = swings;
		}
	}

	final Map<String, FakeBlock> blocks = new java.util.LinkedHashMap<>();
	/** What the game wrote above the hotbar, for each player: the last line. */
	final Map<String, String> overlay = new java.util.HashMap<>();
	/** Players whose chest screen the server closed. */
	final List<String> screensClosed = new ArrayList<>();

	{
		for (FakeBlock b : new FakeBlock[] {
			new FakeBlock("door", "minecraft:oak_door", "Oak Door", 128, 71, -340, true),
			new FakeBlock("chest", "minecraft:chest", "Chest", 130, 71, -342, false),
			new FakeBlock("gate", "minecraft:oak_fence_gate", "Oak Fence Gate", 124, 71, -338, true),
			new FakeBlock("barrel", "minecraft:barrel", "Barrel", 131, 71, -342, false),
		}) blocks.put(b.key, b);
	}

	private FakeBlock blockAt(String dim, int x, int y, int z) {
		for (FakeBlock b : blocks.values()) {
			if (b.dim.equals(dim) && b.x == x && b.y == y && b.z == z) return b;
		}
		return null;
	}

	private final com.dynacrown.pocketphone.core.LockBook.Doors doors = new com.dynacrown.pocketphone.core.LockBook.Doors() {
		@Override
		public String blockAt(String dim, int x, int y, int z) {
			// Far away: that part of the world is not loaded, and nothing is known about it.
			if (Math.abs(x) >= 1000) return null;
			FakeBlock b = FakeHost.this.blockAt(dim, x, y, z);
			return b == null ? "minecraft:air" : b.id;
		}

		@Override
		public Boolean open(String dim, int x, int y, int z) {
			FakeBlock b = FakeHost.this.blockAt(dim, x, y, z);
			return b == null || !b.swings ? null : b.open;
		}

		@Override
		public void swing(String dim, int x, int y, int z, boolean open) {
			FakeBlock b = FakeHost.this.blockAt(dim, x, y, z);
			if (b != null && b.swings) b.open = open;
		}

		@Override
		public void closeScreen(String player) {
			screensClosed.add(player);
		}

		@Override
		public void say(String player, String text) {
			overlay.put(player, text);
			if (player.equals(ME)) alert("", text);
		}
	};

	/**
	 * A player right clicks a block of the pretend world; with {@code crouchWithPhone}, the way that
	 * puts a lock on. Says what happened: "locked out", "used" (a door swung, a chest opened) or "stopped".
	 */
	String use(String who, String key, boolean crouchWithPhone) {
		FakeBlock b = blocks.get(key);
		if (b == null) return "no such block";
		com.dynacrown.pocketphone.core.LockBook.Use u = book.locks.use(who, b.dim, b.x, b.y, b.z, b.id, b.title, b.swings, crouchWithPhone);
		if (u == com.dynacrown.pocketphone.core.LockBook.Use.STOP) return "stopped";
		// As the game does: crouching with something in the hand does not use the block.
		if (crouchWithPhone) return "nothing";
		if (b.swings) b.open = !b.open;
		return "used";
	}

	/** What the last click on a block of the pretend world did, in words, for the page. */
	String lastUse = "";

	/** A click from the page: {@code who} right clicks the block {@code key}, crouching with the phone or not. */
	void click(String who, String key, boolean crouchWithPhone) {
		FakeBlock b = blocks.get(key);
		if (b == null) return;
		String name = who.equals(ME) ? "You" : who.equals(ALEX) ? "Alex" : "Somebody";
		String what = b.title.toLowerCase(java.util.Locale.ROOT);
		overlay.remove(who);
		String did = use(who, key, crouchWithPhone);
		String told = overlay.get(who);
		if (did.equals("used")) lastUse = name + (b.swings ? (b.open ? " opened the " : " shut the ") + what : " looked into the " + what) + ".";
		else if (told != null) lastUse = name + (who.equals(ME) ? " were" : " was") + " told: \"" + told + "\"";
		else if (did.equals("stopped")) lastUse = who.equals(ME) ? "The phone shows that lock." : name + " was stopped.";
		else lastUse = "Nothing happened.";
	}

	/** The door and the chest of the pretend world, one line each, for the page. */
	String doorsText() {
		StringBuilder s = new StringBuilder();
		// The server's clock, which need not be the phone's.
		long now = nowMillis() + skew;
		for (String key : new String[] {"door", "chest"}) {
			FakeBlock b = blocks.get(key);
			if (b == null) continue;
			com.dynacrown.pocketphone.core.LockBook.Lock l = book.locks.at(b.dim, b.x, b.y, b.z);
			s.append(b.title).append(": ");
			if (l == null) s.append("no lock");
			else if (l.until > now) s.append("open for ").append(l.who.isEmpty() ? "everybody" : l.whoName).append(", ").append(Math.max(1, (l.until - now + 999) / 1000)).append(" s left");
			else s.append("locked by ").append(l.owner.equals(ME) ? "you" : l.ownerName);
			if (b.swings) s.append(b.open ? ", stands open" : ", shut");
			s.append('\n');
		}
		return s.append(lastUse).toString();
	}

	/** The block is destroyed: blown up, say. */
	void destroy(String key) {
		blocks.remove(key);
	}

	// ---- DynaStream: scripted players that go live, and that watch us

	/** Who of the scripted players is live. */
	private String liveBot;
	private com.dynacrown.pocketphone.phone.Calls.Sender liveSender;
	private boolean liveWatched;
	private short[] liveSay;
	private int liveSayAt, liveCredit;
	private final int[] liveState = new int[2];
	private long liveN;
	/** Whether the scripted players open our stream when we go live, and what they saw and heard of it. */
	boolean liveAudience = true;
	int liveFramesSeen, liveVoiceHeard, liveVoicePeak;
	private long liveLastN;
	final List<String> liveSaid = new ArrayList<>();

	private void liveSayTo(String bot, String type, Object... kv) {
		Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		book.handle(bot, Json.write(m));
	}

	/** A scripted player goes live (the page's button), or ends the stream it has. */
	void friendGoesLive(String bot, String title) {
		if (bot.equals(liveBot)) {
			liveSayTo(bot, Protocol.LIVE_STOP);
			liveBot = null;
			return;
		}
		if (liveBot != null) liveSayTo(liveBot, Protocol.LIVE_STOP);
		liveBot = bot;
		liveSender = new com.dynacrown.pocketphone.phone.Calls.Sender(Protocol.LIVE_FRAME);
		liveWatched = false;
		liveSay = null;
		liveSayTo(bot, Protocol.LIVE_START, "title", title);
	}

	String liveBot() {
		return liveBot;
	}

	private void liveBot(String bot, Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.LIVE_NEW -> {
				// We went live: Alex and Mina tune in, write something, and send hearts.
				if (!liveAudience || !ME.equals(Json.str(p.get("id"), ""))) return;
				if (bot.equals(ALEX)) {
					later.add(new Later(tick + 30, () -> liveSayTo(ALEX, Protocol.LIVE_WATCH, "id", ME)));
					later.add(new Later(tick + 90, () -> liveSayTo(ALEX, Protocol.LIVE_SAY, "text", "hi! nice view")));
					later.add(new Later(tick + 150, () -> liveSayTo(ALEX, Protocol.LIVE_HEART)));
					later.add(new Later(tick + 320, () -> liveSayTo(ALEX, Protocol.LIVE_SAY, "text", "where is that?")));
				}
				if (bot.equals(MINA)) {
					later.add(new Later(tick + 70, () -> liveSayTo(MINA, Protocol.LIVE_WATCH, "id", ME)));
					later.add(new Later(tick + 200, () -> liveSayTo(MINA, Protocol.LIVE_HEART)));
					later.add(new Later(tick + 240, () -> liveSayTo(MINA, Protocol.LIVE_SAY, "text", "love the build")));
				}
			}
			case Protocol.LIVE_KEY -> {
				if (bot.equals(liveBot)) {
					liveWatched = true;
					if (liveSender != null) liveSender.reset();
				}
			}
			case Protocol.LIVE_COUNT -> {
				if (bot.equals(liveBot) && bot.equals(Json.str(p.get("id"), ""))) liveWatched = Json.num(p.get("viewers"), 0) > 0;
			}
			case Protocol.LIVE_SAID -> {
				if (bot.equals(liveBot) && ME.equals(Json.str(p.get("from"), ""))) {
					later.add(new Later(tick + 40, () -> {
						if (bot.equals(liveBot)) liveSayTo(bot, Protocol.LIVE_SAY, "text", "hey Dynacrown!");
					}));
				}
				if (bot.equals(ALEX)) liveSaid.add(Json.str(p.get("name"), "") + ": " + Json.str(p.get("text"), ""));
			}
			case Protocol.LIVE_FRAME -> {
				if (!bot.equals(ALEX)) return;
				long n = Json.num(p.get("n"), 0);
				if (n != liveLastN) liveFramesSeen++;
				liveLastN = n;
			}
			case Protocol.LIVE_VOICE -> {
				if (!bot.equals(ALEX)) return;
				try {
					short[] pcm = com.dynacrown.pocketphone.phone.Voice.decode(java.util.Base64.getDecoder().decode(Json.str(p.get("d"), "")));
					if (pcm == null) return;
					liveVoiceHeard++;
					for (short v : pcm) liveVoicePeak = Math.max(liveVoicePeak, Math.abs(v));
				} catch (IllegalArgumentException e) {
					// Not sound.
				}
			}
			default -> {
			}
		}
	}

	/** Once a tick: the scripted player that is live films itself walking about, and hums now and then. */
	private void liveTick() {
		if (liveBot == null) return;
		if (!book.lives.live(liveBot)) {
			liveBot = null;
			return;
		}
		if (!liveWatched) return;
		if (tick % 2 == 0) {
			int w = Protocol.CALL_W, h = Protocol.CALL_H;
			int[] out = new int[w * h];
			world.render(out, w, h, px + 30 + tick * 0.05, pz - 12, yawDeg + 200 + Math.sin(tick / 60.0) * 50, World.dimOf(dim), clock, raining());
			for (int i = 0; i < out.length; i++) out[i] |= 0xFF000000;
			for (String packet : liveSender.picture(out)) book.handle(liveBot, packet);
		}
		if (liveSay == null && tick % 80 == 20) {
			liveSay = hrmm(liveBot.equals(ALEX) ? 215 : 135);
			liveSayAt = 0;
			liveCredit = 0;
		}
		if (liveSay == null) return;
		liveCredit += RATE / 20;
		while (liveCredit >= FRAME && liveSay != null) {
			short[] f = new short[FRAME];
			System.arraycopy(liveSay, liveSayAt, f, 0, Math.min(FRAME, liveSay.length - liveSayAt));
			liveSayTo(liveBot, Protocol.LIVE_VOICE, "d", java.util.Base64.getEncoder().encodeToString(com.dynacrown.pocketphone.phone.Voice.encode(f, 0, liveState)), "n", ++liveN);
			liveSayAt += FRAME;
			liveCredit -= FRAME;
			if (liveSayAt >= liveSay.length) liveSay = null;
		}
	}

	// ---- the sound of calls: a microphone the page (or a test) speaks into, a speaker it listens to

	private static final int RATE = com.dynacrown.pocketphone.phone.Voice.RATE, FRAME = com.dynacrown.pocketphone.phone.Voice.FRAME;
	/** False: a computer without a microphone. */
	boolean hasMic = true;
	boolean micOn;
	private final short[] micQueue = new short[RATE];
	private int micHave;
	/** Sound that is being said into the microphone bit by bit, as a mouth does; see {@link #micSay}. */
	private short[] micScript;
	private int micScriptAt;
	/** What the speaker played and nobody has fetched yet, two bytes a sample, low byte first. */
	private final java.io.ByteArrayOutputStream speakerOut = new java.io.ByteArrayOutputStream();
	long speakerSamples;
	/** What reached the scripted player: packets, and the loudest sample among them. */
	int botHeardPackets, botHeardPeak;
	/** The scripted player says "hrmm" when the call begins, and says back what it hears. */
	boolean botGreets = true, botParrots = true;
	private final short[] botHeard = new short[RATE * 8];
	private int botHeardN, botQuiet, botDeaf, botCredit, botSayAt;
	private short[] botSay;
	private final int[] botState = new int[2];
	private long botN;

	@Override
	public boolean mic(boolean on) {
		boolean now = on && hasMic;
		if (now != micOn) events.add("sound:" + (now ? "mic1" : "mic0"));
		micOn = now;
		if (!micOn) {
			micHave = 0;
			micScript = null;
		}
		return micOn;
	}

	/**
	 * A real microphone hears the room all the time, also when nobody speaks. With this on, the pretend one
	 * does so too: silence comes in whenever nothing else has for half a second.
	 */
	boolean quietRoom;
	private long micFedAt = -1000;

	/** Sound arrives at the microphone, now. What does not fit pushes out the oldest. */
	void micFeed(short[] pcm, int n) {
		if (!micOn) return;
		micFedAt = tick;
		if (n > micQueue.length) return;
		int over = micHave + n - micQueue.length;
		if (over > 0) {
			System.arraycopy(micQueue, over, micQueue, 0, micHave - over);
			micHave -= over;
		}
		System.arraycopy(pcm, 0, micQueue, micHave, n);
		micHave += n;
	}

	/** Somebody says this into the microphone, at the speed sound has. */
	void micSay(short[] pcm) {
		if (!micOn) return;
		micScript = pcm;
		micScriptAt = 0;
	}

	/** The page's test button: a "hrmm" into our own microphone. */
	void micSpeak() {
		micSay(hrmm(170));
	}

	@Override
	public int micRead(short[] buf, int at, int max) {
		int n = Math.min(max, micHave);
		if (n <= 0) return 0;
		System.arraycopy(micQueue, 0, buf, at, n);
		System.arraycopy(micQueue, n, micQueue, 0, micHave - n);
		micHave -= n;
		return n;
	}

	@Override
	public void speaker(short[] pcm, int n) {
		speakerSamples += n;
		// Nobody listening: two seconds are kept, no more.
		if (speakerOut.size() > RATE * 4) return;
		for (int i = 0; i < n; i++) {
			speakerOut.write(pcm[i]);
			speakerOut.write(pcm[i] >> 8);
		}
	}

	/** What the speaker played since the last call. */
	byte[] speakerTake() {
		byte[] b = speakerOut.toByteArray();
		speakerOut.reset();
		return b;
	}

	/** A villager's "hrmm": what a scripted player has to say. */
	static short[] hrmm(double pitch) {
		int n = RATE * 7 / 10;
		short[] out = new short[n];
		double phase = 0, low = 0, band = 0, fc = 2 * Math.sin(Math.PI * 900 / RATE);
		for (int i = 0; i < n; i++) {
			double t = i / (double) n;
			double f = pitch * (1 + 0.25 * Math.sin(t * Math.PI * 1.5) - 0.3 * t);
			phase += f / RATE;
			phase -= Math.floor(phase);
			// A buzz through a nose.
			low += fc * band;
			band += fc * (phase * 2 - 1 - low - 0.25 * band);
			double env = Math.min(1, t * 12) * Math.min(1, (1 - t) * 6);
			out[i] = (short) (Math.max(-1, Math.min(1, band * 0.6 + low * 0.5)) * env * 9000);
		}
		return out;
	}

	/** Once a tick: our mouth, and the scripted player's. */
	private void callVoice() {
		if (micScript != null) {
			int n = Math.min(RATE / 20, micScript.length - micScriptAt);
			micFeed(java.util.Arrays.copyOfRange(micScript, micScriptAt, micScriptAt + n), n);
			micScriptAt += n;
			if (micScriptAt >= micScript.length) micScript = null;
		} else if (quietRoom && micOn && tick - micFedAt > 10) {
			long at = micFedAt;
			micFeed(new short[RATE / 20], RATE / 20);
			micFedAt = at;
		}
		if (callWith == null) return;
		if (botDeaf > 0) botDeaf--;
		// We have stopped talking: it says back what it heard.
		if (botSay == null && botHeardN > 0 && ++botQuiet >= 14) {
			botSay = java.util.Arrays.copyOf(botHeard, botHeardN);
			botSayAt = 0;
			botHeardN = 0;
		}
		if (botSay == null) {
			botCredit = 0;
			return;
		}
		botCredit += RATE / 20;
		while (botCredit >= FRAME && botSay != null) {
			short[] f = new short[FRAME];
			System.arraycopy(botSay, botSayAt, f, 0, Math.min(FRAME, botSay.length - botSayAt));
			callSay(callWith, Protocol.CALL_VOICE, "d", java.util.Base64.getEncoder().encodeToString(com.dynacrown.pocketphone.phone.Voice.encode(f, 0, botState)), "n", ++botN);
			botSayAt += FRAME;
			botCredit -= FRAME;
			if (botSayAt >= botSay.length) {
				botSay = null;
				// Not to answer its own voice coming back through our speaker and microphone.
				botDeaf = 20;
			}
		}
	}

	private void botHears(Map<String, Object> p) {
		short[] pcm;
		try {
			pcm = com.dynacrown.pocketphone.phone.Voice.decode(java.util.Base64.getDecoder().decode(Json.str(p.get("d"), "")));
		} catch (IllegalArgumentException e) {
			return;
		}
		if (pcm == null) return;
		botHeardPackets++;
		for (short s : pcm) botHeardPeak = Math.max(botHeardPeak, Math.abs(s));
		if (!botParrots || botSay != null || botDeaf > 0) return;
		int n = Math.min(pcm.length, botHeard.length - botHeardN);
		System.arraycopy(pcm, 0, botHeard, botHeardN, n);
		botHeardN += n;
		botQuiet = 0;
	}

	private void callSay(String bot, String type, Object... kv) {
		Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		book.handle(bot, Json.write(m));
	}

	/** How the scripted players take a call: Alex and Steve pick up, Mina_Builds is busy building. */
	private void callBot(String bot, Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.CALL_RING -> {
				if (!callAnswers) return;
				if (bot.equals(MINA)) later.add(new Later(tick + 60, () -> callSay(bot, Protocol.CALL_DECLINE)));
				else later.add(new Later(tick + 45, () -> callSay(bot, Protocol.CALL_ACCEPT)));
			}
			case Protocol.CALL_ON -> {
				callWith = bot;
				callVideo = Json.bool(p.get("video"), false);
				callSender = new com.dynacrown.pocketphone.phone.Calls.Sender();
				botSay = null;
				botHeardN = 0;
				botDeaf = 0;
				if (botGreets) {
					later.add(new Later(tick + 14, () -> {
						if (bot.equals(callWith) && botSay == null) {
							botSay = hrmm(bot.equals(ALEX) ? 215 : 135);
							botSayAt = 0;
						}
					}));
				}
			}
			case Protocol.CALL_VOICE -> botHears(p);
			case Protocol.CALL_END -> {
				if (bot.equals(callWith)) {
					callWith = null;
					botSay = null;
					botHeardN = 0;
				}
			}
			case Protocol.CALL_FRAME -> {
				long n = Json.num(p.get("n"), 0);
				if (n != callLastN) callFramesSeen++;
				callLastN = n;
			}
			default -> {
			}
		}
	}

	/** A scripted player rings us (the page's button). They give up after half a minute. */
	void friendCalls(String bot, boolean video) {
		callSay(bot, Protocol.CALL_START, "to", ME, "video", video);
		later.add(new Later(tick + 600, () -> {
			if (ME.equals(book.calls.peer(bot)) && !book.calls.talking(bot)) callSay(bot, Protocol.CALL_END);
		}));
	}

	/** The scripted player we are talking to hangs up. */
	void friendHangsUp() {
		if (callWith != null) callSay(callWith, Protocol.CALL_END);
	}

	/** The other side of a video call: the scripted player films itself, walking round a little. */
	private void callFilm() {
		if (callWith == null || !callVideo) return;
		int w = Protocol.CALL_W, h = Protocol.CALL_H;
		int[] out = new int[w * h];
		double turn = Math.sin(tick / 45.0) * 35 + tick * 0.15;
		world.render(out, w, h, px + 7, pz - 5, yawDeg + 140 + turn, World.dimOf(dim), clock, raining());
		for (int i = 0; i < out.length; i++) out[i] |= 0xFF000000;
		int[] face = callWith.equals(ALEX) ? ALEX_FACE : callWith.equals(MINA) ? MINA_FACE : STEVE_FACE;
		head(out, w, h, face, callWith.equals(ALEX) ? 0xFF6FA83C : 0xFF1FA8A8, (int) Math.round(Math.sin(tick / 9.0) * 1.2));
		callBotView = out;
		for (String packet : callSender.picture(out)) book.handle(callWith, packet);
	}

	/** A head with a skin's face, and shoulders, in front of the camera. */
	private static void head(int[] out, int w, int h, int[] face, int shirt, int bob) {
		int cell = Math.max(2, Math.min(w, h) / 20);
		int size = cell * 8, x0 = (w - size) / 2, y0 = h * 62 / 100 - size / 2 + bob;
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int yy = y0 + y, xx = x0 + x;
				if (yy >= 0 && yy < h && xx >= 0 && xx < w) out[yy * w + xx] = 0xFF000000 | face[y / cell * 8 + x / cell];
			}
		}
		for (int yy = Math.max(0, y0 + size); yy < h; yy++) {
			for (int xx = Math.max(0, x0 - size / 3); xx < Math.min(w, x0 + size + size / 3); xx++) {
				out[yy * w + xx] = yy == y0 + size ? 0xFF000000 | Draw.lighten(shirt, -0.25f) & 0xFFFFFF : shirt;
			}
		}
	}

	private void tokSay(String bot, String type, Object... kv) {
		Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		book.handle(bot, Json.write(m));
	}

	private final java.util.Set<String> tokLiked = new java.util.HashSet<>();

	/** A like, once: liking twice would take it back. */
	private void tokLike(String bot, long video) {
		if (tokLiked.add(bot + video)) tokSay(bot, Protocol.TOK_LIKE, "id", video);
	}

	/** A scripted player puts a video up, chunk by chunk, as a phone does. */
	private void tokPost(String bot, byte[] data, String text) {
		int per = Protocol.TOK_CHUNK_BYTES, parts = (data.length + per - 1) / per;
		tokSay(bot, Protocol.TOK_UP, "size", data.length, "parts", parts, "text", text);
		for (int i = 0; i < parts; i++) {
			tokSay(bot, Protocol.TOK_CHUNK, "i", i, "d", java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(data, i * per, Math.min(data.length, (i + 1) * per))));
		}
	}

	/** The videos that are up before we come: four, numbered 1 to 4, oldest first. */
	void tokSeed() {
		if (tokSeeded) return;
		tokSeeded = true;
		boolean was = seeding;
		seeding = true;
		List<byte[]> clips = botClips();
		String[] who = {STEVE, MINA, ALEX, STEVE};
		String[] text = {"Sunset run down to the river", "Do NOT go in here without fire resistance", "Rainy day at the base", "Morning lap around spawn"};
		long[] ago = {-26 * 3600_000L, -7 * 3600_000L, -95 * 60_000L, -8 * 60_000L};
		for (int i = 0; i < clips.size(); i++) {
			skew = ago[i];
			tokPost(who[i], clips.get(i), text[i]);
		}
		skew = -6 * 3600_000L;
		for (String bot : new String[] {ALEX, STEVE, MINA}) {
			for (long id = 1; id <= 3; id++) tokSay(bot, Protocol.TOK_VIEW, "id", id);
		}
		tokLike(ALEX, 1);
		tokLike(MINA, 1);
		tokSay(MINA, Protocol.TOK_COMMENT, "id", 1, "text", "the light on the water!");
		tokLike(STEVE, 2);
		tokLike(ALEX, 2);
		skew = -6 * 3600_000L + 5000;
		tokSay(ALEX, Protocol.TOK_COMMENT, "id", 2, "text", "lost my whole inventory there once");
		tokSay(STEVE, Protocol.TOK_COMMENT, "id", 2, "text", "worth it for the quartz");
		tokLike(MINA, 3);
		skew = 0;
		seeding = was;
	}

	/** Steve sends a message with a link to one of the videos, as a friend would. */
	void friendSendsVideo() {
		tokSeed();
		incoming(STEVE, com.dynacrown.pocketphone.phone.Tok.link(2));
	}

	private void tokReact(String bot, Map<String, Object> p) {
		if (!tokReacts || !Protocol.TOK_NEW.equals(Json.str(p.get("t"), "")) || !ME.equals(Json.str(p.get("a"), ""))) return;
		long video = Json.num(p.get("id"), 0);
		int n = bot.equals(ALEX) ? 0 : bot.equals(STEVE) ? 1 : bot.equals(MINA) ? 2 : -1;
		if (n < 0) return;
		later.add(new Later(tick + 20 + n * 20, () -> tokSay(bot, Protocol.TOK_VIEW, "id", video)));
		if (n != 1) later.add(new Later(tick + 40 + n * 35, () -> tokLike(bot, video)));
		else later.add(new Later(tick + 90, () -> tokSay(bot, Protocol.TOK_COMMENT, "id", video, "text", "this is so cool")));
	}

	@Override
	public Path dataDir() {
		return dir;
	}

	@Override
	public void playSound(Sound sound) {
		events.add("sound:" + sound.name().toLowerCase());
	}

	@Override
	public void alert(String title, String body) {
		alertTitle = title;
		alertBody = body;
		alertTicks = 80;
	}

	@Override
	public void openPhone() {
		wantOpen = true;
	}

	@Override
	public void closePhone() {
		wantClose = true;
	}

	@Override
	public void takePhoto(boolean selfie) {
		photoRequested = true;
		photoSelfie = selfie;
	}

	void addPhoto() {
		photoSeq++;
		String name = String.format("2026-12-28_09.%02d.%02d%s.png", photoSeq, (int) (tick % 60), photoSelfie ? "_selfie" : "");
		photos.add(0, name);
		tall.put(name, viewPixels(TALL_W, TALL_H, photoSelfie));
	}

	/** What the page needs to draw the same world: place, direction, speed, clock, weather, dimension. */
	String worldState() {
		return String.format(java.util.Locale.ROOT, "%.3f %.3f %.2f %d %d %d %d %.3f %.3f",
				px, pz, yawDeg, moving ? 1 : 0, clock, raining() ? 1 : 0, World.dimOf(dim), PACE * 20, TURN * 20);
	}

	@Override
	public int[] viewPixels(int w, int h, boolean selfie) {
		int[] out = new int[w * h];
		world.render(out, w, h, px, pz, selfie ? yawDeg + 180 : yawDeg, World.dimOf(dim), clock, raining());
		for (int i = 0; i < out.length; i++) out[i] |= 0xFF000000;
		if (selfie && myFace != null && h > w) {
			// Upright, as a video call films: our own skin's face.
			head(out, w, h, myFace, 0xFF2B4FD6, 0);
		} else if (selfie) {
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int c = face(x / (double) w, y / (double) h, w / (double) h);
					if (c != 0) out[y * w + x] = c;
				}
			}
		}
		return out;
	}

	/** The player's head and shoulders for a selfie; 0 where the background shows. */
	private static int face(double u, double v, double aspect) {
		double dx = (u - 0.5) * aspect, dy = v - 0.62;
		int c = 0;
		if (Math.abs(dx) < 0.17 && Math.abs(dy) < 0.17) c = 0xFFC6916B;
		if (Math.abs(dx) < 0.17 && dy < -0.09 && dy > -0.17) c = 0xFF3B2A1A;
		if (dy >= 0.17 && Math.abs(dx) < 0.28) c = 0xFF1FA8A8;
		if (Math.abs(Math.abs(dx) - 0.08) < 0.03 && Math.abs(dy + 0.02) < 0.025) c = 0xFF2B2BC8;
		return c;
	}

	@Override
	public List<String> photos() {
		return List.copyOf(photos);
	}

	/** Invented landscape, different for each file name. */
	@Override
	public boolean photoWide(String name) {
		return !tall.containsKey(name);
	}

	/** True while the torch lights the world around the player. */
	boolean lamp() {
		return book.lampOn(ME);
	}

	@Override
	public int[] photoPixels(String name, int w, int h) {
		int[] up = tall.get(name);
		if (up != null) {
			// The same array for the same question, as the game answers: a picture on the screen is not made anew for every frame.
			if (cutPhotos.size() > 60) cutPhotos.clear();
			return cutPhotos.computeIfAbsent(name + "@" + w + "x" + h, k -> com.dynacrown.pocketphone.phone.Clip.cut(up, TALL_W, TALL_H, w, h));
		}
		int[] shot = shots.get(name);
		if (shot != null) {
			int[] small = new int[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) small[y * w + x] = shot[(y * SHOT_H / h) * SHOT_W + x * SHOT_W / w];
			}
			return small;
		}
		int seed = name.hashCode();
		int[] out = new int[w * h];
		int[][] skies = {{0xFF4FA8F5, 0xFFBFE6FF}, {0xFF2B1B5E, 0xFFE8663D}, {0xFF0B1030, 0xFF241A4A}, {0xFF6FB7FF, 0xFFEAF6FF}};
		int[] sky = skies[Math.floorMod(seed, skies.length)];
		int ground = new int[] {0xFF5DBB4F, 0xFFD9C27A, 0xFF3F9A3C, 0xFFE8EEF2}[Math.floorMod(seed >> 3, 4)];
		boolean selfie = name.contains("selfie");
		for (int y = 0; y < h; y++) {
			double v = y / (double) h;
			for (int x = 0; x < w; x++) {
				double u = x / (double) w;
				double hill = 0.62 + 0.10 * Math.sin(u * 5 + seed % 7) + 0.05 * Math.sin(u * 13 + seed % 5);
				double far = 0.50 + 0.08 * Math.sin(u * 3.1 + seed % 11);
				int c;
				if (v > hill) {
					c = blend(ground, 0xFF000000, (float) ((v - hill) * 0.6));
				} else if (v > far) {
					c = blend(ground, sky[1], 0.55f);
				} else {
					c = blend(sky[0], sky[1], (float) (v / 0.6));
					double sx = 0.25 + (seed & 3) * 0.17, sy = 0.2;
					if (Math.hypot((u - sx) * w / (double) h, v - sy) < 0.07) c = 0xFFFFF0B0;
				}
				if (selfie) {
					int f = face(u, v, w / (double) h);
					if (f != 0) c = f;
				}
				out[y * w + x] = c;
			}
		}
		return out;
	}

	private static int blend(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}

	// ------------------------------------------------------------------ Bluetooth
	// Alex and Steve stand close by, and answer the way a second phone would: they accept a
	// request to connect, take the files sent to them, and play their moves. Their side speaks the
	// same packets through the same server code as a real phone.

	/** How far away the scripted players stand, in blocks. Tests move them. */
	final Map<String, Double> btDistance = new java.util.HashMap<>(Map.of(ALEX, 4.0, STEVE, 8.5, MINA, 40.0));
	/** False: the scripted phones stay silent, as phones without the mod would. */
	boolean btAnswers = true;
	/** Alex sends a photo back a few seconds after pairing. */
	boolean btAlexSendsPhoto = true;
	/** What the scripted phones received: "Alex photo 1234" (name, kind, bytes). */
	final List<String> btReceived = new ArrayList<>();
	private final Map<String, Object[]> btFiles = new java.util.HashMap<>();
	private final Map<String, int[]> btBoards = new java.util.HashMap<>();
	private int btSeq;

	private boolean btNear(String a, String b) {
		if (!a.equals(ME) && !b.equals(ME)) return true;
		return btDistance.getOrDefault(a.equals(ME) ? b : a, 99.0) <= Protocol.BT_REACH;
	}

	private String btName(String id) {
		for (Player p : onlinePlayers()) {
			if (p.id().equals(id)) return p.name();
		}
		return "?";
	}

	@Override
	public List<Nearby> nearbyPhones(double radius) {
		List<Nearby> out = new ArrayList<>();
		for (Map.Entry<String, Double> e : btDistance.entrySet()) {
			if (e.getValue() <= radius) out.add(new Nearby(e.getKey(), btName(e.getKey()), e.getValue()));
		}
		out.sort((a, b) -> Double.compare(a.distance(), b.distance()));
		return out;
	}

	private void btLater(int ticks, Runnable run) {
		later.add(new Later(tick + ticks, run));
	}

	private void btSay(String bot, String type, Object... more) {
		Map<String, Object> p = Json.map("t", type, "to", ME);
		for (int i = 0; i + 1 < more.length; i += 2) p.put((String) more[i], more[i + 1]);
		book.handle(bot, Json.write(p));
	}

	private void btBot(String bot, Map<String, Object> p) {
		if (!btAnswers || !ME.equals(Json.str(p.get("f"), ""))) return;
		switch (Json.str(p.get("t"), "")) {
			case Protocol.BT_PAIR -> {
				btLater(30, () -> btSay(bot, Protocol.BT_OK, "name", btName(bot)));
				if (bot.equals(ALEX) && btAlexSendsPhoto) btLater(130, () -> btSendPhoto(ALEX, "alex-village-2.png"));
			}
			case Protocol.BT_FILE -> btFiles.put(bot, new Object[] {Json.str(p.get("id"), ""), Json.str(p.get("kind"), ""), Json.num(p.get("parts"), 0), Json.num(p.get("size"), 0), 0L, 0L});
			case Protocol.BT_PART -> {
				Object[] file = btFiles.get(bot);
				if (file == null || !file[0].equals(Json.str(p.get("id"), ""))) return;
				file[4] = (long) file[4] + 1;
				file[5] = (long) file[5] + java.util.Base64.getDecoder().decode(Json.str(p.get("d"), "")).length;
				if ((long) file[4] < (long) file[2]) return;
				btFiles.remove(bot);
				boolean whole = (long) file[5] == (long) file[3];
				btReceived.add(btName(bot) + " " + file[1] + " " + file[5]);
				btLater(4, () -> btSay(bot, Protocol.BT_DONE, "id", file[0], "ok", whole));
			}
			case Protocol.BT_GAME -> btGame(bot, p);
			default -> {
			}
		}
	}

	private static final String FOUR = com.dynacrown.pocketphone.phone.Games.FOUR, SEA = com.dynacrown.pocketphone.phone.Games.SEA, PONG = com.dynacrown.pocketphone.phone.Games.PONG;
	/** Phone Pong: the scripted player's own table. It plays with the same rules as a phone does. */
	final Map<String, com.dynacrown.pocketphone.phone.Pong> btPongs = new java.util.HashMap<>();
	/** How far the scripted player's paddle gets in one tick, in table units. Slow enough to be beaten by a ball sent wide. */
	double btPongPace = 2.4;

	/** The scripted player follows the ball with its paddle and says what a phone would say. */
	private void btPongTick() {
		if (btPongs.isEmpty()) return;
		long now = nowMillis();
		for (Map.Entry<String, com.dynacrown.pocketphone.phone.Pong> e : new java.util.ArrayList<>(btPongs.entrySet())) {
			com.dynacrown.pocketphone.phone.Pong pong = e.getValue();
			double want = pong.waiting() ? com.dynacrown.pocketphone.phone.Pong.W / 2 : pong.ballX(now), at = pong.myPad();
			pong.movePad(at + Math.max(-btPongPace, Math.min(btPongPace, want - at)));
			for (Map<String, Object> said : pong.step(now)) {
				Map<String, Object> p = Json.map("t", Protocol.BT_GAME, "to", ME, "op", "pong");
				p.putAll(said);
				book.handle(e.getKey(), Json.write(p));
			}
			if (pong.won() || pong.lost()) btPongs.remove(e.getKey());
		}
	}
	private final Map<String, String> btKinds = new java.util.HashMap<>();
	/** Sea Battle: the scripted player's own sea (0 water, 1 ship, 2 our shot into water, 3 our hit). Its board is what it knows of ours. */
	final Map<String, int[]> btFleets = new java.util.HashMap<>();
	/** What lays out the scripted player's ships: the same sea every time, so that a test knows where they are. */
	long btSeaSeed = 11;

	/** A scripted player at a game: it accepts, and answers every move with one of its own. */
	private void btGame(String bot, Map<String, Object> p) {
		String op = Json.str(p.get("op"), "");
		int[] board = btBoards.get(bot);
		String kind = btKinds.getOrDefault(bot, com.dynacrown.pocketphone.phone.Games.TTT);
		int cell = (int) Json.num(p.get("cell"), -1);
		switch (op) {
			case "invite" -> {
				String game = Json.str(p.get("game"), com.dynacrown.pocketphone.phone.Games.TTT);
				btKinds.put(bot, game);
				btBoards.put(bot, new int[com.dynacrown.pocketphone.phone.Games.cells(game)]);
				if (game.equals(SEA)) {
					boolean[] fleet = com.dynacrown.pocketphone.phone.Games.seaFleet(new java.util.Random(btSeaSeed));
					int[] own = new int[fleet.length];
					for (int i = 0; i < own.length; i++) own[i] = fleet[i] ? 1 : 0;
					btFleets.put(bot, own);
				}
				btPongs.remove(bot);
				btLater(25, () -> {
					btSay(bot, Protocol.BT_GAME, "op", "accept");
					// Who is invited receives the first serve.
					if (game.equals(PONG) && btBoards.containsKey(bot)) btPongs.put(bot, new com.dynacrown.pocketphone.phone.Pong(false, nowMillis(), new java.util.Random(5)));
				});
			}
			case "quit" -> {
				btBoards.remove(bot);
				btPongs.remove(bot);
			}
			case "pong" -> {
				com.dynacrown.pocketphone.phone.Pong pong = btPongs.get(bot);
				if (pong != null) pong.hear(p, nowMillis());
			}
			case "move" -> {
				if (board == null) return;
				if (kind.equals(SEA)) {
					int[] own = btFleets.get(bot);
					if (cell < 0 || cell >= own.length || own[cell] > 1) return;
					boolean hit = own[cell] == 1;
					own[cell] = hit ? 3 : 2;
					boolean sunk = true;
					for (int c : own) sunk &= c != 1;
					boolean over = sunk;
					btLater(5, () -> btSay(bot, Protocol.BT_GAME, "op", "result", "cell", cell, "hit", hit, "over", over));
					if (!sunk) btLater(22, () -> btShoot(bot));
				} else if (kind.equals(FOUR)) {
					int at = com.dynacrown.pocketphone.phone.Games.fourDrop(board, cell);
					if (at < 0) return;
					board[at] = 2;
					btLater(20, () -> btDrop(bot));
				} else {
					if (cell < 0 || cell > 8 || board[cell] != 0) return;
					board[cell] = 2;
					btLater(20, () -> btMove(bot));
				}
			}
			case "result" -> {
				if (board != null && kind.equals(SEA) && cell >= 0 && cell < board.length) board[cell] = Json.bool(p.get("hit"), false) ? 2 : 1;
			}
			default -> {
			}
		}
	}

	/** Four in a Row: win if possible, else stop a win, else as near the middle as there is room. */
	private void btDrop(String bot) {
		int[] board = btBoards.get(bot);
		if (board == null || com.dynacrown.pocketphone.phone.Games.fourLine(board, 2) != null) return;
		int choice = -1;
		for (int who = 1; who <= 2 && choice < 0; who++) {
			for (int col = 0; col < 7 && choice < 0; col++) {
				int at = com.dynacrown.pocketphone.phone.Games.fourDrop(board, col);
				if (at < 0) continue;
				board[at] = who;
				if (com.dynacrown.pocketphone.phone.Games.fourLine(board, who) != null) choice = col;
				board[at] = 0;
			}
		}
		for (int col : new int[] {3, 2, 4, 1, 5, 0, 6}) {
			if (choice < 0 && com.dynacrown.pocketphone.phone.Games.fourDrop(board, col) >= 0) choice = col;
		}
		if (choice < 0) return;
		board[com.dynacrown.pocketphone.phone.Games.fourDrop(board, choice)] = 1;
		btSay(bot, Protocol.BT_GAME, "op", "move", "cell", choice);
	}

	/** Sea Battle: next to a hit if there is one to follow up, else somewhere it has not tried. */
	private void btShoot(String bot) {
		int[] board = btBoards.get(bot);
		if (board == null) return;
		int n = com.dynacrown.pocketphone.phone.Games.SEA_N, choice = -1;
		for (int i = 0; i < board.length && choice < 0; i++) {
			if (board[i] != 2) continue;
			for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int c = i % n + d[0], r = i / n + d[1];
				if (choice < 0 && c >= 0 && c < n && r >= 0 && r < n && board[r * n + c] == 0) choice = r * n + c;
			}
		}
		// Every second cell first, like the squares of one colour on a chess board; no ship of two can hide from that.
		for (int pass = 0; pass < 2 && choice < 0; pass++) {
			for (int k = 0; k < board.length && choice < 0; k++) {
				int i = (k * 7 + 3) % board.length;
				if (board[i] == 0 && (i % n + i / n) % 2 == pass) choice = i;
			}
		}
		if (choice < 0) return;
		// Marked as tried at once; what it hit, we tell.
		board[choice] = 1;
		btSay(bot, Protocol.BT_GAME, "op", "move", "cell", choice);
	}

	/** The scripted player's move: win if possible, else stop a win, else the middle, a corner, anything. On its board 1 is its own mark. */
	private void btMove(String bot) {
		int[] board = btBoards.get(bot);
		if (board == null || com.dynacrown.pocketphone.phone.Bluetooth.lineOf(board, 2) != null) return;
		int choice = -1;
		for (int who = 1; who <= 2 && choice < 0; who++) {
			for (int i = 0; i < 9 && choice < 0; i++) {
				if (board[i] != 0) continue;
				board[i] = who;
				if (com.dynacrown.pocketphone.phone.Bluetooth.lineOf(board, who) != null) choice = i;
				board[i] = 0;
			}
		}
		for (int i : new int[] {4, 0, 2, 6, 8, 1, 3, 5, 7}) {
			if (choice < 0 && board[i] == 0) choice = i;
		}
		if (choice < 0) return;
		board[choice] = 1;
		btSay(bot, Protocol.BT_GAME, "op", "move", "cell", choice);
	}

	/** A scripted player sends one of its pictures, part by part, as a phone does. */
	void btSendPhoto(String bot, String name) {
		byte[] data = png(photoPixels(name, SHOT_W, SHOT_H));
		int per = Protocol.BT_PART_CHARS / 4 * 3, parts = (data.length + per - 1) / per;
		String id = "bot-" + (++btSeq);
		btSay(bot, Protocol.BT_FILE, "id", id, "kind", "photo", "size", data.length, "parts", parts);
		for (int i = 0; i < parts; i++) {
			int n = i;
			btLater(1 + i / 2, () -> btSay(bot, Protocol.BT_PART, "id", id, "i", n,
					"d", java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(data, n * per, Math.min(data.length, (n + 1) * per)))));
		}
	}

	private static byte[] png(int[] px) {
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(SHOT_W, SHOT_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, SHOT_W, SHOT_H, px, 0, SHOT_W);
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		try {
			javax.imageio.ImageIO.write(img, "png", out);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	@Override
	public byte[] photoData(String name) {
		return photos.contains(name) ? png(photoPixels(name, SHOT_W, SHOT_H)) : null;
	}

	@Override
	public String savePhoto(String from, byte[] data) {
		java.awt.image.BufferedImage img;
		try {
			img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
		} catch (java.io.IOException | RuntimeException e) {
			return null;
		}
		if (img == null || img.getWidth() < 1 || img.getHeight() < 1 || img.getWidth() > 4096 || img.getHeight() > 4096) return null;
		int[] px = new int[SHOT_W * SHOT_H];
		for (int y = 0; y < SHOT_H; y++) {
			for (int x = 0; x < SHOT_W; x++) px[y * SHOT_W + x] = 0xFF000000 | img.getRGB(x * img.getWidth() / SHOT_W, y * img.getHeight() / SHOT_H);
		}
		photoSeq++;
		String name = String.format("2026-12-28_10.%02d.00_bt.png", photoSeq);
		photos.add(0, name);
		shots.put(name, px);
		return name;
	}

	@Override
	public boolean deletePhoto(String name) {
		shots.remove(name);
		tall.remove(name);
		return photos.remove(name);
	}

	@Override
	public String clipboard() {
		return "pasted text";
	}

	/** What the phone copied last, and how many times it has copied; the page fetches the text. */
	String copied = "";
	long copies;

	@Override
	public void copyToClipboard(String text) {
		copied = text == null ? "" : text;
		copies++;
	}

	/** A zombie appears 14 blocks away, walks up to 5 blocks, waits a while and wanders off again. */
	void lurk() {
		lurkFrom = tick;
	}

	/** Distance of the visiting zombie from the player, or -1 when there is none. */
	private double lurkDistance() {
		if (lurkFrom < 0) return -1;
		long t = tick - lurkFrom;
		if (t < 90) return 14 - 9 * t / 90.0;
		if (t < 290) return 5;
		if (t < 420) return 5 + 20 * (t - 290) / 130.0;
		lurkFrom = -1;
		return -1;
	}

	@Override
	public List<Mob> nearbyMobs(double radius) {
		List<Mob> out = new ArrayList<>();
		if (!emptyWorld && dim.equals("minecraft:overworld")) {
			for (Wanderer w : CREATURES) {
				double x = homeX + w.ax + w.reach * Math.sin(tick * w.pace + w.phase);
				double z = homeZ + w.az + w.reach * Math.cos(tick * w.pace * 0.8 + w.phase);
				Mob m = new Mob(w.type, w.name, x, homeY + w.dy, z, w.hostile);
				if (m.distance(px, py, pz) <= radius) out.add(m);
			}
		}
		double d = lurkDistance();
		if (d >= 0 && d <= radius) {
			// It comes from behind and to the left, where you would not see it.
			double a = Math.toRadians(yawDeg + 140);
			out.add(new Mob("minecraft:zombie", "Zombie", px - Math.sin(a) * d, py, pz + Math.cos(a) * d, true));
		}
		return out;
	}

	/** Brighter and darker patches as the player walks, as if torches stood here and there. */
	@Override
	public int blockLight() {
		if (dim.equals("minecraft:the_nether")) return 9;
		double v = Math.sin(px * 0.45) + Math.cos(pz * 0.45);
		return Math.max(0, Math.min(14, (int) Math.round((v - 0.2) * 9)));
	}

	@Override
	public int skyLight() {
		return dim.equals("minecraft:overworld") ? 15 : 0;
	}

	@Override
	public String biome() {
		return switch (dim) {
			case "minecraft:the_nether" -> "Crimson Forest";
			case "minecraft:the_end" -> "The End";
			default -> "Plains";
		};
	}

	@Override
	public long nowMillis() {
		return manualNow >= 0 ? manualNow : System.currentTimeMillis();
	}
}

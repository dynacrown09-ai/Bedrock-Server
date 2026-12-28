package com.dynacrown.pocketphone.preview;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Social;

/**
 * Pretend game for the preview. The world data is made up, but messages go through the real
 * server-side code ({@link PhoneServer}), with a few scripted players answering.
 */
final class FakeHost implements Host {
	static final String ME = "00000000-0000-0000-0000-000000000001";
	static final String ALEX = "00000000-0000-0000-0000-000000000002";
	static final String STEVE = "00000000-0000-0000-0000-000000000003";
	static final String MINA = "00000000-0000-0000-0000-000000000004";
	static final String OLD = "00000000-0000-0000-0000-000000000005";

	private record Later(long at, Runnable run) {
	}

	private static final String[] REPLIES = {
		"ok!", "on my way", "haha nice", "where are you?", "bring some torches", "found diamonds at y -58",
		"brb, creeper", "meet at spawn?", "sure", "sounds good",
	};

	final Path dir;
	final List<String> events = new ArrayList<>();
	private final Deque<String> inbox = new ArrayDeque<>();
	private final List<Later> later = new ArrayList<>();
	private final List<String> photos = new ArrayList<>();
	private final PhoneServer book;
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
	boolean moving = true;
	boolean serverMod = true;
	long tick;
	/** When not negative, the time the phone sees; lets tests and screenshots control game time. */
	long manualNow = -1;
	/** Set by the phone; the preview window reacts to them. */
	boolean wantClose;
	boolean photoRequested;
	boolean photoSelfie;
	String alertTitle;
	String alertBody;
	int alertTicks;

	FakeHost(Path dir) {
		this.dir = dir;
		book = new PhoneServer(this::deliver, () -> System.currentTimeMillis() + skew);
		book.join(ME, "Dynacrown");
		book.join(ALEX, "Alex");
		book.join(STEVE, "Steve");
		book.join(MINA, "Mina_Builds");
		book.join(OLD, "RedstoneRob");
		book.leave(OLD);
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
		social(STEVE, -9 * 3600_000L, Protocol.DB_POST, "text", "Sunset from the top of the mountain", "img", Social.encode(photoPixels("steve-sunset-1.png", Protocol.IMG_W, Protocol.IMG_H)));
		social(ALEX, -9 * 3600_000L + 60_000, Protocol.DB_LIKE, "id", 2);
		social(MINA, -8 * 3600_000L, Protocol.DB_LIKE, "id", 2);
		social(MINA, -8 * 3600_000L + 5000, Protocol.DB_COMMENT, "id", 2, "text", "wow, where is that?");
		social(STEVE, -7 * 3600_000L, Protocol.DB_COMMENT, "id", 2, "text", "north of spawn, around -200 900");
		social(ME, -6 * 3600_000L, Protocol.DB_POST, "text", "Bridge is done at last!", "img", Social.encode(photoPixels("my-bridge-4.png", Protocol.IMG_W, Protocol.IMG_H)));
		social(ALEX, -5 * 3600_000L, Protocol.DB_LIKE, "id", 3);
		social(ALEX, -5 * 3600_000L + 5000, Protocol.DB_COMMENT, "id", 3, "text", "looks great");
		social(MINA, -90 * 60_000L, Protocol.DB_POST, "text", "Looking for builders for a castle project. Bring stone bricks and ideas!");
		social(ALEX, -12 * 60_000L, Protocol.DB_POST, "text", "Found a village with a blacksmith", "img", Social.encode(photoPixels("alex-village-2.png", Protocol.IMG_W, Protocol.IMG_H)));
		social(STEVE, -10 * 60_000L, Protocol.DB_LIKE, "id", 5);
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

	/** One of the scripted players posts something new. */
	void friendPosts() {
		String[] texts = {"Anyone want to trade emeralds?", "New house, what do you think?", "Just beat the Ender Dragon!", "Lost in a cave again..."};
		int n = postSeq++;
		String who = new String[] {ALEX, STEVE, MINA}[n % 3];
		boolean pic = n % 2 == 1;
		social(who, 0, Protocol.DB_POST, "text", texts[n % texts.length], "img", pic ? Social.encode(photoPixels("friend-post-" + n + ".png", Protocol.IMG_W, Protocol.IMG_H)) : "");
	}

	/** Packets from the server arrive here; ours go to the phone, the rest to the scripted players. */
	private void deliver(String id, String json) {
		if (id.equals(ME)) {
			inbox.add(json);
			return;
		}
		Map<String, Object> p = Json.readObject(json);
		if (!seeding) react(id, p);
		if (!Protocol.MSG.equals(Json.str(p.get("t"), "")) || !ME.equals(Json.str(p.get("f"), ""))) return;
		if (seeding || id.equals(OLD)) return;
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
		if (alertTicks > 0) alertTicks--;
		if (moving) {
			yawDeg += 0.35f;
			px += -Math.sin(Math.toRadians(yawDeg)) * 0.08;
			pz += Math.cos(Math.toRadians(yawDeg)) * 0.08;
		}
		for (int i = 0; i < later.size(); i++) {
			if (later.get(i).at <= tick) later.remove(i--).run.run();
		}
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
		return 18;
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
		if (serverMod) book.handle(ME, json);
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
		photos.add(0, String.format("2026-12-28_09.%02d.%02d%s.png", photoSeq, (int) (tick % 60), photoSelfie ? "_selfie" : ""));
	}

	@Override
	public List<String> photos() {
		return List.copyOf(photos);
	}

	/** Invented landscape, different for each file name. */
	@Override
	public int[] photoPixels(String name, int w, int h) {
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
					double dx = (u - 0.5) * w / (double) h, dy = v - 0.62;
					if (Math.abs(dx) < 0.17 && Math.abs(dy) < 0.17) c = 0xFFC6916B;
					if (Math.abs(dx) < 0.17 && dy < -0.09 && dy > -0.17) c = 0xFF3B2A1A;
					if (dy >= 0.17 && Math.abs(dx) < 0.28) c = 0xFF1FA8A8;
					if (Math.abs(Math.abs(dx) - 0.08) < 0.03 && Math.abs(dy + 0.02) < 0.025) c = 0xFF2B2BC8;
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

	@Override
	public boolean deletePhoto(String name) {
		return photos.remove(name);
	}

	@Override
	public String clipboard() {
		return "pasted text";
	}

	@Override
	public long nowMillis() {
		return manualNow >= 0 ? manualNow : System.currentTimeMillis();
	}
}

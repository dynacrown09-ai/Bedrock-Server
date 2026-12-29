package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;

/** The phone's own saved data: settings, notes, waypoints, scores and screen time. Stored as one JSON file on the client. */
public final class Store {
	public static final int MAX_NOTES = 50;
	public static final int MAX_WAYPOINTS = 100;

	public static final class Note {
		public String text = "";
		public long time;
	}

	public static final class Waypoint {
		public String name = "";
		public int x;
		public int y;
		public int z;
		public String dim = "minecraft:overworld";
		public int color;
	}

	private final Path file;

	public int wallpaper = Wallpaper.DEFAULT;
	public int accent;
	public boolean lockScreen = true;
	public boolean bluetooth;
	/** The passcode is never kept itself: only a salt and what both hash to. Empty = no passcode. */
	private String passSalt = "";
	private String passHash = "";
	/** Wrong tries in a row, and the time before which no further try is taken. */
	public int passFails;
	public long passUntil;
	public static final int CODE_LEN = 4;
	/** Dyna Cloud: the player this phone last signed in as, and the key the server gave it for next time. */
	public String cloudId = "";
	public String cloudToken = "";

	public boolean hasPasscode() {
		return !passHash.isEmpty();
	}

	/** Sets the passcode; anything but {@link #CODE_LEN} digits is refused. */
	public boolean setPasscode(String code) {
		if (code == null || !code.matches("[0-9]{" + CODE_LEN + "}")) return false;
		byte[] salt = new byte[12];
		new java.security.SecureRandom().nextBytes(salt);
		passSalt = java.util.HexFormat.of().formatHex(salt);
		passHash = hash(passSalt, code);
		passFails = 0;
		passUntil = 0;
		return true;
	}

	public void clearPasscode() {
		passSalt = "";
		passHash = "";
		passFails = 0;
		passUntil = 0;
	}

	public boolean checkPasscode(String code) {
		if (!hasPasscode() || code == null) return false;
		return java.security.MessageDigest.isEqual(hash(passSalt, code).getBytes(StandardCharsets.UTF_8), passHash.getBytes(StandardCharsets.UTF_8));
	}

	private static String hash(String salt, String code) {
		try {
			java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
			byte[] d = (salt + ":" + code).getBytes(StandardCharsets.UTF_8);
			for (int i = 0; i < 20_000; i++) d = md.digest(d);
			return java.util.HexFormat.of().formatHex(d);
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
	public boolean sounds = true;
	public boolean clock24 = true;
	public boolean notifications = true;
	/** Mob Checker: warn when a monster comes close, and how far the radar looks. */
	public boolean mobAlarm = true;
	public int radarRange = 32;
	/**
	 * ChatGPT app: the address of the ChatGPT server and its access code (not an OpenAI key: that
	 * never leaves the server), whether game details go along with a question, and the chat last open.
	 */
	public String aiUrl = "";
	public String aiCode = "";
	public boolean aiShare = true;
	public String aiChat = "";
	/** Ids of the apps installed from the DynaAPP Store, in the order they were installed. */
	private final List<String> apps = new ArrayList<>();
	public static final int MAX_APPS = 40;
	public final List<Note> notes = new ArrayList<>();
	/** Screen time records. */
	public final Usage usage = new Usage();
	/** Best score per game. */
	public final Map<String, Integer> scores = new LinkedHashMap<>();
	/** Small texts that apps keep: a drawing, running timers, a world seed. */
	public static final int MAX_DATA = 64;
	public static final int MAX_DATA_CHARS = 8000;
	private final Map<String, String> data = new LinkedHashMap<>();
	private final Map<String, List<Waypoint>> waypoints = new LinkedHashMap<>();
	/** Id of the waypoint being tracked per world, or absent. */
	public String lastError;

	private Store(Path file) {
		this.file = file;
	}

	public List<String> apps() {
		return java.util.Collections.unmodifiableList(apps);
	}

	public boolean installed(String id) {
		return apps.contains(id);
	}

	/** Puts an app on the phone. Returns false when it is there already or the id is not usable. */
	public boolean install(String id) {
		if (id == null || id.isEmpty() || id.length() > 32 || apps.contains(id) || apps.size() >= MAX_APPS) return false;
		apps.add(id);
		return true;
	}

	public boolean uninstall(String id) {
		return apps.remove(id);
	}

	/** What an app kept under this key; empty when nothing. */
	public String data(String key) {
		return data.getOrDefault(key, "");
	}

	/** Keeps a text for an app; an empty text forgets the key. Returns false when it does not fit. */
	public boolean data(String key, String value) {
		if (key == null || key.isEmpty() || key.length() > 48) return false;
		if (value == null || value.isEmpty()) {
			data.remove(key);
			return true;
		}
		if (value.length() > MAX_DATA_CHARS || (!data.containsKey(key) && data.size() >= MAX_DATA)) return false;
		data.put(key, value);
		return true;
	}

	public int score(String game) {
		return scores.getOrDefault(game, 0);
	}

	/** Records a score if it beats the best so far. Returns true when it is a new best. */
	public boolean submitScore(String game, int score) {
		if (score <= score(game)) return false;
		scores.put(game, score);
		return true;
	}

	public List<Waypoint> waypoints(String world) {
		return waypoints.computeIfAbsent(world, k -> new ArrayList<>());
	}

	private static String cut(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	public static Store load(Path dir) {
		Store s = new Store(dir == null ? null : dir.resolve("phone.json"));
		if (s.file == null || !Files.isRegularFile(s.file)) return s;
		try {
			Map<String, Object> root = Json.obj(Json.read(Files.readString(s.file, StandardCharsets.UTF_8)));
			Map<String, Object> set = Json.obj(root.get("settings"));
			s.wallpaper = (int) Json.num(set.get("wallpaper"), Wallpaper.DEFAULT);
			s.accent = (int) Json.num(set.get("accent"), 0);
			s.lockScreen = Json.bool(set.get("lockScreen"), true);
			s.bluetooth = Json.bool(set.get("bluetooth"), false);
			Map<String, Object> cloud = Json.obj(root.get("cloud"));
			s.cloudId = Json.str(cloud.get("id"), "");
			s.cloudToken = Json.str(cloud.get("token"), "");
			if (s.cloudId.length() > 64 || s.cloudToken.length() > 64) {
				s.cloudId = "";
				s.cloudToken = "";
			}
			Map<String, Object> pass = Json.obj(root.get("passcode"));
			String salt = Json.str(pass.get("salt"), ""), hashed = Json.str(pass.get("hash"), "");
			if (salt.matches("[0-9a-f]{24}") && hashed.matches("[0-9a-f]{64}")) {
				s.passSalt = salt;
				s.passHash = hashed;
				s.passFails = (int) Math.max(0, Math.min(1000, Json.num(pass.get("fails"), 0)));
				s.passUntil = Json.num(pass.get("until"), 0);
			}
			s.sounds = Json.bool(set.get("sounds"), true);
			s.clock24 = Json.bool(set.get("clock24"), true);
			s.notifications = Json.bool(set.get("notifications"), true);
			s.mobAlarm = Json.bool(set.get("mobAlarm"), true);
			long range = Json.num(set.get("radarRange"), 32);
			s.radarRange = range == 16 || range == 64 ? (int) range : 32;
			for (Object o : Json.list(root.get("apps"))) s.install(Json.str(o, ""));
			Map<String, Object> ai = Json.obj(root.get("assistant"));
			s.aiUrl = cut(Json.str(ai.get("url"), ""), Assistant.MAX_URL);
			s.aiCode = cut(Json.str(ai.get("code"), ""), Assistant.MAX_CODE);
			s.aiShare = Json.bool(ai.get("share"), true);
			s.aiChat = cut(Json.str(ai.get("chat"), ""), 32);
			for (Object o : Json.list(root.get("notes"))) {
				if (s.notes.size() >= MAX_NOTES) break;
				Map<String, Object> m = Json.obj(o);
				Note n = new Note();
				n.text = Json.str(m.get("text"), "");
				n.time = Json.num(m.get("time"), 0);
				s.notes.add(n);
			}
			s.usage.fromJson(Json.obj(root.get("usage")));
			for (Map.Entry<String, Object> e : Json.obj(root.get("scores")).entrySet()) {
				s.scores.put(e.getKey(), (int) Math.max(0, Math.min(Integer.MAX_VALUE, Json.num(e.getValue(), 0))));
			}
			for (Map.Entry<String, Object> e : Json.obj(root.get("data")).entrySet()) {
				s.data(e.getKey(), Json.str(e.getValue(), ""));
			}
			for (Map.Entry<String, Object> e : Json.obj(root.get("waypoints")).entrySet()) {
				List<Waypoint> list = s.waypoints(e.getKey());
				for (Object o : Json.list(e.getValue())) {
					if (list.size() >= MAX_WAYPOINTS) break;
					Map<String, Object> m = Json.obj(o);
					Waypoint w = new Waypoint();
					w.name = Json.str(m.get("name"), "Waypoint");
					w.x = (int) Json.num(m.get("x"), 0);
					w.y = (int) Json.num(m.get("y"), 0);
					w.z = (int) Json.num(m.get("z"), 0);
					w.dim = Json.str(m.get("dim"), "minecraft:overworld");
					w.color = (int) Json.num(m.get("color"), 0);
					list.add(w);
				}
			}
		} catch (IOException | RuntimeException e) {
			// A damaged file must never stop the phone from opening: keep it aside and start fresh.
			s.lastError = "Could not read saved phone data";
			try {
				Files.move(s.file, s.file.resolveSibling("phone.json.broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) {
				// nothing else we can do
			}
		}
		return s;
	}

	/** Writes the file atomically. Returns false (and sets {@link #lastError}) when it fails. */
	public boolean save() {
		if (file == null) return true;
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("settings", Json.map("wallpaper", wallpaper, "accent", accent, "lockScreen", lockScreen,
				"sounds", sounds, "clock24", clock24, "notifications", notifications,
				"mobAlarm", mobAlarm, "radarRange", radarRange, "bluetooth", bluetooth));
		if (!cloudId.isEmpty()) root.put("cloud", Json.map("id", cloudId, "token", cloudToken));
		if (hasPasscode()) root.put("passcode", Json.map("salt", passSalt, "hash", passHash, "fails", passFails, "until", passUntil));
		root.put("apps", new ArrayList<Object>(apps));
		root.put("assistant", Json.map("url", aiUrl, "code", aiCode, "share", aiShare, "chat", aiChat));
		List<Object> ns = new ArrayList<>();
		for (Note n : notes) ns.add(Json.map("text", n.text, "time", n.time));
		root.put("notes", ns);
		Map<String, Object> wp = new LinkedHashMap<>();
		for (Map.Entry<String, List<Waypoint>> e : waypoints.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			List<Object> l = new ArrayList<>();
			for (Waypoint w : e.getValue()) {
				l.add(Json.map("name", w.name, "x", w.x, "y", w.y, "z", w.z, "dim", w.dim, "color", w.color));
			}
			wp.put(e.getKey(), l);
		}
		root.put("waypoints", wp);
		root.put("scores", new LinkedHashMap<String, Object>(scores));
		root.put("usage", usage.toJson());
		root.put("data", new LinkedHashMap<String, Object>(data));
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling("phone.json.tmp");
			Files.writeString(tmp, Json.write(root), StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			lastError = null;
			return true;
		} catch (IOException e) {
			lastError = "Could not save phone data";
			return false;
		}
	}
}

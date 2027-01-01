package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Dyna Cloud: the account a phone signs in to. Until a player has signed in, the server does
 * nothing else for their phone: no messages, no DynaBook, no DynaTok, no Bluetooth.
 *
 * <p>The account belongs to the player the connection says it is; the name is never taken from a
 * packet. What the password adds is this: on a server where anyone can join under any name, a
 * stranger with your name still cannot read your messages or post as you.
 *
 * <p>Passwords are not kept. Kept are a random salt and what PBKDF2 makes of both, so a stolen
 * file does not give the passwords away quickly. After a sign-in the phone gets a random key; with
 * it the phone signs in by itself the next time. Of the keys, too, only a hash is kept.
 *
 * <p>It also keeps each player's face (8 by 8 pixels of their skin), which their phone hands in
 * after signing in, and gives it to the phones that ask.
 */
public final class CloudBook {
	/** Told when a player has signed in, and when they are no longer. */
	public interface Gate {
		void in(String id, String name);

		void out(String id);
	}

	private static final String FILE = "dynacloud.json";
	private static final int ROUNDS = 60_000;
	private static final int KEYS_KEPT = 3;
	private static final long TRY_EVERY_MS = 1000;
	private static final long RATE_WINDOW_MS = 4000;
	private static final int RATE_MAX = 30;

	private static final class Account {
		String name = "";
		byte[] salt;
		byte[] hash;
		int rounds;
		long created;
		/** Hashes of the keys phones may sign in with; the oldest first. */
		final List<String> keys = new ArrayList<>();
		int fails;
		long until;
	}

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Gate gate;
	private final SecureRandom random = new SecureRandom();
	private final Map<String, Account> accounts = new LinkedHashMap<>();
	private final Map<String, byte[]> faces = new HashMap<>();
	/** Who is connected, with their name, and who of them has signed in. */
	private final Map<String, String> online = new LinkedHashMap<>();
	private final Set<String> in = new HashSet<>();
	/** The key each signed-in phone came in with, so that signing out can end exactly that one. */
	private final Map<String, String> keyInUse = new HashMap<>();
	private final Map<String, Deque<Long>> recent = new HashMap<>();
	private final Map<String, Long> lastTry = new HashMap<>();
	private boolean dirty;

	public CloudBook(MessageBook.Out out, LongSupplier clock, Gate gate) {
		this.out = out;
		this.clock = clock;
		this.gate = gate;
	}

	public void join(String id, String name) {
		if (id == null || id.isEmpty()) return;
		online.put(id, name == null ? "" : name);
		Account a = accounts.get(id);
		if (a != null && name != null && !name.isEmpty() && !name.equals(a.name)) {
			a.name = name;
			dirty = true;
		}
	}

	public void leave(String id) {
		exit(id);
		online.remove(id);
		recent.remove(id);
		lastTry.remove(id);
	}

	/** True when this player has signed in on this connection. */
	public boolean signedIn(String id) {
		return in.contains(id);
	}

	public boolean hasAccount(String id) {
		return accounts.containsKey(id);
	}

	public int accounts() {
		return accounts.size();
	}

	/**
	 * Takes a connected player as signed in without a password. For players the server speaks for
	 * itself, such as the scripted ones of the preview.
	 */
	public void admit(String id) {
		if (online.containsKey(id)) enter(id, null);
	}

	/** Signs a player out from the server's side. Their account stays. */
	public void dismiss(String id) {
		exit(id);
	}

	/**
	 * Deletes a player's account, for a server owner whose player forgot the password. The player
	 * is signed out and can make a new account; what they wrote stays theirs.
	 */
	public boolean forget(String id) {
		exit(id);
		if (accounts.remove(id) == null) return false;
		dirty = true;
		if (online.containsKey(id)) state(id);
		return true;
	}

	/** Sets a face from the server's side: 64 pixels, 0xRRGGBB. */
	public void face(String id, int[] pixels) {
		if (pixels == null || pixels.length != Protocol.FACE_SIZE * Protocol.FACE_SIZE) return;
		byte[] b = new byte[Protocol.FACE_BYTES];
		for (int i = 0; i < pixels.length; i++) {
			b[i * 3] = (byte) (pixels[i] >> 16);
			b[i * 3 + 1] = (byte) (pixels[i] >> 8);
			b[i * 3 + 2] = (byte) pixels[i];
		}
		setFace(id, b);
	}

	// ---------------------------------------------------------------- packets

	public void handle(String id, Map<String, Object> p) {
		if (!online.containsKey(id)) return;
		long now = clock.getAsLong();
		if (!allow(id, now)) return;

		switch (Json.str(p.get("t"), "")) {
			case Protocol.CLOUD_HELLO -> {
				if (!in.contains(id)) {
					Account a = accounts.get(id);
					String key = Json.str(p.get("token"), "");
					if (a != null && !key.isEmpty() && key.length() <= 64) {
						String hashed = hashKey(key);
						for (String k : a.keys) {
							if (MessageDigest.isEqual(k.getBytes(StandardCharsets.UTF_8), hashed.getBytes(StandardCharsets.UTF_8))) {
								enter(id, hashed);
								break;
							}
						}
					}
				}
				state(id);
			}
			case Protocol.CLOUD_NEW -> create(id, Json.str(p.get("pass"), ""), now);
			case Protocol.CLOUD_IN -> signIn(id, Json.str(p.get("pass"), ""), now);
			case Protocol.CLOUD_OUT -> {
				// Signing out is for every phone of this player: no remembered sign-in is left
				// anywhere, so a phone that was lent out or lost cannot get back in.
				Account a = accounts.get(id);
				if (a != null && in.contains(id) && !a.keys.isEmpty()) {
					a.keys.clear();
					dirty = true;
				}
				exit(id);
				state(id);
			}
			case Protocol.CLOUD_FACE -> {
				if (!in.contains(id)) return;
				byte[] b;
				try {
					String d = Json.str(p.get("d"), "");
					b = d.length() > Protocol.FACE_BYTES * 2 ? null : Base64.getDecoder().decode(d);
				} catch (IllegalArgumentException e) {
					b = null;
				}
				if (b != null && b.length == Protocol.FACE_BYTES) setFace(id, b);
			}
			case Protocol.CLOUD_FACES -> {
				if (!in.contains(id)) return;
				List<Object> list = new ArrayList<>();
				Set<String> seen = new HashSet<>();
				for (Object o : Json.list(p.get("ids"))) {
					String who = Json.str(o, "");
					if (who.isEmpty() || who.length() > 64 || !seen.add(who)) continue;
					if (list.size() >= Protocol.FACES_PER_ASK) break;
					byte[] f = faces.get(who);
					list.add(Json.map("id", who, "d", f == null ? "" : Base64.getEncoder().encodeToString(f)));
				}
				if (!list.isEmpty()) out.send(id, Json.write(Json.map("t", Protocol.CLOUD_GOT, "faces", list)));
			}
			default -> {
			}
		}
	}

	/** What a phone that has not signed in is told when it asks for anything else. */
	public void refuse(String id) {
		if (online.containsKey(id) && allow(id, clock.getAsLong())) state(id);
	}

	/** Thirty packets in four seconds; what comes on top is dropped unanswered. */
	private boolean allow(String id, long now) {
		Deque<Long> times = recent.computeIfAbsent(id, k -> new ArrayDeque<>());
		while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
		if (times.size() >= RATE_MAX) return false;
		times.addLast(now);
		return true;
	}

	private void state(String id) {
		Account a = accounts.get(id);
		long wait = a == null ? 0 : Math.max(0, a.until - clock.getAsLong());
		out.send(id, Json.write(Json.map("t", Protocol.CLOUD_STATE, "account", a != null, "in", in.contains(id),
				"name", online.getOrDefault(id, ""), "wait", wait)));
	}

	private void err(String id, String text, long wait) {
		out.send(id, Json.write(Json.map("t", Protocol.CLOUD_ERR, "text", text, "wait", wait)));
	}

	/** Null when the password will do, else what is wrong with it. */
	public static String problem(String pass, String name) {
		if (pass == null || pass.length() < Protocol.PASS_MIN) return "At least " + Protocol.PASS_MIN + " characters";
		if (pass.length() > Protocol.PASS_MAX) return "At most " + Protocol.PASS_MAX + " characters";
		for (int i = 0; i < pass.length(); i++) {
			if (pass.charAt(i) < ' ' || pass.charAt(i) == 127) return "Letters, digits and signs only";
		}
		if (name != null && !name.isEmpty() && pass.equalsIgnoreCase(name)) return "Not your name";
		if (pass.chars().distinct().count() < 3) return "Too easy to guess";
		return null;
	}

	private boolean tooSoon(String id, long now) {
		Long last = lastTry.get(id);
		if (last != null && now - last < TRY_EVERY_MS) {
			err(id, "Slow down a little", 0);
			return true;
		}
		lastTry.put(id, now);
		return false;
	}

	private void create(String id, String pass, long now) {
		if (in.contains(id)) {
			state(id);
			return;
		}
		if (accounts.containsKey(id)) {
			err(id, "You have an account. Sign in", 0);
			state(id);
			return;
		}
		if (tooSoon(id, now)) return;
		String problem = problem(pass, online.get(id));
		if (problem != null) {
			err(id, problem, 0);
			return;
		}
		Account a = new Account();
		a.name = online.getOrDefault(id, "");
		a.salt = new byte[16];
		random.nextBytes(a.salt);
		a.rounds = ROUNDS;
		a.hash = hash(pass, a.salt, a.rounds);
		a.created = now;
		accounts.put(id, a);
		welcome(id, a);
	}

	private void signIn(String id, String pass, long now) {
		if (in.contains(id)) {
			state(id);
			return;
		}
		Account a = accounts.get(id);
		if (a == null) {
			err(id, "No account yet", 0);
			state(id);
			return;
		}
		if (now < a.until) {
			err(id, "Too many tries. Wait " + seconds(a.until - now), a.until - now);
			return;
		}
		if (tooSoon(id, now)) return;
		boolean right = pass.length() <= Protocol.PASS_MAX && MessageDigest.isEqual(a.hash, hash(pass, a.salt, a.rounds));
		if (!right) {
			a.fails++;
			dirty = true;
			if (a.fails >= Protocol.PASS_TRIES) {
				a.until = now + (a.fails == Protocol.PASS_TRIES ? 30_000 : 60_000);
				err(id, "Too many tries. Wait " + seconds(a.until - now), a.until - now);
			} else {
				int left = Protocol.PASS_TRIES - a.fails;
				err(id, "Wrong password. " + left + (left == 1 ? " try left" : " tries left"), 0);
			}
			return;
		}
		a.fails = 0;
		a.until = 0;
		welcome(id, a);
	}

	/**
	 * Whether that is the account's password, asked by something other than the phone (the laptop
	 * of the same player): null when it is, else the reason. It signs nobody in on the phone. Wrong
	 * tries count with the phone's, and the same waiting follows too many of them.
	 */
	public String check(String id, String pass) {
		long now = clock.getAsLong();
		Account a = accounts.get(id);
		if (a == null) return "No Dyna Cloud account yet. Make one on your Pocket Phone.";
		if (now < a.until) return "Too many tries. Wait " + seconds(a.until - now);
		Long last = lastTry.get(id);
		if (last != null && now - last < TRY_EVERY_MS) return "Slow down a little";
		lastTry.put(id, now);
		boolean right = pass != null && pass.length() <= Protocol.PASS_MAX && MessageDigest.isEqual(a.hash, hash(pass, a.salt, a.rounds));
		if (right) {
			if (a.fails != 0 || a.until != 0) dirty = true;
			a.fails = 0;
			a.until = 0;
			return null;
		}
		a.fails++;
		dirty = true;
		if (a.fails >= Protocol.PASS_TRIES) {
			a.until = now + (a.fails == Protocol.PASS_TRIES ? 30_000 : 60_000);
			return "Too many tries. Wait " + seconds(a.until - now);
		}
		int left = Protocol.PASS_TRIES - a.fails;
		return "Wrong password. " + left + (left == 1 ? " try left" : " tries left");
	}

	private static String seconds(long ms) {
		return (ms + 999) / 1000 + " s";
	}

	/** Hands out a new key and lets the player in. */
	private void welcome(String id, Account a) {
		byte[] raw = new byte[24];
		random.nextBytes(raw);
		String key = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		String hashed = hashKey(key);
		a.keys.add(hashed);
		while (a.keys.size() > KEYS_KEPT) a.keys.remove(0);
		dirty = true;
		enter(id, hashed);
		out.send(id, Json.write(Json.map("t", Protocol.CLOUD_OK, "token", key, "name", a.name)));
	}

	private void enter(String id, String key) {
		if (!in.add(id)) return;
		if (key != null) keyInUse.put(id, key);
		gate.in(id, online.getOrDefault(id, ""));
	}

	private void exit(String id) {
		keyInUse.remove(id);
		if (in.remove(id)) gate.out(id);
	}

	private void setFace(String id, byte[] b) {
		if (java.util.Arrays.equals(faces.get(id), b)) return;
		faces.put(id, b);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.CLOUD_GOT, "faces", List.of(Json.map("id", id, "d", Base64.getEncoder().encodeToString(b)))));
		for (String to : in) out.send(to, json);
	}

	private static byte[] hash(String pass, byte[] salt, int rounds) {
		try {
			PBEKeySpec spec = new PBEKeySpec(pass.toCharArray(), salt, rounds, 256);
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String hashKey(String key) {
		try {
			return hex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String hex(byte[] b) {
		StringBuilder sb = new StringBuilder();
		for (byte x : b) sb.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
		return sb.toString();
	}

	private static byte[] unhex(String s) {
		if (s.length() % 2 != 0 || !s.matches("[0-9a-f]*")) return null;
		byte[] b = new byte[s.length() / 2];
		for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
		return b;
	}

	// ---------------------------------------------------------------- saving

	public boolean dirty() {
		return dirty;
	}

	public void save(Path dir) throws IOException {
		Files.createDirectories(dir);
		Map<String, Object> as = new LinkedHashMap<>();
		for (Map.Entry<String, Account> e : accounts.entrySet()) {
			Account a = e.getValue();
			as.put(e.getKey(), Json.map("name", a.name, "salt", hex(a.salt), "hash", hex(a.hash), "rounds", a.rounds, "created", a.created,
					"keys", new ArrayList<Object>(a.keys), "fails", a.fails, "until", a.until));
		}
		Map<String, Object> fs = new LinkedHashMap<>();
		for (Map.Entry<String, byte[]> e : faces.entrySet()) fs.put(e.getKey(), Base64.getEncoder().encodeToString(e.getValue()));
		Path tmp = dir.resolve(FILE + ".tmp");
		Files.writeString(tmp, Json.write(Json.map("version", 1, "accounts", as, "faces", fs)), StandardCharsets.UTF_8);
		Files.move(tmp, dir.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
		dirty = false;
	}

	public void load(Path dir) throws IOException {
		Path file = dir.resolve(FILE);
		if (!Files.isRegularFile(file)) return;
		Map<String, Object> root;
		try {
			root = Json.obj(Json.read(Files.readString(file, StandardCharsets.UTF_8)));
		} catch (RuntimeException e) {
			Files.move(file, file.resolveSibling(FILE + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("the saved Dyna Cloud accounts were unreadable and have been set aside", e);
		}
		accounts.clear();
		faces.clear();
		for (Map.Entry<String, Object> e : Json.obj(root.get("accounts")).entrySet()) {
			Map<String, Object> m = Json.obj(e.getValue());
			Account a = new Account();
			a.name = Json.str(m.get("name"), "");
			a.salt = unhex(Json.str(m.get("salt"), ""));
			a.hash = unhex(Json.str(m.get("hash"), ""));
			a.rounds = (int) Json.num(m.get("rounds"), 0);
			a.created = Json.num(m.get("created"), 0);
			a.fails = (int) Math.max(0, Math.min(1000, Json.num(m.get("fails"), 0)));
			a.until = Json.num(m.get("until"), 0);
			for (Object k : Json.list(m.get("keys"))) {
				String key = Json.str(k, "");
				if (key.matches("[0-9a-f]{64}") && a.keys.size() < KEYS_KEPT) a.keys.add(key);
			}
			// An account that cannot be checked against is left out: its owner makes a new one.
			if (e.getKey().isEmpty() || a.salt == null || a.salt.length != 16 || a.hash == null || a.hash.length != 32 || a.rounds < 1000 || a.rounds > 10_000_000) continue;
			accounts.put(e.getKey(), a);
		}
		for (Map.Entry<String, Object> e : Json.obj(root.get("faces")).entrySet()) {
			try {
				byte[] b = Base64.getDecoder().decode(Json.str(e.getValue(), ""));
				if (b.length == Protocol.FACE_BYTES) faces.put(e.getKey(), b);
			} catch (IllegalArgumentException ignored) {
				// Not a face.
			}
		}
		dirty = false;
	}
}

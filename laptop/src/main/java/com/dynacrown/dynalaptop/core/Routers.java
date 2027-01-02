package com.dynacrown.dynalaptop.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The routers of a server: where each stands, whose it is, its name and password, who has been
 * let on it, and what goes on on it (the games of the Arcade, a chat, a board to draw on together).
 */
public final class Routers {
	/** How far a router reaches, in blocks. */
	public static final int RANGE = 24;
	/** Wrong passwords in a row before a player has to wait, and how long, in milliseconds. */
	public static final int TRIES = 5;
	public static final long WAIT_MS = 30_000;
	private static final int CHAT_KEPT = 30;

	public static final class Router {
		public final Place place;
		public UUID owner;
		public String ownerName, name;
		/** Empty when anybody may join. */
		String salt = "", hash = "";
		/** Who gave the right password once: they are on it again without asking. */
		final Set<UUID> admitted = new LinkedHashSet<>();
		/** Who is on it now, with their name. */
		public final Map<UUID, String> online = new LinkedHashMap<>();
		public final Arena arena = new Arena();
		/** Dynafy: the tune that plays on this router (-1: none), the note it is at, the ticks until the next, and who began it. */
		public int tune = -1, tuneAt, tuneWait;
		public String tuneBy = "";
		final Deque<String[]> chat = new ArrayDeque<>();
		final char[] board = new char[Wire.BOARD_SIDE * Wire.BOARD_SIDE];
		final Map<UUID, long[]> wrong = new HashMap<>();

		Router(Place place) {
			this.place = place;
			Arrays.fill(board, 'f');
		}

		public boolean locked() {
			return !hash.isEmpty();
		}

		public String key() {
			return place.key();
		}

		public String board() {
			return new String(board);
		}
	}

	private final Map<String, Router> all = new LinkedHashMap<>();
	private final SecureRandom random = new SecureRandom();

	public Router at(Place place) {
		return place == null ? null : all.get(place.key());
	}

	public Router byKey(String key) {
		return all.get(key);
	}

	public int count() {
		return all.size();
	}

	public Iterable<Router> all() {
		return all.values();
	}

	/** A router was put down there by that player; one that stood there is forgotten. */
	public Router put(Place place, UUID owner, String ownerName) {
		Router r = new Router(place);
		r.owner = owner;
		r.ownerName = ownerName;
		r.name = cleanName(ownerName + "'s Wi-Fi", "Wi-Fi");
		all.put(place.key(), r);
		return r;
	}

	public Router remove(Place place) {
		return place == null ? null : all.remove(place.key());
	}

	/** The routers that reach that place, the nearest first. */
	public List<Router> near(Place place) {
		List<Router> out = new ArrayList<>();
		if (place == null) return out;
		for (Router r : all.values()) if (r.place.distance(place) <= RANGE) out.add(r);
		out.sort((a, b) -> Double.compare(a.place.distance(place), b.place.distance(place)));
		return out;
	}

	/** One to three: how well a laptop there hears the router. */
	public static int bars(Router r, Place place) {
		double d = r.place.distance(place);
		return d <= RANGE / 3.0 ? 3 : d <= RANGE * 2 / 3.0 ? 2 : 1;
	}

	static String cleanName(String name, String otherwise) {
		String n = Desk.cleanName(name);
		return n == null ? otherwise : n;
	}

	// ------------------------------------------------------------------ the password

	static String hash(String salt, String pass) {
		try {
			PBEKeySpec spec = new PBEKeySpec(pass.toCharArray(), salt.getBytes(StandardCharsets.UTF_8), 20_000, 256);
			byte[] b = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
			StringBuilder hex = new StringBuilder();
			for (byte x : b) hex.append(String.format("%02x", x & 0xFF));
			return hex.toString();
		} catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A new salt and what to check the password against; for the lock of a desk. */
	String[] lock(String pass) {
		byte[] s = new byte[12];
		random.nextBytes(s);
		StringBuilder hex = new StringBuilder();
		for (byte x : s) hex.append(String.format("%02x", x & 0xFF));
		return new String[] {hex.toString(), hash(hex.toString(), pass)};
	}

	static boolean right(String salt, String hash, String pass) {
		return pass != null && pass.length() <= Wire.PASS && MessageDigest.isEqual(hash(salt, pass).getBytes(StandardCharsets.UTF_8), hash.getBytes(StandardCharsets.UTF_8));
	}

	/** Sets the password, or takes it away with an empty one. Everybody but the owner has to give it anew. */
	public void password(Router r, String pass) {
		r.admitted.clear();
		r.wrong.clear();
		if (pass == null || pass.isEmpty()) {
			r.salt = r.hash = "";
			return;
		}
		byte[] s = new byte[12];
		random.nextBytes(s);
		StringBuilder hex = new StringBuilder();
		for (byte x : s) hex.append(String.format("%02x", x & 0xFF));
		r.salt = hex.toString();
		r.hash = hash(r.salt, pass);
	}

	/** Null when that player may be on the router, else why not. The right password is remembered for them. */
	public String admit(Router r, UUID player, String pass, long now) {
		if (player.equals(r.owner) || !r.locked() || r.admitted.contains(player)) return null;
		long[] w = r.wrong.computeIfAbsent(player, k -> new long[2]);
		if (now < w[1]) return "Too many wrong passwords. Wait " + ((w[1] - now + 999) / 1000) + " seconds.";
		if (pass == null || pass.isEmpty()) return "This network needs its password.";
		boolean right = pass.length() <= Wire.PASS && MessageDigest.isEqual(hash(r.salt, pass).getBytes(StandardCharsets.UTF_8), r.hash.getBytes(StandardCharsets.UTF_8));
		if (!right) {
			if (++w[0] >= TRIES) {
				w[0] = 0;
				w[1] = now + WAIT_MS;
			}
			return "That is not the password.";
		}
		r.wrong.remove(player);
		r.admitted.add(player);
		return null;
	}

	/** Whether the player is let on without a password: the owner, anybody on an open one, whoever gave it before. */
	public boolean known(Router r, UUID player) {
		return player.equals(r.owner) || !r.locked() || r.admitted.contains(player);
	}

	void said(Router r, String who, String text) {
		r.chat.addLast(new String[] {who, text});
		while (r.chat.size() > CHAT_KEPT) r.chat.pollFirst();
	}

	// ------------------------------------------------------------------ as text

	public String toText() {
		StringBuilder b = new StringBuilder();
		for (Router r : all.values()) {
			StringBuilder who = new StringBuilder();
			for (UUID id : r.admitted) who.append(who.length() > 0 ? "," : "").append(id);
			b.append(Wire.join("router", r.place.world(), "" + r.place.x(), "" + r.place.y(), "" + r.place.z(), r.owner.toString(), r.ownerName, r.name, r.salt, r.hash, who.toString(), r.board())).append('\n');
		}
		return b.toString();
	}

	public void fromText(String text) {
		all.clear();
		for (String line : (text == null ? "" : text).split("\n")) {
			String[] p = Wire.split(line);
			if (p.length < 8 || !p[0].equals("router")) continue;
			try {
				Router r = new Router(new Place(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4])));
				r.owner = UUID.fromString(p[5]);
				r.ownerName = p[6];
				r.name = cleanName(p[7], "Wi-Fi");
				r.salt = Wire.at(p, 8);
				r.hash = Wire.at(p, 9);
				if (r.salt.isEmpty() || r.hash.isEmpty()) r.salt = r.hash = "";
				for (String id : Wire.at(p, 10).split(",")) if (!id.isEmpty()) r.admitted.add(UUID.fromString(id));
				String board = Wire.at(p, 11);
				if (board.length() == r.board.length) {
					for (int i = 0; i < r.board.length; i++) if (Character.digit(board.charAt(i), 16) >= 0) r.board[i] = board.charAt(i);
				}
				all.put(r.key(), r);
			} catch (RuntimeException e) {
				// A damaged line: that router is put down anew by whoever touches it first.
			}
		}
	}
}

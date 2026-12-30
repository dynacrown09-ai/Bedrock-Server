package com.dynacrown.realmlogin.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Who has a password on this server. A password itself is never kept and never written down:
 * only what comes out of putting it through PBKDF2 together with a random salt, from which the
 * password cannot be read back. The file has one line for each player.
 */
public final class Accounts {
	/** How often the password is stirred. More takes longer for the server, and for a thief with the file. */
	public static final int ROUNDS = 100_000;
	private static final int SALT_BYTES = 16, KEY_BITS = 256;

	/** One player's line. */
	public record Entry(UUID id, String name, int rounds, byte[] salt, byte[] key, long since) {
	}

	private final Map<UUID, Entry> entries = new LinkedHashMap<>();
	private final SecureRandom random = new SecureRandom();
	private Path file;
	/** Why the file could not be written last time; null when all is well. */
	private volatile String problem;

	/** What a password turns into with this salt. Slow on purpose: call it away from the game's own thread. */
	public static byte[] stir(String password, byte[] salt, int rounds) {
		try {
			PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, rounds, KEY_BITS);
			try {
				return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
			} finally {
				spec.clearPassword();
			}
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("This Java cannot keep passwords safely", e);
		}
	}

	/** Reads the file; a missing one is an empty server. Lines that cannot be read are left out and counted. */
	public synchronized int load(Path file) throws IOException {
		this.file = file;
		entries.clear();
		if (!Files.isRegularFile(file)) return 0;
		int bad = 0;
		for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
			if (line.isBlank() || line.startsWith("#")) continue;
			String[] p = line.split("\t");
			try {
				Entry e = new Entry(UUID.fromString(p[0]), p[1], Integer.parseInt(p[2]), Base64.getDecoder().decode(p[3]), Base64.getDecoder().decode(p[4]), Long.parseLong(p[5]));
				if (e.rounds() < 1 || e.salt().length == 0 || e.key().length == 0) throw new IllegalArgumentException();
				entries.put(e.id(), e);
			} catch (RuntimeException e) {
				bad++;
			}
		}
		return bad;
	}

	private void save() {
		if (file == null) return;
		List<String> lines = new ArrayList<>();
		lines.add("# Dyna Realm sign-in: one player a line. The passwords are not in here and cannot be read from it.");
		lines.add("# Delete a player's line (with the server stopped) and they choose a new password when they next come.");
		for (Entry e : entries.values()) {
			lines.add(e.id() + "\t" + e.name() + "\t" + e.rounds() + "\t" + Base64.getEncoder().encodeToString(e.salt()) + "\t" + Base64.getEncoder().encodeToString(e.key()) + "\t" + e.since());
		}
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.write(tmp, lines, StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
			problem = null;
		} catch (IOException e) {
			problem = e.toString();
		}
	}

	public String problem() {
		return problem;
	}

	public synchronized boolean has(UUID id) {
		return entries.containsKey(id);
	}

	public synchronized Entry get(UUID id) {
		return entries.get(id);
	}

	public synchronized int size() {
		return entries.size();
	}

	public synchronized List<Entry> all() {
		return new ArrayList<>(entries.values());
	}

	/** The player of that name, whatever its capitals; null when there is none. */
	public synchronized Entry byName(String name) {
		for (Entry e : entries.values()) if (e.name().equalsIgnoreCase(name)) return e;
		return null;
	}

	/** A new salt, for a password that is about to be stirred. */
	public byte[] salt() {
		byte[] salt = new byte[SALT_BYTES];
		random.nextBytes(salt);
		return salt;
	}

	/** Writes a player down with what their password turned into. False if they are there already and {@code replace} is not set. */
	public synchronized boolean put(UUID id, String name, byte[] salt, byte[] key, long now, boolean replace) {
		if (entries.containsKey(id) && !replace) return false;
		Entry old = entries.get(id);
		entries.put(id, new Entry(id, name, ROUNDS, salt, key, old == null ? now : old.since()));
		save();
		return true;
	}

	public synchronized boolean remove(UUID id) {
		if (entries.remove(id) == null) return false;
		save();
		return true;
	}

	/** Whether this is the player's password. Slow on purpose, like {@link #stir}. */
	public static boolean matches(Entry e, String password) {
		return e != null && MessageDigest.isEqual(e.key(), stir(password, e.salt(), e.rounds()));
	}
}

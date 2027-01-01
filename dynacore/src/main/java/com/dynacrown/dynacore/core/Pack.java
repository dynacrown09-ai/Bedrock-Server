package com.dynacrown.dynacore.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * The textures of all mods in {@code dyna_mod}, as one resource pack the game can download from
 * the server: for players whose own game does not have a mod, so that its things still look
 * right to them.
 *
 * <p>The same jars give the same pack, byte for byte, so the game downloads it once and knows it
 * again by its hash.
 */
public final class Pack {
	/** The textures of one mod are never more than this; a jar that claims more is left out. */
	public static final long MOD_BYTES = 48L * 1024 * 1024;
	/** And all together not more than this: the game refuses to download more than 250 MB, and nobody waits for that. */
	public static final long ALL_BYTES = 128L * 1024 * 1024;
	private static final int MOD_FILES = 20_000;

	public final Path file;
	public final String name;
	/** The pack's SHA-1: as 40 letters, and as the game wants it. */
	public final String hash;
	public final byte[] hashBytes;
	public final int files;
	public final long size;

	private Pack(Path file, String hash, byte[] hashBytes, int files, long size) {
		this.file = file;
		this.name = file.getFileName().toString();
		this.hash = hash;
		this.hashBytes = hashBytes;
		this.files = files;
		this.size = size;
	}

	/** Whether an entry of a mod's jar belongs in the pack: what is under {@code assets/} and the game reads, and nothing with a name that climbs out of it. */
	public static boolean wanted(String entry) {
		if (!entry.startsWith("assets/") || entry.endsWith("/") || entry.length() > 240) return false;
		if (entry.contains("..") || entry.contains("\\") || entry.contains("//") || entry.indexOf(':') >= 0) return false;
		for (int i = 0; i < entry.length(); i++) {
			char c = entry.charAt(i);
			// The game takes only these in the names of its files.
			if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.' || c == '/')) return false;
		}
		// Right inside "assets/<mod>/" the game reads a few lists (sounds.json) and nothing else. What
		// mods keep there is their icon for the list of mods: no texture, and no reason to offer a pack.
		int inner = entry.indexOf('/', "assets/".length());
		if (inner < 0) return false;
		if (entry.indexOf('/', inner + 1) < 0 && !entry.endsWith(".json")) return false;
		return true;
	}

	/** The text of {@code pack.mcmeta} for a game whose resource packs have the number {@code format}; 0 when the server could not say. */
	public static String meta(int format, String description) {
		Map<String, Object> pack = new java.util.LinkedHashMap<>();
		pack.put("description", description);
		if (format >= 65) {
			// Since 1.21.9 a pack says from which number to which it fits.
			pack.put("min_format", format);
			pack.put("max_format", format);
		} else if (format > 0) {
			pack.put("pack_format", format);
		} else {
			pack.put("min_format", 65);
			pack.put("max_format", 9999);
		}
		return Json.write(Json.map("pack", pack));
	}

	/**
	 * Builds the pack from the mods' jars into {@code folder}. Returns null, and removes an older
	 * pack, when no mod has anything for it. {@code notes} gets a line for everything left out.
	 */
	public static Pack build(List<ModFile> mods, Path folder, int format, String description, List<String> notes) throws IOException {
		TreeMap<String, byte[]> all = new TreeMap<>();
		long total = 0;
		for (ModFile mod : mods) {
			if (mod.assets == 0) continue;
			TreeMap<String, byte[]> own = new TreeMap<>();
			long bytes = 0;
			boolean whole = true;
			try (ZipFile zip = new ZipFile(mod.jar.toFile())) {
				for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
					ZipEntry e = entries.nextElement();
					if (e.isDirectory() || !wanted(e.getName())) continue;
					byte[] data;
					try (InputStream in = zip.getInputStream(e)) {
						// Never more than is left of the mod's room, whatever the jar says its files are.
						data = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, MOD_BYTES - bytes + 1));
					}
					bytes += data.length;
					if (bytes > MOD_BYTES || own.size() >= MOD_FILES) {
						whole = false;
						break;
					}
					own.put(e.getName(), data);
				}
			} catch (IOException | RuntimeException e) {
				notes.add("the textures of " + mod.name + " could not be read (" + e.getMessage() + "): left out");
				continue;
			}
			if (!whole) {
				notes.add("the textures of " + mod.name + " are more than " + MOD_BYTES / (1024 * 1024) + " MB: left out");
				continue;
			}
			if (total + bytes > ALL_BYTES) {
				notes.add("with the textures of " + mod.name + " the pack would be more than " + ALL_BYTES / (1024 * 1024) + " MB: left out");
				continue;
			}
			total += bytes;
			for (Map.Entry<String, byte[]> e : own.entrySet()) {
				// Two mods with a file of the same name: the first keeps it.
				if (all.putIfAbsent(e.getKey(), e.getValue()) != null) notes.add(e.getKey() + " is in more than one mod: the one of " + mod.name + " is left out");
			}
		}
		Files.createDirectories(folder);
		List<Path> old = new ArrayList<>();
		try (var list = Files.list(folder)) {
			list.filter(p -> p.getFileName().toString().matches("dyna-textures-[0-9a-f]{8}\\.zip(\\.tmp)?")).forEach(old::add);
		}
		if (all.isEmpty()) {
			for (Path p : old) Files.deleteIfExists(p);
			return null;
		}
		all.put("pack.mcmeta", meta(format, description).getBytes(StandardCharsets.UTF_8));
		Path tmp = folder.resolve("dyna-textures-00000000.zip.tmp");
		try (OutputStream out = Files.newOutputStream(tmp); ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.setLevel(9);
			for (Map.Entry<String, byte[]> e : all.entrySet()) {
				ZipEntry entry = new ZipEntry(e.getKey());
				// The same day for every file, always: the pack is the same as long as its contents are.
				entry.setTime(946_684_800_000L);
				CRC32 crc = new CRC32();
				crc.update(e.getValue());
				entry.setCrc(crc.getValue());
				entry.setSize(e.getValue().length);
				zip.putNextEntry(entry);
				zip.write(e.getValue());
				zip.closeEntry();
			}
		}
		byte[] bytes = Files.readAllBytes(tmp);
		byte[] sha;
		try {
			sha = MessageDigest.getInstance("SHA-1").digest(bytes);
		} catch (NoSuchAlgorithmException e) {
			throw new IOException("this Java has no SHA-1");
		}
		StringBuilder hex = new StringBuilder();
		for (byte b : sha) hex.append(String.format("%02x", b));
		Path file = folder.resolve("dyna-textures-" + hex.substring(0, 8) + ".zip");
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		for (Path p : old) if (!p.equals(file)) Files.deleteIfExists(p);
		return new Pack(file, hex.toString(), sha, all.size() - 1, bytes.length);
	}
}

package com.dynacrown.dynacore.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * One jar in {@code dyna_mod}, as far as Dyna's Core has read it: what the mod calls itself, what
 * it wants on the server and how many textures it brings.
 *
 * <p>A mod that is made for Dyna's Core says what it wants in a file {@code dyna.mod.json} at the
 * top of its jar. Any other Fabric mod is known by its {@code fabric.mod.json}: it gets a folder
 * and its textures are handed to the players, and that is all.
 */
public final class ModFile {
	/** The file a mod for Dyna's Core has at the top of its jar. */
	public static final String MANIFEST = "dyna.mod.json";

	private static final Pattern ID = Pattern.compile("[a-z0-9_.-]{1,64}");
	private static final Pattern CHANNEL = Pattern.compile("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,128}");
	private static final Pattern FOLDER_PART = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9_. -]{0,63}");
	/** More than this a manifest is not read: it is a few lines. */
	private static final int MANIFEST_BYTES = 64 * 1024;

	/** A channel on which what one player sends is passed on to the others. {@code reach} is in blocks; 0 is everybody. */
	public record Relay(String channel, int reach) {
	}

	public final Path jar;
	public final long size;
	public final String id, name, version;
	/** The class that is the mod's half on the server; "" when the mod brings none. */
	public final String server;
	/** Channels the players' games send on, and channels they listen on. */
	public final List<String> in, out;
	public final List<Relay> relay;
	/** Folders the mod wants inside its own. */
	public final List<String> folders;
	/** True when the jar has a {@code dyna.mod.json}. */
	public final boolean made;
	/** How many files under {@code assets/} the jar has: its textures, models and texts. */
	public final int assets;

	private ModFile(Path jar, long size, String id, String name, String version, String server, List<String> in, List<String> out,
			List<Relay> relay, List<String> folders, boolean made, int assets) {
		this.jar = jar;
		this.size = size;
		this.id = id;
		this.name = name;
		this.version = version;
		this.server = server;
		this.in = List.copyOf(in);
		this.out = List.copyOf(out);
		this.relay = List.copyOf(relay);
		this.folders = List.copyOf(folders);
		this.made = made;
		this.assets = assets;
	}

	/** Every channel the mod uses, whichever way. */
	public List<String> channels() {
		List<String> all = new ArrayList<>(in);
		for (String c : out) if (!all.contains(c)) all.add(c);
		for (Relay r : relay) if (!all.contains(r.channel())) all.add(r.channel());
		return all;
	}

	/** Reads a jar. Throws with words for the server's log when it is no mod Dyna's Core can do anything with. */
	public static ModFile read(Path jar) throws IOException {
		long size = Files.size(jar);
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			int assets = 0;
			for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
				ZipEntry e = all.nextElement();
				if (!e.isDirectory() && Pack.wanted(e.getName())) assets++;
			}
			Map<String, Object> own = json(zip, MANIFEST);
			if (own != null) return made(jar, size, own, assets);
			Map<String, Object> fabric = json(zip, "fabric.mod.json");
			if (fabric == null) throw new IOException("it has neither a " + MANIFEST + " nor a fabric.mod.json: not a mod");
			String id = Json.str(fabric.get("id"), "");
			if (!ID.matcher(id).matches()) throw new IOException("its fabric.mod.json has no usable id");
			return new ModFile(jar, size, id, clean(Json.str(fabric.get("name"), id), id), clean(Json.str(fabric.get("version"), "?"), "?"), "",
					List.of(), List.of(), List.of(), List.of(), false, assets);
		} catch (java.util.zip.ZipException e) {
			throw new IOException("it is not a jar that can be opened (" + e.getMessage() + ")");
		}
	}

	private static ModFile made(Path jar, long size, Map<String, Object> m, int assets) throws IOException {
		String id = Json.str(m.get("id"), "");
		if (!ID.matcher(id).matches()) throw new IOException("the \"id\" in its " + MANIFEST + " must be small letters, digits, _ . or -");
		String server = Json.str(m.get("server"), "").trim();
		if (!server.isEmpty() && !server.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*")) {
			throw new IOException("\"server\" in its " + MANIFEST + " is not the name of a class");
		}
		Map<String, Object> channels = Json.obj(m.get("channels"));
		List<String> in = channels(channels.get("in"), "channels.in"), out = channels(channels.get("out"), "channels.out");
		List<Relay> relay = new ArrayList<>();
		for (Object o : Json.list(m.get("relay"))) {
			Map<String, Object> r = Json.obj(o);
			String channel = o instanceof String s ? s : Json.str(r.get("channel"), "");
			if (!CHANNEL.matcher(channel).matches()) throw new IOException("a \"relay\" channel in its " + MANIFEST + " is not of the form name:path");
			relay.add(new Relay(channel, (int) Math.max(0, Math.min(100_000, Json.num(r.get("reach"), 0)))));
		}
		for (Relay r : relay) {
			if (in.contains(r.channel()) || out.contains(r.channel())) throw new IOException("the channel " + r.channel() + " is a relay and a channel of the mod's own at once");
		}
		List<String> folders = new ArrayList<>();
		for (Object o : Json.list(m.get("folders"))) {
			String f = Json.str(o, "").replace('\\', '/');
			if (f.isEmpty()) continue;
			for (String part : f.split("/")) {
				if (!FOLDER_PART.matcher(part).matches() || part.endsWith(".") || part.endsWith(" ")) {
					throw new IOException("the folder \"" + f + "\" in its " + MANIFEST + " is not a plain name inside the mod's own folder");
				}
			}
			folders.add(f);
		}
		if (folders.size() > 64) throw new IOException("its " + MANIFEST + " asks for more than 64 folders");
		// "textures": false: what the jar has under assets is for games that have the mod (a picture
		// for a screen of its own, say) and of no use to the others. Nothing of it is offered.
		if (m.get("textures") instanceof Boolean wanted && !wanted) assets = 0;
		return new ModFile(jar, size, id, clean(Json.str(m.get("name"), id), id), clean(Json.str(m.get("version"), "?"), "?"), server, in, out, relay, folders, true, assets);
	}

	private static List<String> channels(Object list, String where) throws IOException {
		List<String> out = new ArrayList<>();
		for (Object o : Json.list(list)) {
			String c = Json.str(o, "");
			if (!CHANNEL.matcher(c).matches()) throw new IOException("\"" + where + "\" in its " + MANIFEST + " holds something that is not of the form name:path");
			if (c.startsWith("minecraft:")) throw new IOException("the channel " + c + " is the game's own");
			if (!out.contains(c)) out.add(c);
		}
		if (out.size() > 32) throw new IOException("\"" + where + "\" in its " + MANIFEST + " names more than 32 channels");
		return out;
	}

	/** A name or a version for the log and for the players: one line, not long, nothing that steers a console. */
	private static String clean(String text, String otherwise) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < text.length() && sb.length() < 60; i++) {
			char c = text.charAt(i);
			if (c >= ' ' && c != 127 && c != '\u00a7') sb.append(c);
		}
		String s = sb.toString().trim();
		return s.isEmpty() ? otherwise : s;
	}

	private static Map<String, Object> json(ZipFile zip, String name) throws IOException {
		ZipEntry e = zip.getEntry(name);
		if (e == null || e.isDirectory()) return null;
		byte[] bytes;
		try (InputStream in = zip.getInputStream(e)) {
			bytes = in.readNBytes(MANIFEST_BYTES + 1);
		}
		if (bytes.length > MANIFEST_BYTES) throw new IOException("its " + name + " is far too long");
		try {
			Object o = Json.read(new String(bytes, StandardCharsets.UTF_8));
			if (!(o instanceof Map<?, ?>)) throw new IOException("its " + name + " is not a JSON object");
			return Json.obj(o);
		} catch (IllegalArgumentException ex) {
			throw new IOException("its " + name + " cannot be read: " + ex.getMessage());
		}
	}
}

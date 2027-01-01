package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * Dyna Drive as the phone knows it: the files of its owner's laptop (the Dyna Laptop mod), as
 * the server last told them. There is a drive only on a server that has that mod.
 */
public final class Drive {
	public record File(String kind, String name, String body) {
		public boolean note() {
			return "note".equals(kind);
		}

		/** The side of a picture in dots (16 or 32), or 0 when this is none. Each dot is one of sixteen colours. */
		public int side() {
			int colon = body.indexOf(':');
			if (note() || colon < 0) return 0;
			int side = body.startsWith("16:") ? 16 : body.startsWith("32:") ? 32 : 0;
			return side > 0 && body.length() == colon + 1 + side * side ? side : 0;
		}
	}

	/** The laptop's sixteen colours, in its order. */
	public static final int[] COLOURS = {0xFFFFFFFF, 0xFFC6C6C6, 0xFF7F7F7F, 0xFF1D1D21, 0xFF835432, 0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F, 0xFF5E7C16, 0xFF169C9C, 0xFF3AB3DA, 0xFF3C44AA, 0xFF8932B8,
		0xFFC74EBD, 0xFFF38BAA};
	/** Longest name of a file, as the laptop has it. */
	public static final int NAME = 24;

	private final Host host;
	private final List<File> files = new ArrayList<>();
	/** "" before the server has answered; then "none", "off" or "on". */
	private String state = "";
	private String error = "";
	private int answers;

	Drive(Host host) {
		this.host = host;
	}

	/** Asks the server for the files. */
	public void sync() {
		host.send(Json.write(Json.map("t", Protocol.DRIVE_LIST)));
	}

	public void save(String kind, String name, String body) {
		host.send(Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", kind, "name", name, "body", body)));
	}

	public void delete(String name) {
		host.send(Json.write(Json.map("t", Protocol.DRIVE_DEL, "name", name)));
	}

	void apply(Map<String, Object> p) {
		if (!Protocol.DRIVE_FILES.equals(Json.str(p.get("t"), ""))) return;
		state = Json.str(p.get("state"), "none");
		error = Json.str(p.get("err"), "");
		files.clear();
		for (Object o : Json.list(p.get("files"))) {
			Map<String, Object> f = Json.obj(o);
			String name = Json.str(f.get("name"), "");
			if (!name.isEmpty()) files.add(new File(Json.str(f.get("kind"), "note"), name, Json.str(f.get("body"), "")));
		}
		answers++;
	}

	/** The server has a laptop mod: the phone shows the app. */
	public boolean there() {
		return state.equals("on") || state.equals("off");
	}

	/** The owner signed in to Dyna Cloud on a laptop: the files are shared. */
	public boolean on() {
		return state.equals("on");
	}

	public boolean answered() {
		return !state.isEmpty();
	}

	/** Goes up with every answer of the server. */
	public int answers() {
		return answers;
	}

	/** Why the last thing asked was not done, or "". Read once. */
	public String error() {
		String e = error;
		error = "";
		return e;
	}

	public List<File> files() {
		return files;
	}

	public File file(String name) {
		for (File f : files) if (f.name().equals(name)) return f;
		return null;
	}

	/** A name no file has yet: "Phone note", "Phone note 2", and so on. */
	public String freeName(String base) {
		if (file(base) == null) return base;
		for (int i = 2; i < 100; i++) if (file(base + " " + i) == null) return base + " " + i;
		return base;
	}
}

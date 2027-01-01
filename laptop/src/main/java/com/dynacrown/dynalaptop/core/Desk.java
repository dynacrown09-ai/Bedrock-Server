package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One player's desk: what they see on any laptop they sit at. Their files, their mail, the apps
 * they took from the market, and how the desktop looks.
 */
public final class Desk {
	public static final String NOTE = "note", PICTURE = "picture";
	/** The apps every desk has, and the ones taken from the market. */
	public static final List<String> BUILT_IN = List.of("files", "notes", "paint", "mail", "browser", "net", "trails", "cloud", "market", "settings", "tasks");
	public static final List<String> OPTIONAL = List.of("calc", "snake", "chat", "board", "term", "sweeper", "slide", "home", "dynafy", "craft", "stock", "radar", "bank", "news", "skin");
	/** The widgets of the desktop, a bit each: the clock, the pinned notes, a small calculator. */
	public static final int CLOCK = 1, STICKIES = 2, SUMS = 4, WIDGETS = CLOCK | STICKIES | SUMS;
	public static final int WALLPAPERS = 6, ACCENTS = 6;

	public record File(String kind, String name, String body) {
	}

	public record Mail(int id, String from, String subject, String body, long time, boolean read, File attachment) {
		public Mail asRead() {
			return new Mail(id, from, subject, body, time, true, attachment);
		}
	}

	public String owner = "";
	public int wallpaper, accent, nextMail = 1;
	/** Signed in to Dyna Cloud: the files are on the player's phone as well. */
	public boolean cloud;
	/** The router this desk was on last, to be on it again without asking. */
	public String net = "";
	/** Which widgets the desktop shows, and the notes pinned to it (their names). */
	public int widgets = CLOCK | STICKIES;
	public final Set<String> pins = new LinkedHashSet<>();
	/** The password of the desk, kept only as something to check it against; both empty when it has none. */
	public String lockSalt = "", lockHash = "";

	public boolean locked() {
		return !lockHash.isEmpty();
	}
	public final Set<String> installed = new LinkedHashSet<>();
	/** By the name in small letters: two files cannot differ only in capitals. */
	public final Map<String, File> files = new LinkedHashMap<>();
	public final List<Mail> mails = new ArrayList<>();

	public static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	/** A name as it may be kept: no signs that cannot be seen, not too long. Null when nothing is left. */
	public static String cleanName(String name) {
		if (name == null) return null;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < name.length() && b.length() < Wire.NAME; i++) {
			char c = name.charAt(i);
			if (c >= ' ' && c != 127 && c != '/' && c != '\\') b.append(c);
		}
		String s = b.toString().trim();
		return s.isEmpty() ? null : s;
	}

	/** Whether a file of that kind may have this in it. */
	public static boolean fits(String kind, String body) {
		if (body == null || body.length() > Wire.BODY) return false;
		if (NOTE.equals(kind)) return true;
		if (!PICTURE.equals(kind)) return false;
		int size = pictureSize(body);
		return size > 0;
	}

	/** The side of a picture in dots (16 or 32), or 0 when the text is no picture. Each dot is one of 16 colours. */
	public static int pictureSize(String body) {
		if (body == null) return 0;
		int colon = body.indexOf(':');
		if (colon < 0) return 0;
		int size = Wire.number(body.substring(0, colon), 0);
		if (size != 16 && size != 32) return 0;
		if (body.length() != colon + 1 + size * size) return 0;
		for (int i = colon + 1; i < body.length(); i++) if (Character.digit(body.charAt(i), 16) < 0) return 0;
		return size;
	}

	/** Files as lines of text, for a USB drive; and back, leaving out what is damaged. */
	public static List<String> lines(List<File> files) {
		List<String> out = new ArrayList<>();
		for (File f : files) out.add(Wire.join(f.kind(), f.name(), f.body()));
		return out;
	}

	public static List<File> files(List<String> lines) {
		List<File> out = new ArrayList<>();
		if (lines == null) return out;
		for (String line : lines) {
			String[] p = Wire.split(line);
			String name = cleanName(Wire.at(p, 1));
			if (name != null && fits(p[0], Wire.at(p, 2)) && out.size() < Wire.USB_FILES) out.add(new File(p[0], name, Wire.at(p, 2)));
		}
		return out;
	}

	public boolean has(String app) {
		return BUILT_IN.contains(app) || installed.contains(app);
	}

	public int unread() {
		int n = 0;
		for (Mail m : mails) if (!m.read()) n++;
		return n;
	}

	// ------------------------------------------------------------------ as text, a thing a line

	public String toText() {
		StringBuilder b = new StringBuilder();
		b.append(Wire.join("desk", owner, "" + wallpaper, "" + accent, "" + nextMail, cloud ? "1" : "0", net, "" + widgets)).append('\n');
		if (locked()) b.append(Wire.join("lock", lockSalt, lockHash)).append('\n');
		for (String pin : pins) b.append(Wire.join("pin", pin)).append('\n');
		for (String app : installed) b.append(Wire.join("app", app)).append('\n');
		for (File f : files.values()) b.append(Wire.join("file", f.kind(), f.name(), f.body())).append('\n');
		for (Mail m : mails) b.append(mailLine(m)).append('\n');
		return b.toString();
	}

	public static String mailLine(Mail m) {
		File a = m.attachment();
		return Wire.join(Wire.MAIL, "" + m.id(), m.from(), m.subject(), m.body(), "" + m.time(), m.read() ? "1" : "0",
				a == null ? "" : a.kind(), a == null ? "" : a.name(), a == null ? "" : a.body());
	}

	/** A letter from its line, or null when the line is damaged. */
	public static Mail mail(String[] p) {
		if (p.length < 7) return null;
		int id = Wire.number(p[1], -1);
		if (id < 0) return null;
		long time;
		try {
			time = Long.parseLong(p[5]);
		} catch (RuntimeException e) {
			time = 0;
		}
		File a = null;
		String kind = Wire.at(p, 7), name = cleanName(Wire.at(p, 8));
		if (name != null && fits(kind, Wire.at(p, 9))) a = new File(kind, name, Wire.at(p, 9));
		return new Mail(id, p[2], p[3], p[4], time, "1".equals(p[6]), a);
	}

	/** A desk from its text. Lines that make no sense are left out; what is good is kept. */
	public static Desk fromText(String text) {
		Desk d = new Desk();
		for (String line : (text == null ? "" : text).split("\n")) {
			if (line.isEmpty()) continue;
			String[] p = Wire.split(line);
			switch (p[0]) {
				case "desk" -> {
					d.owner = Wire.at(p, 1);
					d.wallpaper = Math.floorMod(Wire.number(Wire.at(p, 2), 0), WALLPAPERS);
					d.accent = Math.floorMod(Wire.number(Wire.at(p, 3), 0), ACCENTS);
					d.nextMail = Math.max(1, Wire.number(Wire.at(p, 4), 1));
					d.cloud = "1".equals(Wire.at(p, 5));
					d.net = Wire.at(p, 6);
					d.widgets = Wire.number(Wire.at(p, 7), CLOCK | STICKIES) & WIDGETS;
				}
				case "lock" -> {
					d.lockSalt = Wire.at(p, 1);
					d.lockHash = Wire.at(p, 2);
					if (d.lockSalt.isEmpty() || d.lockHash.isEmpty()) d.lockSalt = d.lockHash = "";
				}
				case "pin" -> {
					String name = cleanName(Wire.at(p, 1));
					if (name != null && d.pins.size() < Wire.PINS) d.pins.add(key(name));
				}
				case "app" -> {
					if (OPTIONAL.contains(Wire.at(p, 1))) d.installed.add(p[1]);
				}
				case "file" -> {
					String name = cleanName(Wire.at(p, 2));
					if (name != null && fits(Wire.at(p, 1), Wire.at(p, 3)) && d.files.size() < Wire.FILES) d.files.put(key(name), new File(p[1], name, p[3]));
				}
				case Wire.MAIL -> {
					Mail m = mail(p);
					if (m != null && d.mails.size() < Wire.MAILS) {
						d.mails.add(m);
						d.nextMail = Math.max(d.nextMail, m.id() + 1);
					}
				}
				default -> {
				}
			}
		}
		return d;
	}
}

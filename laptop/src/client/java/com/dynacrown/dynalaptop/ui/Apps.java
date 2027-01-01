package com.dynacrown.dynalaptop.ui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Wire;

/** The files on the desk: open, rename, delete, print, pin to the desktop; and the USB drive in the player's hand. */
final class FilesApp extends App {
	private static final int ROWS = 9;
	private int top;
	private String chosen;
	private boolean renaming, drive;
	private final Field name = field("f:name", Wire.NAME, false);

	FilesApp(Os os) {
		super(os, "files", 216, 162);
	}

	private List<Desk.File> all() {
		return new ArrayList<>(os.files.values());
	}

	private Desk.File chosen() {
		return chosen == null ? null : os.files.get(chosen);
	}

	/** The file of the drive that is chosen: kind, name, length; null when none is. */
	private String[] onDrive() {
		for (String[] f : os.usb) if (Desk.key(f[1]).equals(chosen)) return f;
		return null;
	}

	private void drive(Os.Ui u, int x, int y) {
		u.icon("usb", x + 4, y + 2, 1);
		u.text(os.usbHeld ? "USB drive: " + os.usb.size() + " of " + Wire.USB_FILES + " files" : "USB drive", x + 20, y + 4, Os.SOFT);
		u.fill(x + 3, y + 14, w - 6, 1, Os.RULE);
		if (!os.usbHeld) {
			List<String> lines = u.wrap("Hold a USB drive in your hand and press Look again. A drive carries eight files to any laptop, on any network or on none, and can be given away.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 22 + i * Surface.LINE, Os.SOFT);
		} else if (os.usb.isEmpty()) {
			u.text("The drive is empty.", x + 4, y + 22, Os.SOFT);
		}
		for (int i = 0; os.usbHeld && i < os.usb.size() && i < ROWS; i++) {
			String[] f = os.usb.get(i);
			int ry = y + 17 + i * 12;
			boolean on = Desk.key(f[1]).equals(chosen);
			if (on) u.fill(x + 3, ry - 1, w - 6, 12, (os.accent() & 0xFFFFFF) | 0x70000000);
			else if (u.over(x + 3, ry - 1, w - 6, 12)) u.fill(x + 3, ry - 1, w - 6, 12, 0xFFE3E5EE);
			u.icon(f[0], x + 4, ry - 1, 1);
			u.text(u.fit(f[1], w - 90), x + 20, ry + 1, Os.INK);
			String what = Desk.PICTURE.equals(f[0]) ? "picture" : f[2] + " letters";
			u.text(what, x + w - 6 - u.s.textWidth(what), ry + 1, Os.SOFT);
			u.hot("usb:" + i, x + 3, ry - 1, w - 6, 12);
		}
		int by = y + h - 16;
		u.button("usbin", "Copy here", x + 3, by, 62, onDrive() != null);
		u.button("usbdel", "Delete", x + 68, by, 46);
		u.button("usblook", "Look again", x + 117, by, 62);
		u.button("back", "Back", x + 182, by, 31);
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (drive) {
			drive(u, x, y);
			return;
		}
		List<Desk.File> all = all();
		if (chosen() == null) {
			chosen = null;
			renaming = false;
		}
		top = Math.max(0, Math.min(top, all.size() - ROWS));
		u.text(all.size() + " of " + Wire.FILES + " files", x + 4, y + 4, Os.SOFT);
		u.button("drive", "USB drive", x + w - 62, y + 1, 58);
		u.fill(x + 3, y + 14, w - 6, 1, Os.RULE);
		if (all.isEmpty()) u.text("Nothing yet. Notes and Paint save here.", x + 4, y + 22, Os.SOFT);
		for (int i = top; i < all.size() && i < top + ROWS; i++) {
			Desk.File f = all.get(i);
			int ry = y + 17 + (i - top) * 12;
			boolean on = Desk.key(f.name()).equals(chosen);
			if (on) u.fill(x + 3, ry - 1, w - 6, 12, (os.accent() & 0xFFFFFF) | 0x70000000);
			else if (u.over(x + 3, ry - 1, w - 6, 12)) u.fill(x + 3, ry - 1, w - 6, 12, 0xFFE3E5EE);
			u.icon(f.kind(), x + 4, ry - 1, 1);
			String what = Desk.PICTURE.equals(f.kind()) ? Desk.pictureSize(f.body()) + "x" + Desk.pictureSize(f.body()) : f.body().length() + " letters";
			u.text(u.fit(f.name(), w - 90), x + 20, ry + 1, Os.INK);
			u.text(what, x + w - 6 - u.s.textWidth(what), ry + 1, Os.SOFT);
			u.hot("row:" + i, x + 3, ry - 1, w - 6, 12);
		}
		int by = y + h - 32;
		if (renaming) {
			u.field("f:name", name, x + 3, by, 112, 13);
			u.button("ok", "OK", x + 118, by, 30, true);
			u.button("no", "Cancel", x + 151, by, 44);
		} else {
			u.button("open", "Open", x + 3, by, 44, chosen != null);
			u.button("ren", "Rename", x + 50, by, 50);
			u.button("del", "Delete", x + 103, by, 46);
		}
		Desk.File f = chosen();
		u.button("print", "Print", x + 3, by + 16, 44);
		if (f == null || Desk.NOTE.equals(f.kind())) u.button("pin", f != null && os.pins.contains(chosen) ? "Unpin" : "Pin", x + 50, by + 16, 50);
		u.button("tousb", "To USB", x + 103, by + 16, 46);
	}

	@Override
	void act(String what, int px, int py) {
		Desk.File f = chosen();
		if (what.startsWith("usb:")) {
			int i = Wire.number(what.substring(4), -1);
			if (i >= 0 && i < os.usb.size()) chosen = Desk.key(os.usb.get(i)[1]);
			return;
		}
		if (what.startsWith("row:")) {
			List<Desk.File> all = all();
			int i = Wire.number(what.substring(4), -1);
			if (i < 0 || i >= all.size()) return;
			String key = Desk.key(all.get(i).name());
			// A second click on the same file opens it.
			if (key.equals(chosen)) os.openFile(all.get(i));
			chosen = key;
			renaming = false;
			return;
		}
		switch (what) {
			case "open" -> {
				if (f != null) os.openFile(f);
			}
			case "ren" -> {
				if (f == null) return;
				renaming = true;
				name.set(f.name());
				focus = name;
			}
			case "del" -> {
				if (f != null) os.send(Wire.DELETE, f.name());
				chosen = null;
			}
			case "ok" -> {
				if (f != null) os.send(Wire.RENAME, f.name(), name.text());
				renaming = false;
				chosen = null;
			}
			case "no" -> renaming = false;
			case "print" -> {
				if (f != null) os.send(Wire.PRINT, f.name());
			}
			case "pin" -> {
				if (f != null) os.send(Wire.PIN, f.name(), os.pins.contains(chosen) ? "0" : "1");
			}
			case "tousb" -> {
				if (f != null) os.send(Wire.USB, "out", f.name());
			}
			case "drive" -> {
				drive = true;
				renaming = false;
				chosen = null;
				os.send(Wire.USB);
			}
			case "back" -> {
				drive = false;
				chosen = null;
			}
			case "usblook" -> os.send(Wire.USB);
			case "usbin" -> {
				if (onDrive() != null) os.send(Wire.USB, "in", onDrive()[1]);
			}
			case "usbdel" -> {
				if (onDrive() != null) os.send(Wire.USB, "del", onDrive()[1]);
				chosen = null;
			}
			default -> {
			}
		}
	}

	@Override
	void key(Os.Key k) {
		if (renaming && k == Os.Key.ENTER) act("ok", 0, 0);
		else if (renaming) super.key(k);
	}

	@Override
	void typed(String t) {
		if (renaming) super.typed(t);
	}

	@Override
	void scroll(int lines) {
		top -= lines;
	}

	@Override
	String state() {
		return "chosen=" + chosen + " renaming=" + renaming + (drive ? " drive=" + (os.usbHeld ? os.usb.size() : "none") : "");
	}
}

/** A page to write on. */
final class NotesApp extends App {
	private final Field name = field("f:name", Wire.NAME, false), body = field("f:body", Wire.BODY, true);

	NotesApp(Os os) {
		super(os, "notes", 220, 158);
		stretch = true;
		focus = body;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.text("Name", x + 4, y + 6, Os.SOFT);
		u.field("f:name", name, x + 32, y + 3, 118, 13);
		u.button("new", "New", x + 153, y + 3, 28);
		u.button("save", "Save", x + 184, y + 3, 33, true);
		u.field("f:body", body, x + 3, y + 19, w - 6, h - 37);
		u.text(body.text().length() + " of " + Wire.BODY + " letters", x + 4, y + h - 12, Os.SOFT);
		boolean pinned = os.pins.contains(Desk.key(name.text().trim()));
		u.button("pin", pinned ? "Unpin" : "Pin", x + w - 83, y + h - 15, 38);
		u.button("print", "Print", x + w - 42, y + h - 15, 38);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("new")) {
			name.set("");
			body.set("");
			focus = name;
		} else if (what.equals("save")) {
			os.send(Wire.SAVE, Desk.NOTE, name.text(), body.text());
		} else if (what.equals("print")) {
			// What stands here is saved first: the printer prints the file.
			os.send(Wire.SAVE, Desk.NOTE, name.text(), body.text());
			os.send(Wire.PRINT, name.text());
		} else if (what.equals("pin")) {
			boolean pinned = os.pins.contains(Desk.key(name.text().trim()));
			if (!pinned) os.send(Wire.SAVE, Desk.NOTE, name.text(), body.text());
			os.send(Wire.PIN, name.text(), pinned ? "0" : "1");
		}
	}

	@Override
	void load(Desk.File f) {
		name.set(f.name());
		body.set(f.body());
		focus = body;
	}

	@Override
	String state() {
		return name.text() + "|" + body.text();
	}
}

/** Pictures of 16 or 32 dots a side, in sixteen colours. */
final class PaintApp extends App {
	static final int[] COLOURS = {0xFFFFFFFF, 0xFFC6C6C6, 0xFF7F7F7F, 0xFF1D1D21, 0xFF835432, 0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F, 0xFF5E7C16, 0xFF169C9C, 0xFF3AB3DA, 0xFF3C44AA, 0xFF8932B8, 0xFFC74EBD, 0xFFF38BAA};
	private static final int SIDE = 128;
	private int size = 16, colour = 3;
	private final int[] dots = new int[32 * 32];
	private boolean bucket, painting;
	private final Field name = field("f:name", Wire.NAME, false);

	PaintApp(Os os) {
		super(os, "paint", 222, 156);
	}

	private void dot(int px, int py) {
		int cell = SIDE / size, cx = (px - 4) / cell, cy = (py - 4) / cell;
		if (px < 4 || py < 4 || cx >= size || cy >= size) return;
		if (!bucket) {
			dots[cy * 32 + cx] = colour;
			return;
		}
		int from = dots[cy * 32 + cx];
		if (from == colour) return;
		ArrayDeque<int[]> todo = new ArrayDeque<>();
		todo.add(new int[] {cx, cy});
		while (!todo.isEmpty()) {
			int[] at = todo.poll();
			if (at[0] < 0 || at[1] < 0 || at[0] >= size || at[1] >= size || dots[at[1] * 32 + at[0]] != from) continue;
			dots[at[1] * 32 + at[0]] = colour;
			todo.add(new int[] {at[0] + 1, at[1]});
			todo.add(new int[] {at[0] - 1, at[1]});
			todo.add(new int[] {at[0], at[1] + 1});
			todo.add(new int[] {at[0], at[1] - 1});
		}
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (!os.down) painting = false;
		if (painting && u.front() && !bucket) dot(os.mx - x, os.my - y);
		int cell = SIDE / size;
		u.fill(x + 3, y + 3, SIDE + 2, SIDE + 2, 0xFF8A8D9A);
		for (int r = 0; r < size; r++) {
			for (int c = 0; c < size;) {
				int ink = dots[r * 32 + c], end = c + 1;
				while (end < size && dots[r * 32 + end] == ink) end++;
				u.fill(x + 4 + c * cell, y + 4 + r * cell, (end - c) * cell, cell, COLOURS[ink]);
				c = end;
			}
		}
		u.hot("canvas", x + 4, y + 4, SIDE, SIDE);
		for (int i = 0; i < 16; i++) {
			int cx = x + 138 + (i % 2) * 15, cy = y + 4 + (i / 2) * 15;
			u.box(cx, cy, 14, 14, i == colour ? Os.INK : Os.RULE, COLOURS[i]);
			if (i == colour) u.box(cx + 1, cy + 1, 12, 12, Os.WHITE, COLOURS[i]);
			u.hot("c:" + i, cx, cy, 14, 14);
		}
		u.button("pen", "Pencil", x + 172, y + 4, 46, !bucket);
		u.button("bucket", "Fill", x + 172, y + 20, 46, bucket);
		u.button("clear", "Clear", x + 172, y + 44, 46);
		u.button("size", size + "x" + size, x + 172, y + 60, 46);
		u.text("Colour", x + 172, y + 84, Os.SOFT);
		u.box(x + 172, y + 94, 46, 14, Os.INK, COLOURS[colour]);
		u.button("print", "Print", x + 172, y + 116, 46);
		u.text("Name", x + 4, y + 142, Os.SOFT);
		u.field("f:name", name, x + 32, y + 139, 118, 13);
		u.button("save", "Save", x + 154, y + 139, 40, true);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("c:")) {
			colour = Math.floorMod(Wire.number(what.substring(2), colour), 16);
			return;
		}
		switch (what) {
			case "canvas" -> {
				dot(px, py);
				painting = true;
			}
			case "pen" -> bucket = false;
			case "bucket" -> bucket = true;
			case "clear" -> java.util.Arrays.fill(dots, 0);
			case "size" -> {
				size = size == 16 ? 32 : 16;
				java.util.Arrays.fill(dots, 0);
			}
			case "save" -> os.send(Wire.SAVE, Desk.PICTURE, name.text(), body());
			case "print" -> {
				// What is painted is saved first: the printer prints the file, as a map to hang on a wall.
				os.send(Wire.SAVE, Desk.PICTURE, name.text(), body());
				os.send(Wire.PRINT, name.text());
			}
			default -> {
			}
		}
	}

	private String body() {
		StringBuilder b = new StringBuilder(size + ":");
		for (int r = 0; r < size; r++) for (int c = 0; c < size; c++) b.append(Character.forDigit(dots[r * 32 + c], 16));
		return b.toString();
	}

	@Override
	void load(Desk.File f) {
		int side = Desk.pictureSize(f.body());
		if (side == 0) return;
		size = side;
		java.util.Arrays.fill(dots, 0);
		int from = f.body().indexOf(':') + 1;
		for (int r = 0; r < size; r++) for (int c = 0; c < size; c++) dots[r * 32 + c] = Character.digit(f.body().charAt(from + r * size + c), 16);
		name.set(f.name());
	}

	@Override
	String state() {
		int inked = 0;
		for (int r = 0; r < size; r++) for (int c = 0; c < size; c++) if (dots[r * 32 + c] != 0) inked++;
		return "size=" + size + " colour=" + colour + " inked=" + inked + " name=" + name.text();
	}
}

/** Mail between the players of the server, by name. */
final class MailApp extends App {
	private static final int ROWS = 11;
	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);
	private int mode, top, reading = -1;
	private String with = "";
	private final Field to = field("f:to", 16, false), subject = field("f:subject", Wire.SUBJECT, false), body = field("f:body", Wire.LETTER, true);

	MailApp(Os os) {
		super(os, "mail", 240, 164);
	}

	@Override
	String heading() {
		int n = os.unread();
		return n > 0 ? "DynaMail (" + n + " new)" : "DynaMail";
	}

	private Desk.Mail reading() {
		for (Desk.Mail m : os.mails) if (m.id() == reading) return m;
		return null;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (mode == 1 && reading() == null) mode = 0;
		if (!with.isEmpty() && !os.files.containsKey(with)) with = "";
		if (mode == 0) {
			u.button("new", "Write", x + 3, y + 3, 40, true);
			String count = os.mails.size() == 1 ? "1 letter" : os.mails.size() + " letters";
			u.text(count, x + w - 4 - u.s.textWidth(count), y + 6, Os.SOFT);
			u.fill(x + 3, y + 18, w - 6, 1, Os.RULE);
			if (os.mails.isEmpty()) u.text("No mail. Write to a player by their name.", x + 4, y + 26, Os.SOFT);
			top = Math.max(0, Math.min(top, os.mails.size() - ROWS));
			for (int i = top; i < os.mails.size() && i < top + ROWS; i++) {
				// The newest letter is at the top.
				Desk.Mail m = os.mails.get(os.mails.size() - 1 - i);
				int ry = y + 21 + (i - top) * 12;
				if (u.over(x + 3, ry - 1, w - 6, 12)) u.fill(x + 3, ry - 1, w - 6, 12, 0xFFE3E5EE);
				if (!m.read()) u.fill(x + 5, ry + 3, 4, 4, os.accent());
				u.text(u.fit(m.from(), 58), x + 12, ry + 1, m.read() ? Os.SOFT : Os.INK);
				u.text(u.fit(m.subject(), w - 96), x + 74, ry + 1, m.read() ? Os.SOFT : Os.INK);
				if (m.attachment() != null) u.icon(m.attachment().kind(), x + w - 17, ry - 1, 1);
				u.hot("m:" + m.id(), x + 3, ry - 1, w - 6, 12);
			}
		} else if (mode == 1) {
			Desk.Mail m = reading();
			u.button("back", "Back", x + 3, y + 3, 36);
			u.button("reply", "Reply", x + 42, y + 3, 40, true);
			u.button("del", "Delete", x + 85, y + 3, 44);
			u.text("From " + m.from(), x + 4, y + 21, Os.SOFT);
			String when = WHEN.format(Instant.ofEpochMilli(m.time()).atZone(ZoneId.systemDefault()));
			u.text(when, x + w - 4 - u.s.textWidth(when), y + 21, Os.SOFT);
			u.text(u.fit(m.subject(), w - 8), x + 4, y + 32, Os.INK);
			u.fill(x + 3, y + 43, w - 6, 1, Os.RULE);
			int room = (h - 48 - (m.attachment() == null ? 2 : 20)) / Surface.LINE;
			List<String> lines = u.wrap(m.body(), w - 8);
			for (int i = 0; i < lines.size() && i < room; i++) u.text(lines.get(i), x + 4, y + 47 + i * Surface.LINE, Os.INK);
			if (m.attachment() != null) {
				u.fill(x + 3, y + h - 19, w - 6, 1, Os.RULE);
				u.icon(m.attachment().kind(), x + 4, y + h - 15, 1);
				u.text(u.fit(m.attachment().name(), w - 124), x + 20, y + h - 13, Os.INK);
				u.button("keep", "Save to my files", x + w - 97, y + h - 16, 94);
			}
		} else {
			u.button("back", "Back", x + 3, y + 3, 36);
			u.button("send", "Send", x + w - 47, y + 3, 44, true);
			u.text("To", x + 4, y + 23, Os.SOFT);
			u.field("f:to", to, x + 44, y + 20, 110, 13);
			u.text("Subject", x + 4, y + 38, Os.SOFT);
			u.field("f:subject", subject, x + 44, y + 35, w - 47, 13);
			u.field("f:body", body, x + 3, y + 51, w - 6, h - 70);
			Desk.File f = os.files.get(with);
			u.button("attach", f == null ? "Attach a file" : "With: " + f.name(), x + 3, y + h - 16, 130);
		}
	}

	private void blank() {
		to.set("");
		subject.set("");
		body.set("");
		with = "";
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("m:")) {
			reading = Wire.number(what.substring(2), -1);
			mode = 1;
			Desk.Mail m = reading();
			if (m != null && !m.read()) os.send(Wire.READ, "" + reading);
			return;
		}
		Desk.Mail m = reading();
		switch (what) {
			case "new" -> {
				blank();
				mode = 2;
				focus = to;
			}
			case "back" -> mode = 0;
			case "reply" -> {
				if (m == null) return;
				blank();
				to.set(m.from());
				subject.set(m.subject().startsWith("Re: ") ? m.subject() : "Re: " + m.subject());
				mode = 2;
				focus = body;
			}
			case "del" -> {
				if (m != null) os.send(Wire.UNMAIL, "" + m.id());
				mode = 0;
			}
			case "keep" -> {
				if (m != null && m.attachment() != null) os.send(Wire.SAVE, m.attachment().kind(), m.attachment().name(), m.attachment().body());
			}
			case "attach" -> {
				// Each click takes the next file; after the last, none.
				List<String> keys = new ArrayList<>(os.files.keySet());
				int at = keys.indexOf(with);
				with = at + 1 < keys.size() ? keys.get(at + 1) : "";
			}
			case "send" -> {
				Desk.File f = os.files.get(with);
				os.send(Wire.SEND, to.text(), subject.text(), body.text(), f == null ? "" : f.name());
			}
			default -> {
			}
		}
	}

	@Override
	void said(boolean good, String text) {
		if (good && mode == 2 && text.startsWith("Sent to")) {
			blank();
			mode = 0;
		}
	}

	@Override
	void scroll(int lines) {
		top -= lines;
	}

	@Override
	String state() {
		return "mode=" + mode + " to=" + to.text() + " with=" + with;
	}
}

/** The market: more apps to put on the desk, and to take off it again. */
final class MarketApp extends App {
	private static final String[] ABOUT = {"Sums, for shopkeepers and builders.", "Eat, grow, and do not bite yourself.", "Talk with everybody on your router.", "One board that everybody on the router draws on.",
			"The desk by typed commands. Try cowsay.", "Creepers under the grass. Open the rest.", "Slide the tiles; equal ones join.", "Turn the switches around your router: redstone from afar.",
			"Old tunes, played at the router's speakers.", "Brewing, villager trades, and what the anvil asks.", "Search the chests around your router.", "The world's clock, its moon, the weather to come.",
			"Diamonds and emeralds in an account; send them.", "What the server's operators publish.", "Try a picture on: as a shirt, a cape, a banner."};
	/** As many apps as a page shows. */
	static final int PAGE = 8;
	private int page;

	MarketApp(Os os) {
		super(os, "market", 268, 52 + PAGE / 2 * 30);
	}

	private static int pages() {
		return (Desk.OPTIONAL.size() + PAGE - 1) / PAGE;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.icon("crown", x + 4, y + 2, 1);
		u.text("Apps by Dynacrown", x + 20, y + 4, Os.SOFT);
		u.fill(x + 3, y + 15, w - 6, 1, Os.RULE);
		String about = "Point at an app to read what it does.";
		page = Math.floorMod(page, pages());
		String of = (page + 1) + " of " + pages();
		u.button("next", ">", x + w - 20, y + 1, 16);
		u.text(of, x + w - 24 - u.s.textWidth(of), y + 4, Os.SOFT);
		u.button("prev", "<", x + w - 46 - u.s.textWidth(of), y + 1, 16);
		for (int i = page * PAGE; i < Desk.OPTIONAL.size() && i < (page + 1) * PAGE; i++) {
			String app = Desk.OPTIONAL.get(i);
			int at = i - page * PAGE, cx = x + 4 + (at % 2) * 132, ry = y + 19 + (at / 2) * 30;
			if (u.over(cx, ry, 130, 28)) {
				u.fill(cx, ry, 130, 28, 0xFFE4E6EE);
				about = ABOUT[i];
			}
			u.icon(app, cx + 2, ry + 2, 2);
			boolean has = os.installed.contains(app);
			u.text(u.fit(Os.title(app), 56), cx + 30, ry + 2, Os.INK);
			u.text(has ? "On your desk" : "Free", cx + 30, ry + 12, has ? 0xFF2F8F47 : Os.SOFT);
			u.button("get:" + app, has ? "Remove" : "Install", cx + 86, ry + 2, 42, !has);
		}
		u.fill(x + 3, y + h - 15, w - 6, 1, Os.RULE);
		u.text(u.fit(about, w - 8), x + 4, y + h - 10, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("next")) page = Math.floorMod(page + 1, pages());
		else if (what.equals("prev")) page = Math.floorMod(page - 1, pages());
		if (!what.startsWith("get:")) return;
		String app = what.substring(4);
		os.send(os.installed.contains(app) ? Wire.REMOVE : Wire.INSTALL, app);
	}

	@Override
	void scroll(int lines) {
		page = Math.floorMod(page - lines, pages());
	}

	@Override
	String state() {
		return "page=" + (page + 1) + " of " + pages();
	}
}

/** How the desktop looks, what is pinned to it, and the password of the desk. */
final class SettingsApp extends App {
	private final Field pass = field("f:pass", Wire.PASS, false);

	SettingsApp(Os os) {
		super(os, "settings", 222, 172);
		pass.secret = true;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.text("Wallpaper: " + Wallpaper.NAMES[Math.floorMod(os.wallpaper, Wallpaper.NAMES.length)], x + 4, y + 4, Os.SOFT);
		for (int i = 0; i < Wallpaper.NAMES.length; i++) {
			int tx = x + 4 + i * 36;
			u.fill(tx - 1, y + 14, 34, 22, i == os.wallpaper ? Os.INK : Os.RULE);
			Wallpaper.draw(u.s, tx, y + 15, 32, 20, i, os.accent());
			u.hot("w:" + i, tx - 1, y + 14, 34, 22);
		}
		u.text("Colour", x + 4, y + 43, Os.SOFT);
		for (int i = 0; i < Os.ACCENT.length; i++) {
			int tx = x + 4 + i * 22;
			u.box(tx, y + 54, 18, 18, i == os.accent ? Os.INK : Os.RULE, Os.ACCENT[i]);
			u.hot("a:" + i, tx, y + 54, 18, 18);
		}
		u.fill(x + 3, y + 77, w - 6, 1, Os.RULE);
		u.text("Desktop", x + 4, y + 84, Os.SOFT);
		u.button("wid:" + Desk.CLOCK, "Clock", x + 50, y + 81, 40, (os.widgets & Desk.CLOCK) != 0);
		u.button("wid:" + Desk.STICKIES, "Notes", x + 93, y + 81, 40, (os.widgets & Desk.STICKIES) != 0);
		u.button("wid:" + Desk.SUMS, "Sums", x + 136, y + 81, 40, (os.widgets & Desk.SUMS) != 0);
		u.text("Lock", x + 4, y + 102, Os.SOFT);
		u.field("f:pass", pass, x + 50, y + 99, 83, 13);
		u.button("lock", "Set", x + 136, y + 99, 40, true);
		if (os.hasLock) u.button("unlock", "Off", x + 179, y + 99, 36);
		u.text(u.fit(os.hasLock ? "This desk asks for its password." : pass.text().isEmpty() ? "No password: the desk opens at once." : "Press Set: the desk will ask for it.", w - 8), x + 4, y + 116, os.hasLock ? 0xFF2F8F47 : Os.SOFT);
		u.fill(x + 3, y + 128, w - 6, 1, Os.RULE);
		u.icon("crown", x + 6, y + 133, 2);
		u.text("DynaOS 0.3", x + 38, y + 134, Os.INK);
		u.text("Dyna Laptop, by Dynacrown", x + 38, y + 145, Os.SOFT);
		u.text(u.fit(os.owner + "'s desk, on every laptop.", w - 8), x + 4, y + 161, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("wid:")) {
			os.send(Wire.WID, "" + (os.widgets ^ Wire.number(what.substring(4), 0)));
			return;
		}
		if (what.equals("lock")) {
			if (pass.text().isEmpty()) return;
			os.send(Wire.LOCK, "set", pass.text());
			pass.set("");
			return;
		}
		if (what.equals("unlock")) {
			os.send(Wire.LOCK, "set", "");
			pass.set("");
			return;
		}
		if (what.startsWith("w:")) os.wallpaper = Wire.number(what.substring(2), os.wallpaper);
		else if (what.startsWith("a:")) os.accent = Wire.number(what.substring(2), os.accent);
		else return;
		os.send(Wire.SET, "" + os.wallpaper, "" + os.accent);
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) act("lock", 0, 0);
		else super.key(k);
	}

	@Override
	String state() {
		return "widgets=" + os.widgets + " lock=" + os.hasLock;
	}
}

/** Sums. */
final class CalcApp extends App {
	private static final String[] KEYS = {"C", "+/-", "%", "/", "7", "8", "9", "*", "4", "5", "6", "-", "1", "2", "3", "+", "0", ".", "<", "="};
	private String shown = "0";
	private double kept;
	private char op;
	private boolean fresh = true;

	CalcApp(Os os) {
		super(os, "calc", 104, 128);
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.box(x + 4, y + 4, 96, 18, 0xFF8A8D9A, Os.WHITE);
		u.text(shown, x + 96 - u.s.textWidth(shown), y + 9, Os.INK);
		for (int i = 0; i < KEYS.length; i++) u.button("k:" + KEYS[i], KEYS[i], x + 4 + (i % 4) * 24, y + 28 + (i / 4) * 20, 22, i % 4 == 3);
	}

	private double value() {
		try {
			return Double.parseDouble(shown);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String show(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v)) return "Cannot";
		if (v == Math.rint(v) && Math.abs(v) < 1e12) return Long.toString((long) v);
		String s = new BigDecimal(v).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
		return s.length() > 14 ? s.substring(0, 14) : s;
	}

	private void work() {
		double b = value();
		kept = switch (op) {
			case '+' -> kept + b;
			case '-' -> kept - b;
			case '*' -> kept * b;
			case '/' -> b == 0 ? Double.NaN : kept / b;
			default -> b;
		};
		shown = show(kept);
	}

	void press(String k) {
		if (k.length() == 1 && Character.isDigit(k.charAt(0))) {
			if (fresh || shown.equals("0")) shown = k;
			else if (shown.length() < 12) shown += k;
			fresh = false;
			return;
		}
		switch (k) {
			case "." -> {
				if (fresh) shown = "0.";
				else if (!shown.contains(".")) shown += ".";
				fresh = false;
			}
			case "<" -> {
				if (!fresh) shown = shown.length() > 1 ? shown.substring(0, shown.length() - 1) : "0";
			}
			case "C" -> {
				shown = "0";
				kept = 0;
				op = 0;
				fresh = true;
			}
			case "+/-" -> {
				if (value() != 0) shown = shown.startsWith("-") ? shown.substring(1) : "-" + shown;
			}
			case "%" -> {
				shown = show(value() / 100);
				fresh = true;
			}
			case "+", "-", "*", "/" -> {
				if (op != 0 && !fresh) work();
				else kept = value();
				op = k.charAt(0);
				fresh = true;
			}
			case "=" -> {
				if (op != 0) work();
				op = 0;
				fresh = true;
			}
			default -> {
			}
		}
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("k:")) press(what.substring(2));
	}

	@Override
	void typed(String t) {
		for (int i = 0; i < t.length(); i++) {
			String k = t.substring(i, i + 1);
			if ("0123456789.+-*/=%".contains(k)) press(k);
			else if (k.equalsIgnoreCase("c")) press("C");
		}
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) press("=");
		else if (k == Os.Key.BACKSPACE) press("<");
	}

	@Override
	String state() {
		return shown;
	}
}

/** The old game: eat, grow, do not bite yourself. */
final class SnakeApp extends App {
	private static final int COLS = 20, ROWS = 14, CELL = 8, STEP_MS = 140;
	private final ArrayDeque<int[]> body = new ArrayDeque<>();
	private final Random random = new Random(7);
	private int dx, dy, nextX, nextY, score, best;
	private int[] food;
	private boolean alive, started;
	private long last;

	SnakeApp(Os os) {
		super(os, "snake", 168, 134);
		begin();
	}

	private void begin() {
		body.clear();
		for (int i = 0; i < 3; i++) body.addLast(new int[] {6 - i, ROWS / 2});
		dx = nextX = 1;
		dy = nextY = 0;
		score = 0;
		alive = true;
		started = false;
		food();
	}

	private boolean on(int x, int y) {
		for (int[] part : body) if (part[0] == x && part[1] == y) return true;
		return false;
	}

	private void food() {
		do {
			food = new int[] {random.nextInt(COLS), random.nextInt(ROWS)};
		} while (on(food[0], food[1]));
	}

	private void step() {
		dx = nextX;
		dy = nextY;
		int[] head = body.peekFirst();
		int x = head[0] + dx, y = head[1] + dy;
		if (x < 0 || y < 0 || x >= COLS || y >= ROWS || on(x, y)) {
			alive = false;
			best = Math.max(best, score);
			return;
		}
		body.addFirst(new int[] {x, y});
		if (x == food[0] && y == food[1]) {
			score++;
			food();
		} else {
			body.pollLast();
		}
	}

	private void turn(int x, int y) {
		if (!alive) return;
		if (x == -dx && y == -dy) return;
		nextX = x;
		nextY = y;
		started = true;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (alive && started && u.front()) {
			if (os.now - last > 1000) last = os.now - STEP_MS;
			while (alive && os.now - last >= STEP_MS) {
				last += STEP_MS;
				step();
			}
		} else {
			last = os.now;
		}
		u.fill(x + 3, y + 3, COLS * CELL + 2, ROWS * CELL + 2, 0xFF0A1F12);
		u.fill(x + 4, y + 4, COLS * CELL, ROWS * CELL, 0xFF143A22);
		u.fill(x + 4 + food[0] * CELL + 1, y + 4 + food[1] * CELL + 1, CELL - 2, CELL - 2, 0xFFE0453F);
		boolean head = true;
		for (int[] part : body) {
			u.fill(x + 4 + part[0] * CELL, y + 4 + part[1] * CELL, CELL, CELL, head ? 0xFFB6F08A : alive ? 0xFF5FCB4A : 0xFF6B7A66);
			head = false;
		}
		u.text("Score " + score + (best > 0 ? "   Best " + best : ""), x + 4, y + 122, Os.INK);
		String hint = !alive ? "Ouch! Enter: again" : !started ? "Arrows or WASD" : "";
		u.text(hint, x + w - 4 - u.s.textWidth(hint), y + 122, alive ? Os.SOFT : 0xFFB02E26);
	}

	@Override
	void key(Os.Key k) {
		switch (k) {
			case UP -> turn(0, -1);
			case DOWN -> turn(0, 1);
			case LEFT -> turn(-1, 0);
			case RIGHT -> turn(1, 0);
			case ENTER -> {
				if (!alive) begin();
			}
			default -> {
			}
		}
	}

	@Override
	void typed(String t) {
		for (char c : t.toLowerCase(Locale.ROOT).toCharArray()) {
			switch (c) {
				case 'w' -> turn(0, -1);
				case 's' -> turn(0, 1);
				case 'a' -> turn(-1, 0);
				case 'd' -> turn(1, 0);
				case ' ' -> {
					if (!alive) begin();
				}
				default -> {
				}
			}
		}
	}

	@Override
	String state() {
		int[] head = body.peekFirst();
		return "score=" + score + " alive=" + alive + " started=" + started + " length=" + body.size() + " head=" + head[0] + "," + head[1] + " food=" + food[0] + "," + food[1];
	}
}

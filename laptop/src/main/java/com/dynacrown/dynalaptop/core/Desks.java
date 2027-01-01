package com.dynacrown.dynalaptop.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * The server's side of every laptop: it keeps each player's desk in a file of their own, does
 * what a screen asks (after looking whether it may), and carries mail from one desk to another.
 * Nothing of Minecraft is used here.
 */
public final class Desks {
	/** What the server does for the desks. */
	public interface Out {
		/** A line for the screen of that player. */
		void send(UUID to, String text);

		/** A line in that player's chat; nothing happens when they are not on the server. */
		void tell(UUID to, String text);

		/** Closes the lid of the laptop that player sits at. */
		void lid(UUID player);

		void warn(String text);
	}

	private final Path dir;
	private final Out out;
	private final LongSupplier clock;
	private final Map<UUID, Desk> desks = new HashMap<>();
	/** Who sits at a laptop right now. */
	private final Map<UUID, Boolean> sitting = new HashMap<>();
	/** Everybody the server has seen, by their name in small letters. */
	private final Map<String, UUID> ids = new HashMap<>();
	private final Map<UUID, String> names = new HashMap<>();

	public Desks(Path dir, Out out, LongSupplier clock) {
		this.dir = dir;
		this.out = out;
		this.clock = clock;
		try {
			Files.createDirectories(dir);
			Path file = dir.resolve("players.txt");
			if (Files.isRegularFile(file)) {
				for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
					String[] p = Wire.split(line);
					if (p.length < 2) continue;
					try {
						UUID id = UUID.fromString(p[0]);
						names.put(id, p[1]);
						ids.put(p[1].toLowerCase(Locale.ROOT), id);
					} catch (IllegalArgumentException e) {
						// A damaged line: the player is known again when they next join.
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			out.warn("The laptops' folder " + dir + " cannot be used: " + e);
		}
	}

	/** A player is on the server: mail can be sent to their name from now on. */
	public void seen(UUID id, String name) {
		if (id == null || name == null || name.isEmpty() || name.equals(names.get(id))) return;
		String old = names.put(id, name);
		if (old != null) ids.remove(old.toLowerCase(Locale.ROOT), id);
		ids.put(name.toLowerCase(Locale.ROOT), id);
		StringBuilder b = new StringBuilder();
		for (Map.Entry<UUID, String> e : names.entrySet()) b.append(Wire.join(e.getKey().toString(), e.getValue())).append('\n');
		write(dir.resolve("players.txt"), b.toString());
	}

	private void write(Path file, String text) {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, text, StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException e) {
			out.warn("The laptops could not write " + file + ": " + e);
		}
	}

	/** The desk of a player, read from its file the first time; a new one for somebody new. */
	public Desk desk(UUID id) {
		Desk d = desks.get(id);
		if (d != null) return d;
		Path file = dir.resolve(id + ".txt");
		try {
			d = Files.isRegularFile(file) ? Desk.fromText(Files.readString(file, StandardCharsets.UTF_8)) : new Desk();
		} catch (IOException | RuntimeException e) {
			out.warn("The desk in " + file + " could not be read (" + e + "): it is kept as " + file.getFileName() + ".damaged and a new one begins");
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + ".damaged"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException | RuntimeException e2) {
				// It stays where it is, and is written over.
			}
			d = new Desk();
		}
		desks.put(id, d);
		return d;
	}

	private void keep(UUID id, Desk d) {
		write(dir.resolve(id + ".txt"), d.toText());
	}

	public boolean sitting(UUID id) {
		return sitting.containsKey(id);
	}

	/** A player sat down at a laptop: their screen is told everything on their desk. */
	public void open(UUID id, String name) {
		seen(id, name);
		Desk d = desk(id);
		if (!name.equals(d.owner)) {
			d.owner = name;
			keep(id, d);
		}
		sitting.put(id, true);
		out.send(id, Wire.join(Wire.OPEN, name, "" + d.wallpaper, "" + d.accent, String.join(",", d.installed)));
		for (Desk.File f : d.files.values()) out.send(id, Wire.join(Wire.FILE, f.kind(), f.name(), f.body()));
		for (Desk.Mail m : d.mails) out.send(id, Desk.mailLine(m));
	}

	/** The player left the server, or their screen closed. */
	public void left(UUID id) {
		sitting.remove(id);
	}

	/** Forgets the desks of players who are gone; they are read again when needed. */
	public void rest(UUID id) {
		sitting.remove(id);
		desks.remove(id);
	}

	private void say(UUID id, boolean good, String text) {
		out.send(id, Wire.join(Wire.SAY, good ? "1" : "0", text));
	}

	/** What a player's screen asks. Nothing is taken on trust: a screen can be made to send anything. */
	public void received(UUID id, String name, String text) {
		if (text == null || text.length() > Wire.MAX_CHARS) return;
		String[] p = Wire.split(text);
		if (Wire.CLOSE.equals(p[0])) {
			left(id);
			return;
		}
		if (Wire.LID.equals(p[0])) {
			if (sitting(id)) out.lid(id);
			left(id);
			return;
		}
		// Only somebody who sits at a laptop has a desk to change.
		if (!sitting(id)) return;
		Desk d = desk(id);
		switch (p[0]) {
			case Wire.SET -> {
				d.wallpaper = Math.floorMod(Wire.number(Wire.at(p, 1), d.wallpaper), Desk.WALLPAPERS);
				d.accent = Math.floorMod(Wire.number(Wire.at(p, 2), d.accent), Desk.ACCENTS);
				keep(id, d);
				out.send(id, Wire.join(Wire.LOOK, "" + d.wallpaper, "" + d.accent));
			}
			case Wire.SAVE -> {
				String kind = Wire.at(p, 1), file = Desk.cleanName(Wire.at(p, 2)), body = Wire.at(p, 3);
				if (file == null) {
					say(id, false, "Give the file a name.");
					return;
				}
				if (!Desk.fits(kind, body)) {
					say(id, false, body.length() > Wire.BODY ? "That is too long to save." : "That cannot be saved.");
					return;
				}
				Desk.File old = d.files.get(Desk.key(file));
				if (old == null && d.files.size() >= Wire.FILES) {
					say(id, false, "The drive is full (" + Wire.FILES + " files). Delete something first.");
					return;
				}
				if (old != null && !old.kind().equals(kind)) {
					say(id, false, "Another kind of file has that name.");
					return;
				}
				Desk.File f = new Desk.File(kind, old == null ? file : old.name(), body);
				d.files.put(Desk.key(file), f);
				keep(id, d);
				out.send(id, Wire.join(Wire.FILE, f.kind(), f.name(), f.body()));
				say(id, true, "Saved \"" + f.name() + "\".");
			}
			case Wire.DELETE -> {
				Desk.File f = d.files.remove(Desk.key(Wire.at(p, 1)));
				if (f == null) return;
				keep(id, d);
				out.send(id, Wire.join(Wire.GONE, f.name()));
			}
			case Wire.RENAME -> {
				String to = Desk.cleanName(Wire.at(p, 2));
				Desk.File f = d.files.get(Desk.key(Wire.at(p, 1)));
				if (f == null) return;
				if (to == null) {
					say(id, false, "Give the file a name.");
					return;
				}
				if (d.files.containsKey(Desk.key(to)) && !Desk.key(to).equals(Desk.key(f.name()))) {
					say(id, false, "There is a file with that name already.");
					return;
				}
				// The file keeps its place in the list: the screen is told the whole list again, in its order.
				Map<String, Desk.File> again = new java.util.LinkedHashMap<>();
				for (Map.Entry<String, Desk.File> e : d.files.entrySet()) {
					out.send(id, Wire.join(Wire.GONE, e.getValue().name()));
					if (e.getValue() == f) again.put(Desk.key(to), new Desk.File(f.kind(), to, f.body()));
					else again.put(e.getKey(), e.getValue());
				}
				d.files.clear();
				d.files.putAll(again);
				keep(id, d);
				for (Desk.File each : d.files.values()) out.send(id, Wire.join(Wire.FILE, each.kind(), each.name(), each.body()));
			}
			case Wire.INSTALL, Wire.REMOVE -> {
				String app = Wire.at(p, 1);
				if (!Desk.OPTIONAL.contains(app)) return;
				if (Wire.INSTALL.equals(p[0])) d.installed.add(app);
				else d.installed.remove(app);
				keep(id, d);
				out.send(id, Wire.join(Wire.APPS, String.join(",", d.installed)));
			}
			case Wire.READ -> {
				int which = Wire.number(Wire.at(p, 1), -1);
				for (int i = 0; i < d.mails.size(); i++) {
					if (d.mails.get(i).id() == which && !d.mails.get(i).read()) {
						d.mails.set(i, d.mails.get(i).asRead());
						keep(id, d);
						out.send(id, Desk.mailLine(d.mails.get(i)));
					}
				}
			}
			case Wire.UNMAIL -> {
				int which = Wire.number(Wire.at(p, 1), -1);
				if (d.mails.removeIf(m -> m.id() == which)) {
					keep(id, d);
					out.send(id, Wire.join(Wire.UNMAIL, "" + which));
				}
			}
			case Wire.SEND -> send(id, name, d, p);
			default -> {
			}
		}
	}

	private void send(UUID id, String name, Desk d, String[] p) {
		String to = Wire.at(p, 1).trim(), subject = Wire.at(p, 2).trim(), body = Wire.at(p, 3), with = Wire.at(p, 4);
		if (to.isEmpty()) {
			say(id, false, "Say who the mail is for.");
			return;
		}
		UUID other = ids.get(to.toLowerCase(Locale.ROOT));
		if (other == null) {
			say(id, false, "Nobody called \"" + to + "\" has been on this server.");
			return;
		}
		if (subject.isEmpty() && body.trim().isEmpty() && with.isEmpty()) {
			say(id, false, "There is nothing in the mail yet.");
			return;
		}
		if (subject.length() > Wire.SUBJECT) subject = subject.substring(0, Wire.SUBJECT);
		if (body.length() > Wire.LETTER) {
			say(id, false, "The mail is too long.");
			return;
		}
		Desk.File attachment = null;
		if (!with.isEmpty()) {
			attachment = d.files.get(Desk.key(with));
			if (attachment == null) {
				say(id, false, "The file \"" + with + "\" is not on this laptop any more.");
				return;
			}
		}
		Desk theirs = desk(other);
		// A full letter box lets its oldest letter that was read go; unread ones stay.
		if (theirs.mails.size() >= Wire.MAILS) {
			int oldest = -1;
			for (int i = 0; i < theirs.mails.size() && oldest < 0; i++) if (theirs.mails.get(i).read()) oldest = i;
			if (oldest < 0) {
				say(id, false, names.getOrDefault(other, to) + "'s letter box is full.");
				return;
			}
			int gone = theirs.mails.remove(oldest).id();
			if (sitting(other)) out.send(other, Wire.join(Wire.UNMAIL, "" + gone));
		}
		Desk.Mail m = new Desk.Mail(theirs.nextMail++, name, subject.isEmpty() ? "(no subject)" : subject, body, clock.getAsLong(), false, attachment);
		theirs.mails.add(m);
		keep(other, theirs);
		if (sitting(other)) out.send(other, Desk.mailLine(m));
		else out.tell(other, "You have mail from " + name + ". Open a laptop to read it.");
		say(id, true, "Sent to " + names.getOrDefault(other, to) + ".");
	}
}

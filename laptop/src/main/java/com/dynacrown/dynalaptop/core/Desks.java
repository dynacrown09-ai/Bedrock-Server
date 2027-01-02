package com.dynacrown.dynalaptop.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

		/** Everybody who is on the server now, at a laptop or not. */
		default List<UUID> online() {
			return List.of();
		}

		/** Closes the lid of the laptop that player sits at. */
		void lid(UUID player);

		void warn(String text);

		/** What the server knows of its world just now, a thing a line, for the page world.dyna. */
		default List<String> world(UUID reader) {
			return List.of();
		}

		/** Lets the printer there give out a written book with those pages; null when it did, else why not. */
		default String printBook(UUID who, Place printer, String title, List<String> pages) {
			return "This server has no printers.";
		}

		/** Lets the printer there give out a map with those colours (128 a side, row by row); null when it did, else why not. */
		default String printMap(UUID who, Place printer, String title, byte[] colours) {
			return "This server has no printers.";
		}

		/** The switch there gives redstone its signal, or stops. */
		default void power(Place node, boolean on) {
		}

		/** A note sounds there: 0 to 24, as a note block has them. */
		default void note(Place at, int note) {
		}

		/** The chests, barrels and the like no farther from there than that, with what is in them. */
		default List<Box> boxes(Place centre, int range) {
			return List.of();
		}

		/** Something glitters at that place for a moment, to show where it is. */
		default void glow(Place box) {
		}

		/** The sky where that player is: the time of the world, the weather (0 clear, 1 rain, 2 thunder), and the ticks the sky is held clear, until the rain changes, until the thunder changes. Null when unknown. */
		default long[] sky(UUID reader) {
			return null;
		}

		/** How many plain diamonds or emeralds that player carries. */
		default int carried(UUID who, String item) {
			return 0;
		}

		default boolean take(UUID who, String item, int n) {
			return false;
		}

		default void give(UUID who, String item, int n) {
		}

		/** Whether that player is an operator of the server (or the owner of a world of their own). */
		default boolean admin(UUID who) {
			return false;
		}

		/** The files on the USB drive that player holds, a line each; null when they hold none. */
		default List<String> usb(UUID who) {
			return null;
		}

		/** Writes the drive in that player's hand anew; false when there is none. */
		default boolean usb(UUID who, List<String> lines) {
			return false;
		}
	}

	/** A chest or the like: where it stands, what it is called, and how many it holds of each thing by its name. */
	public record Box(Place place, String kind, Map<String, Integer> items) {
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
	private final Routers routers = new Routers();
	/** Where the laptop stands that a player sits at, and the router that laptop is on. */
	private final Map<UUID, Place> places = new HashMap<>();
	private final Map<UUID, Routers.Router> linked = new HashMap<>();
	private final Map<UUID, Long> spoke = new HashMap<>();
	private Cloud cloud;
	private final Gear gear = new Gear();
	private final Bank bank = new Bank();
	private final News news = new News();
	/** The places that glitter, and for how many ticks still. */
	private final Map<Place, Integer> glows = new HashMap<>();
	private final Map<UUID, Integer> lockTries = new HashMap<>();
	private final Map<UUID, Long> lockWait = new HashMap<>(), asked = new HashMap<>();
	private boolean boardDirty;
	private int ticks;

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
			Path nets = dir.resolve("routers.txt");
			if (Files.isRegularFile(nets)) routers.fromText(Files.readString(nets, StandardCharsets.UTF_8));
			if (Files.isRegularFile(dir.resolve("gear.txt"))) gear.fromText(Files.readString(dir.resolve("gear.txt"), StandardCharsets.UTF_8));
			if (Files.isRegularFile(dir.resolve("bank.txt"))) bank.fromText(Files.readString(dir.resolve("bank.txt"), StandardCharsets.UTF_8));
			if (Files.isRegularFile(dir.resolve("news.txt"))) news.fromText(Files.readString(dir.resolve("news.txt"), StandardCharsets.UTF_8));
			if (Files.isRegularFile(dir.resolve("news-read.txt"))) {
				for (String line : Files.readString(dir.resolve("news-read.txt"), StandardCharsets.UTF_8).split("\n")) {
					String[] p = Wire.split(line);
					if (p.length < 2) continue;
					try {
						newsRead.put(UUID.fromString(p[0]), Wire.number(p[1], 0));
					} catch (IllegalArgumentException e) {
						// A damaged line: that player is told the newest headline once more.
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			out.warn("The laptops' folder " + dir + " cannot be used: " + e);
		}
	}

	public Routers routers() {
		return routers;
	}

	/** Gives the laptops Dyna Cloud, the accounts of the Pocket Phone mod; null takes it away. */
	public void cloud(Cloud cloud) {
		this.cloud = cloud;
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

	/** Whether that player sits at a laptop whose desk still asks for its password. */
	public boolean atLock(UUID id) {
		return Boolean.FALSE.equals(sitting.get(id));
	}

	public void open(UUID id, String name) {
		open(id, name, null);
	}

	/** A player sat down at the laptop at that place: their screen is told everything on their desk. */
	public void open(UUID id, String name, Place place) {
		if (sitting(id)) unlink(id, null);
		seen(id, name);
		Desk d = desk(id);
		if (!name.equals(d.owner)) {
			d.owner = name;
			keep(id, d);
		}
		if (place != null) places.put(id, place);
		else places.remove(id);
		if (d.locked()) {
			// A desk with a password shows nothing of itself until the password is given.
			sitting.put(id, false);
			out.send(id, openLine(id, name, d, true));
			return;
		}
		enter(id, name, d);
	}

	private String openLine(UUID id, String name, Desk d, boolean locked) {
		boolean big = !gear.near(places.get(id), Gear.BESIDE, Gear.MONITOR).isEmpty();
		return Wire.join(Wire.OPEN, name, "" + d.wallpaper, "" + d.accent, locked ? "" : String.join(",", d.installed), locked ? "1" : "0", big ? "1" : "0", "" + d.widgets, String.join("/", d.pins),
				d.locked() ? "1" : "0", out.admin(id) ? "1" : "0");
	}

	/** The desk opens: the screen is told everything on it. */
	private void enter(UUID id, String name, Desk d) {
		sitting.put(id, true);
		out.send(id, openLine(id, name, d, false));
		for (Desk.File f : d.files.values()) out.send(id, Wire.join(Wire.FILE, f.kind(), f.name(), f.body()));
		for (Desk.Mail m : d.mails) out.send(id, Desk.mailLine(m));
		Place place = places.get(id);
		// The router the desk was on last takes it again, if it is near and still knows the player.
		Routers.Router r = d.net.isEmpty() ? null : routers.byKey(d.net);
		if (r != null && place != null && r.place.distance(place) <= Routers.RANGE && routers.known(r, id)) link(id, name, r);
		else out.send(id, Wire.LINK);
		out.send(id, cloudLine(id, d));
		out.send(id, usbLine(id));
	}

	/** The player left the server, or their screen closed. */
	public void left(UUID id) {
		unlink(id, null);
		places.remove(id);
		sitting.remove(id);
	}

	/** Forgets the desks of players who are gone; they are read again when needed. */
	public void rest(UUID id) {
		left(id);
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
		if (atLock(id)) {
			if (Wire.UNLOCK.equals(p[0])) unlock(id, name, Wire.at(p, 1));
			return;
		}
		Desk d = desk(id);
		switch (p[0]) {
			case Wire.SET -> {
				d.wallpaper = Math.floorMod(Wire.number(Wire.at(p, 1), d.wallpaper), Desk.WALLPAPERS);
				d.accent = Math.floorMod(Wire.number(Wire.at(p, 2), d.accent), Desk.ACCENTS);
				keep(id, d);
				out.send(id, Wire.join(Wire.LOOK, "" + d.wallpaper, "" + d.accent));
			}
			case Wire.SAVE -> {
				String problem = save(id, d, Wire.at(p, 1), Wire.at(p, 2), Wire.at(p, 3));
				if (problem != null) say(id, false, problem);
				else say(id, true, "Saved \"" + d.files.get(Desk.key(Desk.cleanName(Wire.at(p, 2)))).name() + "\".");
			}
			case Wire.DELETE -> delete(id, d, Wire.at(p, 1));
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
			case Wire.CLOUD -> cloud(id, d, Wire.at(p, 1), Wire.at(p, 2));
			default -> {
				if (!more(id, name, d, p)) network(id, name, d, p);
			}
		}
	}

	/** Null when the file is kept now, else why not. A screen that shows the desk is told. */
	private String save(UUID id, Desk d, String kind, String name, String body) {
		String file = Desk.cleanName(name);
		if (file == null) return "Give the file a name.";
		if (!Desk.fits(kind, body)) return body != null && body.length() > Wire.BODY ? "That is too long to save." : "That cannot be saved.";
		Desk.File old = d.files.get(Desk.key(file));
		if (old == null && d.files.size() >= Wire.FILES) return "The drive is full (" + Wire.FILES + " files). Delete something first.";
		if (old != null && !old.kind().equals(kind)) return "Another kind of file has that name.";
		Desk.File f = new Desk.File(kind, old == null ? file : old.name(), body);
		d.files.put(Desk.key(file), f);
		keep(id, d);
		if (sitting(id)) out.send(id, Wire.join(Wire.FILE, f.kind(), f.name(), f.body()));
		return null;
	}

	private boolean delete(UUID id, Desk d, String name) {
		Desk.File f = d.files.remove(Desk.key(name));
		if (f == null) return false;
		if (d.pins.remove(Desk.key(name)) && sitting(id)) out.send(id, widLine(d));
		keep(id, d);
		if (sitting(id)) out.send(id, Wire.join(Wire.GONE, f.name()));
		return true;
	}

	// ------------------------------------------------------------------ Dyna Cloud

	private String cloudLine(UUID id, Desk d) {
		String state = cloud == null ? "none" : !cloud.account(id) ? "new" : d.cloud ? "on" : "off";
		return Wire.join(Wire.CLOUD, state);
	}

	private void cloud(UUID id, Desk d, String what, String pass) {
		if ("out".equals(what)) {
			if (d.cloud) {
				d.cloud = false;
				keep(id, d);
			}
			out.send(id, cloudLine(id, d));
			say(id, true, "Signed out of Dyna Cloud.");
			return;
		}
		if (!"in".equals(what)) {
			out.send(id, cloudLine(id, d));
			return;
		}
		if (cloud == null) {
			say(id, false, "Dyna Cloud comes with the Pocket Phone mod. This server does not have it.");
			return;
		}
		if (!cloud.account(id)) {
			say(id, false, "You have no Dyna Cloud account yet. Make one on your phone.");
			return;
		}
		String problem = pass.isEmpty() ? "Type your Dyna Cloud password." : pass.length() > 64 ? "That is not the password." : cloud.check(id, pass);
		if (problem != null) {
			say(id, false, problem);
			return;
		}
		d.cloud = true;
		keep(id, d);
		out.send(id, cloudLine(id, d));
		say(id, true, "Signed in. Your files are on your phone, too.");
	}

	/** Whether that player's files are shared with their phone: they signed in on a laptop, and the cloud is there. */
	public boolean driveOn(UUID id) {
		return cloud != null && cloud.account(id) && desk(id).cloud;
	}

	/** The files the phone of that player may see; none when they are not signed in on a laptop. */
	public List<Desk.File> driveFiles(UUID id) {
		return driveOn(id) ? new ArrayList<>(desk(id).files.values()) : List.of();
	}

	/** The phone saves a file. Null when it is kept, else why not. */
	public String driveSave(UUID id, String kind, String name, String body) {
		if (!driveOn(id)) return "Sign in to Dyna Cloud on a laptop first.";
		return save(id, desk(id), kind, name, body == null ? "" : body);
	}

	public boolean driveDelete(UUID id, String name) {
		return driveOn(id) && delete(id, desk(id), name == null ? "" : name);
	}

	// ------------------------------------------------------------------ routers

	private void keepRouters() {
		boardDirty = false;
		write(dir.resolve("routers.txt"), routers.toText());
	}

	/** Writes what was only kept in mind (the boards). For the server's end. */
	public void flush() {
		if (boardDirty) keepRouters();
	}

	/** A router was put down by that player. */
	public void routerPlaced(Place place, UUID owner, String ownerName) {
		routerRemoved(place);
		routers.put(place, owner, ownerName);
		keepRouters();
	}

	/** The router there is gone: every laptop on it is off the network. */
	public void routerRemoved(Place place) {
		Routers.Router r = routers.remove(place);
		if (r == null) return;
		for (UUID id : new ArrayList<>(r.online.keySet())) {
			linked.remove(id);
			out.send(id, Wire.LINK);
			say(id, false, "The router \"" + r.name + "\" is gone.");
		}
		r.online.clear();
		keepRouters();
	}

	/** What somebody who right clicks the router is told. */
	public String routerSays(Place place, UUID who) {
		Routers.Router r = routers.at(place);
		if (r == null) return null;
		String head = "Router \"" + r.name + "\" of " + r.ownerName + ": " + (r.locked() ? "password" : "open") + ", " + r.online.size() + " on it, reaches " + Routers.RANGE + " blocks. ";
		return head + (who.equals(r.owner) ? "Name it and set its password in the Network app of a laptop near it." : "Join it in the Network app of a laptop near it.");
	}

	private String linkLine(Routers.Router r, UUID to) {
		return Wire.join(Wire.LINK, r.key(), r.name, r.ownerName, to.equals(r.owner) ? "1" : "0", r.locked() ? "1" : "0", String.join(",", r.online.values()));
	}

	private void tellLink(Routers.Router r) {
		for (UUID id : r.online.keySet()) out.send(id, linkLine(r, id));
	}

	private void tellArena(Routers.Router r, boolean board) {
		for (UUID id : r.online.keySet()) {
			if (board || r.arena.boardMoves()) out.send(id, Wire.join(Wire.GRID, r.arena.grid()));
			out.send(id, r.arena.line());
		}
	}

	private void link(UUID id, String name, Routers.Router r) {
		unlink(id, null);
		r.online.put(id, name);
		linked.put(id, r);
		Desk d = desk(id);
		if (!r.key().equals(d.net)) {
			d.net = r.key();
			keep(id, d);
		}
		tellLink(r);
		out.send(id, Wire.join(Wire.GRID, r.arena.grid()));
		out.send(id, r.arena.line());
		out.send(id, Wire.join(Wire.BOARD, r.board()));
		for (String[] line : r.chat) out.send(id, Wire.join(Wire.CHAT, line[0], line[1]));
		out.send(id, gearLine(r));
		out.send(id, tuneLine(r));
	}

	/** Takes the player's laptop off its router; with words, they are told why. */
	private void unlink(UUID id, String why) {
		Routers.Router r = linked.remove(id);
		if (r == null) return;
		r.online.remove(id);
		if (r.arena.stand(id)) tellArena(r, false);
		tellLink(r);
		if (sitting(id)) {
			out.send(id, Wire.LINK);
			if (why != null) say(id, false, why);
		}
	}

	private void nets(UUID id) {
		Place place = places.get(id);
		List<String> p = new ArrayList<>();
		p.add(Wire.NETS);
		for (Routers.Router r : routers.near(place)) {
			p.add(r.key());
			p.add(r.name);
			p.add(r.ownerName);
			p.add(r.locked() ? "1" : "0");
			p.add("" + r.online.size());
			p.add(id.equals(r.owner) ? "1" : "0");
			p.add("" + Routers.bars(r, place));
		}
		out.send(id, Wire.join(p.toArray(new String[0])));
	}

	/** The router of that key, if the player's laptop is near enough to it; else they are told. */
	private Routers.Router reach(UUID id, String key) {
		Routers.Router r = routers.byKey(key);
		Place place = places.get(id);
		if (r == null || place == null || r.place.distance(place) > Routers.RANGE) {
			say(id, false, "That network is out of reach.");
			nets(id);
			return null;
		}
		return r;
	}

	private void network(UUID id, String name, Desk d, String[] p) {
		switch (p[0]) {
			case Wire.NET -> nets(id);
			case Wire.JOIN -> {
				Routers.Router r = reach(id, Wire.at(p, 1));
				if (r == null) return;
				int before = r.admitted.size();
				String problem = routers.admit(r, id, Wire.at(p, 2), clock.getAsLong());
				if (problem != null) {
					say(id, false, problem);
					return;
				}
				if (r.admitted.size() != before) keepRouters();
				link(id, name, r);
				nets(id);
				say(id, true, "On \"" + r.name + "\".");
			}
			case Wire.LEAVE -> {
				if (linked.containsKey(id)) {
					unlink(id, null);
					d.net = "";
					keep(id, d);
					nets(id);
				}
			}
			case Wire.RNAME, Wire.RPASS, Wire.KICK -> {
				Routers.Router r = reach(id, Wire.at(p, 1));
				if (r == null) return;
				if (!id.equals(r.owner)) {
					say(id, false, "Only " + r.ownerName + ", whose router it is, can do that.");
					return;
				}
				if (Wire.RNAME.equals(p[0])) {
					String to = Desk.cleanName(Wire.at(p, 2));
					if (to == null) {
						say(id, false, "Give the network a name.");
						return;
					}
					r.name = to;
					say(id, true, "The network is called \"" + to + "\" now.");
				} else if (Wire.RPASS.equals(p[0])) {
					String pass = Wire.at(p, 2);
					if (pass.length() > Wire.PASS) {
						say(id, false, "The password can have " + Wire.PASS + " characters at most.");
						return;
					}
					if (!pass.isEmpty() && pass.length() < 4) {
						say(id, false, "A password needs 4 characters at least.");
						return;
					}
					routers.password(r, pass);
					// Whoever is on it and is not the owner has to join again, with the new password.
					for (UUID other : new ArrayList<>(r.online.keySet())) if (!other.equals(r.owner) && r.locked()) unlink(other, "The password of \"" + r.name + "\" changed.");
					say(id, true, pass.isEmpty() ? "The network is open to everybody now." : "The password is set.");
				} else {
					UUID other = ids.get(Wire.at(p, 2).toLowerCase(Locale.ROOT));
					if (other == null || other.equals(r.owner) || !(r.online.containsKey(other) || r.admitted.contains(other))) return;
					r.admitted.remove(other);
					if (r.online.containsKey(other)) unlink(other, r.ownerName + " took you off \"" + r.name + "\".");
					say(id, true, names.getOrDefault(other, "They") + " is off the network.");
				}
				keepRouters();
				tellLink(r);
				nets(id);
			}
			default -> online(id, name, p);
		}
	}

	/** What only a laptop on a router can ask. */
	private void online(UUID id, String name, String[] p) {
		Routers.Router r = linked.get(id);
		if (Wire.WEB.equals(p[0])) {
			String address = Web.address(Wire.at(p, 1));
			String[] page = r == null ? new String[] {"No network", "# You are offline\nThe browser needs a router. Find one in the Network app; if there is none, craft a router and put it down near this laptop."}
					: Web.page(address, name, r.name, out.world(id), clock.getAsLong(), news.posts());
			// The phone's photos are for a desk that is signed in to Dyna Cloud, as its files are for the phone.
			if (page[1].equals(Web.PHOTOS_PAGE) && !driveOn(id)) page = Web.noPhotos(cloud != null);
			out.send(id, Wire.join(Wire.PAGE, address, page[0], page[1]));
			return;
		}
		if (r == null) {
			switch (p[0]) {
				case Wire.SEAT, Wire.GO, Wire.BOT, Wire.GAME, Wire.CHAT, Wire.DOT, Wire.WIPE -> say(id, false, "This laptop is on no network. Open the Network app.");
				default -> {
				}
			}
			return;
		}
		switch (p[0]) {
			case Wire.SEAT -> {
				String problem = r.arena.sit(id, name);
				if (problem != null) say(id, false, problem);
				else tellArena(r, false);
			}
			case Wire.STAND -> {
				if (r.arena.stand(id)) tellArena(r, false);
			}
			case Wire.BOT -> {
				if (r.arena.seatOf(id) < 0) {
					say(id, false, "Take a seat first.");
					return;
				}
				String problem = "-".equals(Wire.at(p, 1)) ? (r.arena.removeBot() ? null : "There is no bot to send away.") : r.arena.addBot();
				if (problem != null) say(id, false, problem);
				else tellArena(r, false);
			}
			case Wire.GO -> {
				String problem = r.arena.seatOf(id) < 0 ? "Take a seat first." : r.arena.start();
				if (problem != null) say(id, false, problem);
				else tellArena(r, true);
			}
			case Wire.GAME -> {
				String problem = r.arena.seatOf(id) < 0 ? "Take a seat first." : r.arena.pick(Wire.at(p, 1));
				if (problem != null) say(id, false, problem);
				else tellArena(r, true);
			}
			case Wire.TURN -> r.arena.turn(id, Wire.number(Wire.at(p, 1), -2));
			case Wire.CHAT -> {
				String text = Wire.at(p, 1).replace('\n', ' ').trim();
				if (text.isEmpty()) return;
				if (text.length() > Wire.SAY_CHARS) text = text.substring(0, Wire.SAY_CHARS);
				long now = clock.getAsLong();
				Long last = spoke.get(id);
				if (last != null && now - last < 300 && now >= last) return;
				spoke.put(id, now);
				routers.said(r, name, text);
				for (UUID to : r.online.keySet()) out.send(to, Wire.join(Wire.CHAT, name, text));
			}
			case Wire.DOT -> {
				int x = Wire.number(Wire.at(p, 1), -1), y = Wire.number(Wire.at(p, 2), -1);
				String c = Wire.at(p, 3);
				if (x < 0 || y < 0 || x >= Wire.BOARD_SIDE || y >= Wire.BOARD_SIDE || c.length() != 1 || Character.digit(c.charAt(0), 16) < 0) return;
				if (r.board[y * Wire.BOARD_SIDE + x] == c.charAt(0)) return;
				r.board[y * Wire.BOARD_SIDE + x] = c.charAt(0);
				boardDirty = true;
				for (UUID to : r.online.keySet()) out.send(to, Wire.join(Wire.DOT, "" + x, "" + y, c));
			}
			case Wire.WIPE -> {
				if (!id.equals(r.owner)) {
					say(id, false, "Only " + r.ownerName + ", whose router it is, can wipe the board.");
					return;
				}
				java.util.Arrays.fill(r.board, 'f');
				keepRouters();
				for (UUID to : r.online.keySet()) out.send(to, Wire.join(Wire.BOARD, r.board()));
			}
			default -> {
			}
		}
	}

	/** One tick of the server: the games of the routers go a step on. */
	public void tick() {
		for (Routers.Router r : routers.all()) {
			if (r.tune >= 0 && --r.tuneWait <= 0) {
				Tunes.Tune t = Tunes.ALL.get(r.tune);
				if (r.tuneAt >= t.notes().length) {
					r.tune = -1;
					tellTune(r);
				} else {
					int note = t.notes()[r.tuneAt];
					if (note >= 0) for (Place at : sounders(r)) out.note(at, note);
					r.tuneWait = t.lengths()[r.tuneAt] * t.tempo();
					r.tuneAt++;
				}
			}
			if (r.online.isEmpty() && Arena.LOBBY.equals(r.arena.state())) continue;
			if (r.arena.tick()) tellArena(r, false);
		}
		if (++ticks % 200 == 0) flush();
		if (ticks % 10 == 0 && !glows.isEmpty()) {
			for (Place at : glows.keySet()) out.glow(at);
			glows.replaceAll((k, v) -> v - 10);
			glows.values().removeIf(v -> v <= 0);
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

	// ------------------------------------------------------------------ the lock of a desk

	private void unlock(UUID id, String name, String pass) {
		Desk d = desk(id);
		long now = clock.getAsLong();
		Long wait = lockWait.get(id);
		if (wait != null && now < wait && now >= wait - Routers.WAIT_MS) {
			say(id, false, "Too many wrong passwords. Wait " + ((wait - now) / 1000 + 1) + " seconds.");
			return;
		}
		if (!d.locked() || Routers.right(d.lockSalt, d.lockHash, pass)) {
			lockTries.remove(id);
			lockWait.remove(id);
			enter(id, name, d);
			return;
		}
		int n = lockTries.merge(id, 1, Integer::sum);
		if (n >= Routers.TRIES) {
			lockTries.remove(id);
			lockWait.put(id, now + Routers.WAIT_MS);
			say(id, false, "Too many wrong passwords. Wait " + Routers.WAIT_MS / 1000 + " seconds.");
		} else {
			say(id, false, "That is not the password. " + (Routers.TRIES - n) + (Routers.TRIES - n == 1 ? " try" : " tries") + " left.");
		}
	}

	private void lock(UUID id, Desk d, String what, String arg) {
		if ("set".equals(what)) {
			if (arg.isEmpty()) {
				d.lockSalt = d.lockHash = "";
				keep(id, d);
				out.send(id, Wire.join(Wire.LOCK, "0"));
				say(id, true, "This desk has no password now.");
			} else if (arg.length() < 4) {
				say(id, false, "A password needs 4 characters at least.");
			} else if (arg.length() > Wire.PASS) {
				say(id, false, "The password can have " + Wire.PASS + " characters at most.");
			} else {
				String[] made = routers.lock(arg);
				d.lockSalt = made[0];
				d.lockHash = made[1];
				keep(id, d);
				out.send(id, Wire.join(Wire.LOCK, "1"));
				say(id, true, "This desk asks for its password from now on.");
			}
		} else if ("reset".equals(what)) {
			if (!out.admin(id)) {
				say(id, false, "Only an operator of the server can do that.");
				return;
			}
			UUID other = ids.get(arg.trim().toLowerCase(Locale.ROOT));
			if (other == null) {
				say(id, false, "Nobody called \"" + arg.trim() + "\" has been on this server.");
				return;
			}
			Desk theirs = desk(other);
			theirs.lockSalt = theirs.lockHash = "";
			keep(other, theirs);
			lockTries.remove(other);
			lockWait.remove(other);
			if (other.equals(id)) out.send(id, Wire.join(Wire.LOCK, "0"));
			say(id, true, names.getOrDefault(other, "Their") + "'s desk has no password now.");
		}
	}

	/** An operator takes the password off a desk without a laptop: for the owner of a world who forgot their own. */
	public boolean unlockDesk(String player) {
		UUID other = player == null ? null : ids.get(player.trim().toLowerCase(Locale.ROOT));
		if (other == null) return false;
		Desk theirs = desk(other);
		theirs.lockSalt = theirs.lockHash = "";
		keep(other, theirs);
		lockTries.remove(other);
		lockWait.remove(other);
		return true;
	}

	// ------------------------------------------------------------------ the newer things a screen asks

	private String widLine(Desk d) {
		return Wire.join(Wire.WID, "" + d.widgets, String.join("/", d.pins));
	}

	/** True when the line was one of these. */
	private boolean more(UUID id, String name, Desk d, String[] p) {
		switch (p[0]) {
			case Wire.PING -> out.send(id, Wire.join(Wire.PING, Wire.at(p, 1)));
			case Wire.LOCK -> lock(id, d, Wire.at(p, 1), Wire.at(p, 2));
			case Wire.WID -> {
				d.widgets = Wire.number(Wire.at(p, 1), d.widgets) & Desk.WIDGETS;
				keep(id, d);
				out.send(id, widLine(d));
			}
			case Wire.PIN -> {
				String key = Desk.key(Wire.at(p, 1));
				d.pins.removeIf(k -> !d.files.containsKey(k));
				Desk.File f = d.files.get(key);
				if (!"1".equals(Wire.at(p, 2))) d.pins.remove(key);
				else if (f == null || !Desk.NOTE.equals(f.kind())) say(id, false, "Save the note first: a saved note can be pinned.");
				else if (d.pins.size() >= Wire.PINS && !d.pins.contains(key)) say(id, false, "Three notes can be pinned. Take one off first.");
				else {
					d.pins.add(key);
					d.widgets |= Desk.STICKIES;
					say(id, true, "\"" + f.name() + "\" is pinned to the desktop.");
				}
				keep(id, d);
				out.send(id, widLine(d));
			}
			case Wire.USB -> usb(id, d, Wire.at(p, 1), Wire.at(p, 2));
			case Wire.SKY -> {
				long[] sky = out.sky(id);
				out.send(id, sky == null || sky.length < 5 ? Wire.SKY : Wire.join(Wire.SKY, "" + sky[0], "" + sky[1], "" + sky[2], "" + sky[3], "" + sky[4]));
			}
			case Wire.BANK -> bank(id, name, d, p);
			case Wire.NEWS -> news(id, name, p);
			case Wire.GEAR -> {
				Routers.Router r = linked.get(id);
				out.send(id, r == null ? Wire.GEAR : gearLine(r));
			}
			case Wire.SW, Wire.GNAME -> device(id, p);
			case Wire.PRINT -> print(id, d, Wire.at(p, 1));
			case Wire.TUNE -> tune(id, name, Wire.at(p, 1), Wire.at(p, 2));
			case Wire.STOCK -> stock(id, Wire.at(p, 1));
			case Wire.GLOW -> {
				Routers.Router r = linked.get(id);
				Place at = Place.parse(Wire.at(p, 1));
				if (r == null || at == null || at.distance(r.place) > Routers.RANGE + 2) return true;
				glows.put(at, 200);
				out.glow(at);
				say(id, true, "It glitters at " + at.x() + ", " + at.y() + ", " + at.z() + " for ten seconds.");
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ the USB drive

	private String usbLine(UUID id) {
		List<String> lines = out.usb(id);
		List<String> p = new ArrayList<>(List.of(Wire.USB, lines == null ? "0" : "1"));
		for (Desk.File f : Desk.files(lines)) {
			p.add(f.kind());
			p.add(f.name());
			p.add("" + f.body().length());
		}
		return Wire.join(p.toArray(new String[0]));
	}

	private void usb(UUID id, Desk d, String what, String name) {
		List<String> lines = what.isEmpty() ? null : out.usb(id);
		if (!what.isEmpty() && lines == null) say(id, false, "Hold a USB drive in your hand.");
		if (lines != null) {
			List<Desk.File> on = Desk.files(lines);
			int at = -1;
			for (int i = 0; i < on.size(); i++) if (Desk.key(on.get(i).name()).equals(Desk.key(name))) at = i;
			switch (what) {
				case "out" -> {
					Desk.File f = d.files.get(Desk.key(name));
					if (f == null) return;
					if (at < 0 && on.size() >= Wire.USB_FILES) {
						say(id, false, "The drive is full (" + Wire.USB_FILES + " files).");
					} else {
						if (at >= 0) on.set(at, f);
						else on.add(f);
						if (out.usb(id, Desk.lines(on))) say(id, true, "Copied \"" + f.name() + "\" to the drive.");
						else say(id, false, "The drive could not be written.");
					}
				}
				case "in" -> {
					if (at < 0) return;
					Desk.File f = on.get(at);
					String problem = save(id, d, f.kind(), f.name(), f.body());
					say(id, problem == null, problem == null ? "Copied \"" + f.name() + "\" from the drive." : problem);
				}
				case "del" -> {
					if (at < 0) return;
					String gone = on.remove(at).name();
					if (out.usb(id, Desk.lines(on))) say(id, true, "\"" + gone + "\" is off the drive.");
				}
				default -> {
				}
			}
		}
		out.send(id, usbLine(id));
	}

	// ------------------------------------------------------------------ the bank

	/** Whether the bank is open to that player: always without the Pocket Phone, with it after the Dyna Cloud sign-in. */
	public boolean bankOpen(UUID id) {
		return bankLet(id);
	}

	private boolean bankLet(UUID id) {
		return cloud == null || (cloud.account(id) && desk(id).cloud);
	}

	private String bankLine(UUID id) {
		if (!bankLet(id)) return Wire.join(Wire.BANK, "cloud");
		Bank.Account a = bank.of(id);
		List<String> p = new ArrayList<>(List.of(Wire.BANK, "ok", "" + a.diamonds, "" + a.emeralds, "" + out.carried(id, Bank.DIAMOND), "" + out.carried(id, Bank.EMERALD)));
		for (int i = a.receipts.size() - 1; i >= 0 && i >= a.receipts.size() - 12; i--) {
			p.add(a.receipts.get(i)[0]);
			p.add(a.receipts.get(i)[1]);
		}
		return Wire.join(p.toArray(new String[0]));
	}

	public Bank bank() {
		return bank;
	}

	private void keepBank() {
		write(dir.resolve("bank.txt"), bank.toText());
	}

	private void bank(UUID id, String name, Desk d, String[] p) {
		String what = Wire.at(p, 1);
		if (!bankLet(id)) {
			// With the Pocket Phone on the server the bank is an account of Dyna Cloud: it opens to whoever signed in.
			if (!what.isEmpty()) say(id, false, "Sign in to Dyna Cloud first, in the Cloud app.");
			out.send(id, bankLine(id));
			return;
		}
		if (!what.isEmpty()) {
			boolean pay = what.equals("pay");
			String item = Wire.at(p, pay ? 3 : 2);
			int n = Wire.number(Wire.at(p, pay ? 4 : 3), 0);
			Bank.Account a = bank.of(id);
			long now = clock.getAsLong();
			if (!Bank.item(item) || n <= 0) {
				say(id, false, "Say how many: a whole number above nothing.");
			} else if (what.equals("put")) {
				int have = out.carried(id, item);
				if (have < n) say(id, false, have == 0 ? "You carry no " + item + "s." : "You carry only " + Bank.count(have, item) + ".");
				else if (a.of(item) + n > Bank.MOST) say(id, false, "The account cannot hold more than " + Bank.MOST + ".");
				else if (!out.take(id, item, n)) say(id, false, "They could not be taken from you.");
				else {
					bank.paidIn(id, item, n, now);
					keepBank();
					say(id, true, "Paid in " + Bank.count(n, item) + ".");
				}
			} else if (what.equals("take")) {
				if (a.of(item) < n) say(id, false, "The account holds only " + Bank.count(a.of(item), item) + ".");
				else {
					bank.takenOut(id, item, n, now);
					keepBank();
					out.give(id, item, n);
					say(id, true, "Took out " + Bank.count(n, item) + ".");
				}
			} else if (pay) {
				String to = Wire.at(p, 2).trim();
				UUID other = ids.get(to.toLowerCase(Locale.ROOT));
				if (other == null) say(id, false, to.isEmpty() ? "Say who it is for." : "Nobody called \"" + to + "\" has been on this server.");
				else if (other.equals(id)) say(id, false, "That is your own account.");
				else if (a.of(item) < n) say(id, false, "The account holds only " + Bank.count(a.of(item), item) + ".");
				else if (bank.of(other).of(item) + n > Bank.MOST) say(id, false, "Their account is full.");
				else {
					String theirName = names.getOrDefault(other, to);
					bank.sent(id, name, other, theirName, item, n, now);
					keepBank();
					say(id, true, "Sent " + Bank.count(n, item) + " to " + theirName + ".");
					if (sitting(other) && !atLock(other)) {
						out.send(other, bankLine(other));
						say(other, true, name + " sent you " + Bank.count(n, item) + ".");
					} else {
						out.tell(other, name + " sent you " + Bank.count(n, item) + ". They are in the Bank app of a laptop.");
					}
				}
			}
		}
		out.send(id, bankLine(id));
	}

	// ------------------------------------------------------------------ the news

	public News news() {
		return news;
	}

	private String newsLine(UUID id) {
		List<String> p = new ArrayList<>(List.of(Wire.NEWS, out.admin(id) ? "1" : "0"));
		for (int i = news.posts().size() - 1; i >= 0; i--) {
			News.Post post = news.posts().get(i);
			p.addAll(List.of("" + post.id(), post.title(), post.body(), post.author(), "" + post.time()));
		}
		return Wire.join(p.toArray(new String[0]));
	}

	private void tellNews() {
		write(dir.resolve("news.txt"), news.toText());
		for (UUID to : new ArrayList<>(sitting.keySet())) if (!atLock(to)) out.send(to, newsLine(to));
	}

	/** The newest headline each player was told in the chat: nobody is told the same one twice. */
	private final Map<UUID, Integer> newsRead = new HashMap<>();
	/** News older than this is not brought up when somebody joins. */
	public static final long NEWS_FRESH_MS = 7L * 24 * 60 * 60 * 1000;
	private static final int NEWS_CHAT = 200;

	private void keepNewsRead() {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<UUID, Integer> e : newsRead.entrySet()) b.append(Wire.join(e.getKey().toString(), "" + e.getValue())).append('\n');
		write(dir.resolve("news-read.txt"), b.toString());
	}

	private static String chatLine(News.Post post) {
		String line = "[News] " + post.title() + (post.body().isEmpty() ? "" : ": " + post.body().replace('\n', ' '));
		return line.length() > NEWS_CHAT ? line.substring(0, NEWS_CHAT - 2) + ".." : line;
	}

	/**
	 * Publishes a headline, from the News app or with the command "/laptop news": it is kept, every
	 * laptop that is open shows it, and everybody who is on the server reads it in the chat, at a
	 * laptop or not. Who is away reads it when they next join. Null when it is published, else why not.
	 */
	public String publish(String author, String title, String body) {
		title = title == null ? "" : title.replace('\n', ' ').trim();
		body = body == null ? "" : body.trim();
		if (title.isEmpty()) return "Give the news a headline.";
		if (body.length() > News.BODY) return "That is too long: " + News.BODY + " letters at most.";
		if (title.length() > News.TITLE) title = title.substring(0, News.TITLE);
		News.Post post = news.add(title, body, author == null || author.isEmpty() ? "Server" : author, clock.getAsLong());
		tellNews();
		String line = chatLine(post);
		for (UUID to : out.online()) {
			out.tell(to, line);
			newsRead.put(to, post.id());
		}
		keepNewsRead();
		return null;
	}

	/**
	 * A player has joined the server. If news was published while they were away, the newest
	 * headline is put into their chat, once, with how many more there are to read on a laptop.
	 */
	public void joined(UUID id, String name) {
		seen(id, name);
		if (id == null || news.posts().isEmpty()) return;
		int read = newsRead.getOrDefault(id, 0), missed = 0;
		long now = clock.getAsLong();
		News.Post newest = null;
		for (News.Post post : news.posts()) {
			if (post.id() <= read || now - post.time() > NEWS_FRESH_MS) continue;
			missed++;
			newest = post;
		}
		if (newest == null) return;
		out.tell(id, chatLine(newest));
		if (missed > 1) out.tell(id, "[News] " + (missed - 1) + " more since you were last here: open News on a laptop, or servertrends.com in its browser.");
		newsRead.put(id, newest.id());
		keepNewsRead();
	}

	private void news(UUID id, String name, String[] p) {
		String what = Wire.at(p, 1);
		if (what.equals("post") || what.equals("del")) {
			if (!out.admin(id)) {
				say(id, false, "Only the operators of this server publish here.");
			} else if (what.equals("del")) {
				if (news.remove(Wire.number(Wire.at(p, 2), -1))) tellNews();
				return;
			} else {
				String why = publish(name, Wire.at(p, 2), Wire.at(p, 3));
				if (why != null) say(id, false, why);
				else {
					String title = news.posts().get(news.posts().size() - 1).title();
					for (UUID to : new ArrayList<>(sitting.keySet())) if (!to.equals(id) && !atLock(to)) say(to, true, "News: " + title);
					say(id, true, "Published.");
					return;
				}
			}
		}
		out.send(id, newsLine(id));
	}

	// ------------------------------------------------------------------ the things around a router

	public Gear gear() {
		return gear;
	}

	private void keepGear() {
		write(dir.resolve("gear.txt"), gear.toText());
	}

	private String gearLine(Routers.Router r) {
		List<String> p = new ArrayList<>(List.of(Wire.GEAR));
		List<Gear.Device> near = gear.near(r.place, Routers.RANGE, null);
		for (int i = 0; i < near.size() && i < 40; i++) {
			Gear.Device g = near.get(i);
			p.addAll(List.of(g.key(), g.kind, g.name, g.on ? "1" : "0", g.ownerName, g.place.x() + " " + g.place.y() + " " + g.place.z()));
		}
		return Wire.join(p.toArray(new String[0]));
	}

	/** Every laptop on a router that reaches that place is told what stands around its router now. */
	private void tellGearNear(Place place) {
		for (Routers.Router r : routers.near(place)) {
			for (UUID id : r.online.keySet()) {
				out.send(id, gearLine(r));
				out.send(id, tuneLine(r));
			}
		}
	}

	/** A printer, a switch, a speaker or a monitor was put down by that player. */
	public void gearPlaced(Place place, String kind, UUID owner, String ownerName) {
		gear.remove(place);
		gear.put(place, kind, owner, ownerName);
		keepGear();
		tellGearNear(place);
	}

	public void gearRemoved(Place place) {
		if (gear.remove(place) == null) return;
		glows.remove(place);
		keepGear();
		tellGearNear(place);
	}

	/** What somebody who right clicks such a thing is told. */
	public String gearSays(Place place) {
		Gear.Device g = gear.at(place);
		if (g == null) return null;
		List<Routers.Router> on = routers.near(place);
		String head = g.name + " of " + g.ownerName + ". ";
		if (Gear.MONITOR.equals(g.kind)) return head + "A laptop within two blocks of it has a larger screen.";
		String net = on.isEmpty() ? "No router reaches it: put one within " + Routers.RANGE + " blocks. " : "On the network \"" + on.get(0).name + "\". ";
		return head + net + switch (g.kind) {
			case Gear.PRINTER -> "Print from Files, Notes or Paint. A print costs a sheet of paper.";
			case Gear.SWITCH -> "It is " + (g.on ? "on" : "off") + ". Turn it in the Smart Home app, or with \"switch\" in the Terminal.";
			default -> "It plays what Dynafy plays.";
		};
	}

	private void device(UUID id, String[] p) {
		Routers.Router r = linked.get(id);
		if (r == null) {
			say(id, false, "This laptop is on no network. Open the Network app.");
			return;
		}
		Gear.Device g = gear.byKey(Wire.at(p, 1));
		if (g == null || g.place.distance(r.place) > Routers.RANGE) {
			say(id, false, "That is out of the router's reach.");
			out.send(id, gearLine(r));
			return;
		}
		if (Wire.SW.equals(p[0])) {
			if (!Gear.SWITCH.equals(g.kind)) return;
			g.on = "1".equals(Wire.at(p, 2));
			out.power(g.place, g.on);
		} else {
			if (!id.equals(g.owner) && !id.equals(r.owner)) {
				say(id, false, "Only " + g.ownerName + ", who put it there, names it.");
				return;
			}
			String to = Desk.cleanName(Wire.at(p, 2));
			if (to == null) {
				say(id, false, "Give it a name.");
				return;
			}
			g.name = to;
		}
		keepGear();
		tellGearNear(g.place);
	}

	private void print(UUID id, Desk d, String name) {
		Desk.File f = d.files.get(Desk.key(name));
		if (f == null) {
			say(id, false, "Save it first: the printer prints files.");
			return;
		}
		Routers.Router r = linked.get(id);
		if (r == null) {
			say(id, false, "A printer is reached through a router. This laptop is on no network.");
			return;
		}
		List<Gear.Device> printers = gear.near(r.place, Routers.RANGE, Gear.PRINTER);
		if (printers.isEmpty()) {
			say(id, false, "No printer within " + Routers.RANGE + " blocks of the router \"" + r.name + "\".");
			return;
		}
		Place here = places.get(id);
		Gear.Device best = printers.get(0);
		for (Gear.Device g : printers) if (here != null && g.place.distance(here) < best.place.distance(here)) best = g;
		String problem;
		if (Desk.NOTE.equals(f.kind())) {
			List<String> pages = Print.pages(f.body());
			problem = pages.isEmpty() ? "There is nothing written in \"" + f.name() + "\"." : out.printBook(id, best.place, f.name(), pages);
		} else {
			byte[] colours = Print.map(f.body());
			problem = colours == null ? "That cannot be printed." : out.printMap(id, best.place, f.name(), colours);
		}
		say(id, problem == null, problem == null ? "Printed \"" + f.name() + "\" on " + best.name + "." : problem);
	}

	// ------------------------------------------------------------------ Dynafy

	private String tuneLine(Routers.Router r) {
		return Wire.join(Wire.TUNE, "" + r.tune, r.tuneBy, "" + gear.near(r.place, Routers.RANGE, Gear.SPEAKER).size());
	}

	private void tellTune(Routers.Router r) {
		for (UUID id : r.online.keySet()) out.send(id, tuneLine(r));
	}

	/** Where a router's music sounds: at its speakers; with none, at the laptops that are on it. */
	private List<Place> sounders(Routers.Router r) {
		List<Place> out = new ArrayList<>();
		for (Gear.Device g : gear.near(r.place, Routers.RANGE, Gear.SPEAKER)) out.add(g.place);
		if (out.isEmpty()) for (UUID id : r.online.keySet()) if (places.get(id) != null) out.add(places.get(id));
		return out;
	}

	private void tune(UUID id, String name, String what, String which) {
		Routers.Router r = linked.get(id);
		if (r == null) {
			say(id, false, "Dynafy plays over a router. This laptop is on no network.");
			return;
		}
		if ("play".equals(what)) {
			int i = Wire.number(which, -1);
			if (i < 0 || i >= Tunes.ALL.size()) return;
			r.tune = i;
			r.tuneAt = 0;
			r.tuneWait = 0;
			r.tuneBy = name;
		} else if ("stop".equals(what)) {
			r.tune = -1;
		}
		tellTune(r);
	}

	// ------------------------------------------------------------------ the chests in reach

	private void stock(UUID id, String words) {
		Routers.Router r = linked.get(id);
		if (r == null) {
			say(id, false, "The chests are found through a router. This laptop is on no network.");
			return;
		}
		long now = clock.getAsLong();
		Long last = asked.get(id);
		if (last != null && now - last < 400 && now >= last) return;
		asked.put(id, now);
		String find = words.trim().toLowerCase(Locale.ROOT);
		if (find.length() > 40) find = find.substring(0, 40);
		List<Box> boxes = out.boxes(r.place, Routers.RANGE);
		List<Object[]> rows = new ArrayList<>();
		for (Box box : boxes) {
			int n = 0, most = 0;
			String best = "";
			for (Map.Entry<String, Integer> e : box.items().entrySet()) {
				if (!find.isEmpty() && !e.getKey().toLowerCase(Locale.ROOT).contains(find)) continue;
				n += e.getValue();
				if (e.getValue() > most) {
					most = e.getValue();
					best = e.getKey();
				}
			}
			if (n > 0 || find.isEmpty()) rows.add(new Object[] {box, n, best});
		}
		rows.sort((a, b) -> Integer.compare((Integer) b[1], (Integer) a[1]));
		List<String> p = new ArrayList<>(List.of(Wire.STOCK, find, "" + boxes.size(), "" + rows.size()));
		for (int i = 0; i < rows.size() && i < Wire.STOCK_ROWS; i++) {
			Box box = (Box) rows.get(i)[0];
			p.addAll(List.of(box.place().key(), box.kind(), "" + rows.get(i)[1], (String) rows.get(i)[2], box.place().x() + " " + box.place().y() + " " + box.place().z()));
		}
		out.send(id, Wire.join(p.toArray(new String[0])));
	}
}

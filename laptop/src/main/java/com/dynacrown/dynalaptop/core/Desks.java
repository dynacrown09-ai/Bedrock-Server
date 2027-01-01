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

		/** Closes the lid of the laptop that player sits at. */
		void lid(UUID player);

		void warn(String text);

		/** What the server knows of its world just now, a thing a line, for the page world.dyna. */
		default List<String> world(UUID reader) {
			return List.of();
		}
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
		sitting.put(id, true);
		out.send(id, Wire.join(Wire.OPEN, name, "" + d.wallpaper, "" + d.accent, String.join(",", d.installed)));
		for (Desk.File f : d.files.values()) out.send(id, Wire.join(Wire.FILE, f.kind(), f.name(), f.body()));
		for (Desk.Mail m : d.mails) out.send(id, Desk.mailLine(m));
		if (place != null) places.put(id, place);
		else places.remove(id);
		// The router the desk was on last takes it again, if it is near and still knows the player.
		Routers.Router r = d.net.isEmpty() ? null : routers.byKey(d.net);
		if (r != null && place != null && r.place.distance(place) <= Routers.RANGE && routers.known(r, id)) link(id, name, r);
		else out.send(id, Wire.LINK);
		out.send(id, cloudLine(id, d));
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
			default -> network(id, name, d, p);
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
			if (board) out.send(id, Wire.join(Wire.GRID, r.arena.grid()));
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
					: Web.page(address, name, r.name, out.world(id), clock.getAsLong());
			out.send(id, Wire.join(Wire.PAGE, address, page[0], page[1]));
			return;
		}
		if (r == null) {
			switch (p[0]) {
				case Wire.SEAT, Wire.GO, Wire.BOT, Wire.CHAT, Wire.DOT, Wire.WIPE -> say(id, false, "This laptop is on no network. Open the Network app.");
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
			case Wire.TURN -> r.arena.turn(id, Wire.number(Wire.at(p, 1), -1));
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

	/** One tick of the server: the games of Trails go a step on. */
	public void tick() {
		for (Routers.Router r : routers.all()) {
			if (r.online.isEmpty() && Arena.LOBBY.equals(r.arena.state())) continue;
			if (r.arena.tick()) tellArena(r, false);
		}
		if (++ticks % 200 == 0) flush();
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

package com.dynacrown.dynalaptop.preview;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Cloud;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Place;
import com.dynacrown.dynalaptop.ui.Os;

/** A server without Minecraft: the real desks, and the real screens of as many players as are wanted. */
public final class Sim implements Desks.Out {
	public final Desks desks;
	public final Map<UUID, Os> screens = new HashMap<>();
	public final Map<UUID, String> names = new HashMap<>();
	public final List<String> told = new ArrayList<>(), lids = new ArrayList<>(), warned = new ArrayList<>(), sent = new ArrayList<>();
	public long time = 1_700_000_000_000L;

	/** What the server says of its world on the page world.dyna. */
	public List<String> world = List.of("Day 12, a quarter past two in the afternoon", "Clear sky", "On the server: Steve, You");
	/** Dyna Cloud as the Pocket Phone keeps it: the password of each player who has an account. */
	public final Map<String, String> accounts = new HashMap<>();
	public int wrongPasswords;

	// The world around the laptops, as far as they touch it.
	/** What the printers gave out: "book|who|title|pages|first page" and "map|who|title|colours on it". */
	public final List<String> printed = new ArrayList<>();
	/** The sheets of paper each player carries; who is not named here carries three. */
	public final Map<String, Integer> paper = new HashMap<>();
	public final Map<Place, Boolean> powered = new HashMap<>();
	/** The notes that sounded: "x y z:note". */
	public final List<String> notes = new ArrayList<>();
	public final List<Desks.Box> chests = new ArrayList<>();
	public final List<Place> glows = new ArrayList<>();
	/** The sky: time, weather, held clear, until the rain changes, until the thunder changes. Null: the server does not say. */
	public long[] sky = {8250, 0, 0, 9000, 30000};
	/** What each player carries: "Ann/diamond" to a number. */
	public final Map<String, Integer> pockets = new HashMap<>();
	public final java.util.Set<String> admins = new java.util.HashSet<>();
	/** The USB drive each player holds, by the player's name: none named, none held. Two players may hold the same list: the drive was handed over. */
	public final Map<String, List<String>> drives = new HashMap<>();

	public Sim(Path dir) {
		desks = new Desks(dir, this, () -> time);
	}

	/** Puts the Pocket Phone's cloud on this server. */
	public void cloud() {
		desks.cloud(new Cloud() {
			@Override
			public boolean account(UUID player) {
				return accounts.containsKey(names.get(player));
			}

			@Override
			public String check(UUID player, String password) {
				if (password.equals(accounts.get(names.get(player)))) return null;
				wrongPasswords++;
				return "That is not the password.";
			}
		});
	}

	public static Place at(int x, int z) {
		return new Place("overworld", x, 64, z);
	}

	/** That player puts a router down there. */
	public void router(String owner, Place place) {
		names.put(id(owner), owner);
		desks.seen(id(owner), owner);
		desks.routerPlaced(place, id(owner), owner);
	}

	/** The player sits down at a laptop that stands there. */
	public Os sit(String name, Place place) {
		UUID id = id(name);
		names.put(id, name);
		Os os = new Os(text -> desks.received(id, name, text));
		screens.put(id, os);
		desks.open(id, name, place);
		return os;
	}

	/** The server goes on that many ticks. */
	public void tick(int ticks) {
		for (int i = 0; i < ticks; i++) {
			time += 50;
			desks.tick();
		}
	}

	@Override
	public List<String> world(UUID reader) {
		return world;
	}

	/** That player puts a printer, a switch, a speaker or a monitor down there. */
	public void gear(String owner, String kind, Place place) {
		names.put(id(owner), owner);
		desks.seen(id(owner), owner);
		desks.gearPlaced(place, kind, id(owner), owner);
	}

	private String pay(UUID who) {
		int sheets = paper.getOrDefault(names.get(who), 3);
		if (sheets <= 0) return "A print costs a sheet of paper, and you carry none.";
		paper.put(names.get(who), sheets - 1);
		return null;
	}

	@Override
	public String printBook(UUID who, Place printer, String title, List<String> pages) {
		String problem = pay(who);
		if (problem == null) printed.add("book|" + names.get(who) + "|" + title + "|" + pages.size() + "|" + pages.get(0));
		return problem;
	}

	@Override
	public String printMap(UUID who, Place printer, String title, byte[] colours) {
		String problem = pay(who);
		java.util.Set<Byte> distinct = new java.util.TreeSet<>();
		for (byte b : colours) distinct.add(b);
		if (problem == null) printed.add("map|" + names.get(who) + "|" + title + "|" + colours.length + "|" + distinct.size());
		return problem;
	}

	@Override
	public void power(Place node, boolean on) {
		powered.put(node, on);
	}

	@Override
	public void note(Place at, int note) {
		notes.add(at.x() + " " + at.y() + " " + at.z() + ":" + note);
	}

	@Override
	public List<Desks.Box> boxes(Place centre, int range) {
		List<Desks.Box> out = new ArrayList<>();
		for (Desks.Box box : chests) if (box.place().distance(centre) <= range) out.add(box);
		return out;
	}

	@Override
	public void glow(Place box) {
		glows.add(box);
	}

	@Override
	public long[] sky(UUID reader) {
		return sky;
	}

	@Override
	public int carried(UUID who, String item) {
		return pockets.getOrDefault(names.get(who) + "/" + item, 0);
	}

	@Override
	public boolean take(UUID who, String item, int n) {
		if (carried(who, item) < n) return false;
		pockets.merge(names.get(who) + "/" + item, -n, Integer::sum);
		return true;
	}

	@Override
	public void give(UUID who, String item, int n) {
		pockets.merge(names.get(who) + "/" + item, n, Integer::sum);
	}

	@Override
	public boolean admin(UUID who) {
		return admins.contains(names.get(who));
	}

	@Override
	public List<String> usb(UUID who) {
		List<String> drive = drives.get(names.get(who));
		return drive == null ? null : new ArrayList<>(drive);
	}

	@Override
	public boolean usb(UUID who, List<String> lines) {
		List<String> drive = drives.get(names.get(who));
		if (drive == null) return false;
		drive.clear();
		drive.addAll(lines);
		return true;
	}

	public static UUID id(String name) {
		return UUID.nameUUIDFromBytes(("player:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	/** The player is on the server, but at no laptop. */
	public void join(String name) {
		names.put(id(name), name);
		desks.seen(id(name), name);
	}

	/** The player sits down at a laptop: a new screen, told everything by the server. */
	public Os sit(String name) {
		UUID id = id(name);
		names.put(id, name);
		Os os = new Os(text -> desks.received(id, name, text));
		screens.put(id, os);
		desks.open(id, name);
		return os;
	}

	@Override
	public void send(UUID to, String text) {
		sent.add(names.get(to) + " < " + text);
		Os os = screens.get(to);
		if (os != null) os.receive(text);
	}

	@Override
	public void tell(UUID to, String text) {
		told.add(names.get(to) + ": " + text);
	}

	/** Who is on the pretend server: at a laptop or not. */
	public final java.util.Set<String> here = new java.util.LinkedHashSet<>();

	@Override
	public List<UUID> online() {
		List<UUID> all = new ArrayList<>();
		for (String name : here) all.add(id(name));
		return all;
	}

	@Override
	public void lid(UUID player) {
		lids.add(names.get(player));
	}

	@Override
	public void warn(String text) {
		warned.add(text);
	}

	/** Draws the screen as the game would, in a window of that size. */
	public static ImageSurface draw(Os os, int w, int h, int mx, int my, long now) {
		ImageSurface s = new ImageSurface(w, h, 0xFF5B8BD0);
		os.render(s, w, h, mx, my, now);
		return s;
	}

	/** The clock the screens are drawn by in {@link #click}; the pictures for the docs set it. */
	public static long clock = 1_700_000_000_000L;

	/** A click on the thing of that name, as it was last drawn. False when there is no such thing. */
	public static boolean click(Os os, String what) {
		draw(os, 427, 240, -1, -1, clock);
		// With windows open an app is started from the menu, which nothing covers.
		if (what.startsWith("app:") && !os.windows().isEmpty() && !os.menuOpen() && os.place(what) != null) {
			int[] menu = os.place("menu");
			os.mouseDown(menu[0], menu[1]);
			os.mouseUp();
			draw(os, 427, 240, -1, -1, clock);
		}
		int[] at = os.place(what);
		if (at == null) return false;
		os.mouseDown(at[0], at[1]);
		os.mouseUp();
		draw(os, 427, 240, -1, -1, clock);
		return true;
	}
}

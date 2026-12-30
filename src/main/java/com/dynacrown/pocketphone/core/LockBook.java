package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * DynaLock: doors, trapdoors, gates, chests and other containers that open only from their
 * owner's phone. A player puts a lock on by crouching and right clicking the block with the phone
 * in hand. From then on nobody can use the block, the owner included, until the owner presses
 * Open in the app: for a number of seconds, and for everybody or for one player.
 *
 * <p>This class knows the locks and decides; what the world looks like it asks {@link Doors}.
 * The game calls {@link #use} for every right click on a block, {@link #locked} before a block is
 * broken or emptied by a hopper, and {@link #tick} twenty times a second.
 */
public final class LockBook {
	/** The world, as far as locks need it. */
	public interface Doors {
		/** The id of the block that stands at a place, such as {@code minecraft:oak_door}; null while that part of the world is not loaded. */
		String blockAt(String dim, int x, int y, int z);

		/** Whether a door, trapdoor or gate stands open; null when the place is not loaded or holds no such thing. */
		Boolean open(String dim, int x, int y, int z);

		/** Swings a door, trapdoor or gate open or shut. */
		void swing(String dim, int x, int y, int z, boolean open);

		/** Closes the chest (or the like) this player is looking into, if any. */
		void closeScreen(String player);

		/** A line above the player's hotbar. */
		void say(String player, String text);
	}

	/** Nothing to ask: for a server that knows no world. Every place counts as not loaded. */
	public static final Doors NOWHERE = new Doors() {
		@Override
		public String blockAt(String dim, int x, int y, int z) {
			return null;
		}

		@Override
		public Boolean open(String dim, int x, int y, int z) {
			return null;
		}

		@Override
		public void swing(String dim, int x, int y, int z, boolean open) {
		}

		@Override
		public void closeScreen(String player) {
		}

		@Override
		public void say(String player, String text) {
		}
	};

	/** What a right click on a block comes to. */
	public enum Use {
		/** Nothing to do with a lock: the game goes on as it would. */
		PASS,
		/** The click ends here: the block is locked, or a lock was just put on. */
		STOP
	}

	public static final class Lock {
		public long id;
		public String owner = "", ownerName = "";
		public String dim = "";
		public int x, y, z;
		/** The block's id, to notice when it is gone. */
		public String block = "";
		/** What the game calls the block ("Oak Door"), and what the owner calls it (may be empty). */
		public String title = "", name = "";
		/** True for a door, trapdoor or gate: something that swings. */
		public boolean swings;
		/** Open until this time of the server's clock; 0 when locked. */
		public long until;
		/** Open for this player only; empty for everybody. */
		public String who = "", whoName = "";
		/** Players who looked into it while it was open; their screens are closed when it locks again. */
		final Set<String> inside = new HashSet<>();
		long knockedAt;

		public String label() {
			return name.isEmpty() ? title : name;
		}
	}

	private static final long KNOCK_EVERY_MS = 8000;
	/** Ticks between two looks at whether a locked block is still there. */
	private static final int LOOK_EVERY = 40;

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Doors doors;
	private final Map<String, Lock> byPlace = new HashMap<>();
	private final Map<Long, Lock> byId = new HashMap<>();
	/** Everybody on the server, by id; and those whose phone is signed in. */
	private final Map<String, String> names = new HashMap<>();
	private final Set<String> phones = new HashSet<>();
	/** Players whose phone has the app: only they put locks on. */
	private final Set<String> armed = new HashSet<>();
	private final Map<String, Long> said = new HashMap<>();
	private long nextId = 1;
	private long ticks;
	private boolean dirty;

	public LockBook(MessageBook.Out out, LongSupplier clock, Doors doors) {
		this.out = out;
		this.clock = clock;
		this.doors = doors == null ? NOWHERE : doors;
	}

	// ---------------------------------------------------------------- who is there

	/** A player came onto the server; their phone may still have to sign in. */
	public void seen(String id, String name) {
		names.put(id, name);
	}

	/** The player's phone has signed in. */
	public void join(String id, String name) {
		names.put(id, name);
		phones.add(id);
	}

	/** The phone signed out, or the player left. */
	public void leave(String id) {
		phones.remove(id);
		armed.remove(id);
	}

	/** The player left the server. */
	public void gone(String id) {
		leave(id);
		names.remove(id);
		said.remove(id);
	}

	// ---------------------------------------------------------------- what the game asks

	private static String key(String dim, int x, int y, int z) {
		return dim + "|" + x + "|" + y + "|" + z;
	}

	/** The lock on a block, or null. */
	public Lock at(String dim, int x, int y, int z) {
		return byPlace.get(key(dim, x, y, z));
	}

	/** True when the block at this place has a lock on it, open or not: it is not to be broken, and no hopper empties it. */
	public boolean locked(String dim, int x, int y, int z) {
		return byPlace.containsKey(key(dim, x, y, z));
	}

	public Lock find(long id) {
		return byId.get(id);
	}

	public int count() {
		return byId.size();
	}

	/** Whether this player may use the locked block right now. */
	public boolean lets(Lock l, String who) {
		return l.until > clock.getAsLong() && (l.who.isEmpty() || l.who.equals(who));
	}

	/**
	 * A player right clicks a block that could carry a lock.
	 *
	 * @param who    the player
	 * @param block  the block's id
	 * @param title  what the game calls the block
	 * @param swings true for a door, trapdoor or gate
	 * @param arm    the player crouches and holds the phone: the gesture that puts a lock on
	 */
	public Use use(String who, String dim, int x, int y, int z, String block, String title, boolean swings, boolean arm) {
		long now = clock.getAsLong();
		Lock l = at(dim, x, y, z);
		if (l == null) {
			if (!arm) return Use.PASS;
			if (!armed.contains(who) || !phones.contains(who)) {
				// The gesture was made, so something is owed: why nothing was locked.
				say(who, "Finish setting up your phone first, then you can lock this.");
				return Use.STOP;
			}
			int mine = 0;
			for (Lock o : byId.values()) {
				if (o.owner.equals(who)) mine++;
			}
			if (mine >= Protocol.LOCK_PER_PLAYER) {
				say(who, "You have " + mine + " locks already. Take one off in DynaLock first.");
				return Use.STOP;
			}
			l = new Lock();
			l.id = nextId++;
			l.owner = who;
			l.ownerName = names.getOrDefault(who, "Player");
			l.dim = dim;
			l.x = x;
			l.y = y;
			l.z = z;
			l.block = block == null ? "" : block;
			l.title = MessageBook.clean(title == null || title.isBlank() ? "Block" : title, 32, false);
			l.swings = swings;
			byPlace.put(key(dim, x, y, z), l);
			byId.put(l.id, l);
			dirty = true;
			if (swings) doors.swing(dim, x, y, z, false);
			send(who, "t", Protocol.LOCK_NEW, "lock", view(l, now));
			say(who, "Locked. Open it from DynaLock on your phone.");
			return Use.STOP;
		}
		boolean owner = l.owner.equals(who);
		if (arm && owner) {
			if (phones.contains(who)) send(who, "t", Protocol.LOCK_SHOW, "id", l.id);
			return Use.STOP;
		}
		if (lets(l, who)) {
			if (!l.swings) l.inside.add(who);
			return Use.PASS;
		}
		if (owner) {
			say(who, "Locked. Open it from DynaLock on your phone.");
		} else {
			say(who, "Locked by " + l.ownerName);
			// The owner hears that somebody was at the door, but not at every rattle of the handle.
			if (phones.contains(l.owner) && now - l.knockedAt >= KNOCK_EVERY_MS) {
				l.knockedAt = now;
				send(l.owner, "t", Protocol.LOCK_NOTE, "kind", "knock", "id", l.id,
						"text", names.getOrDefault(who, "Somebody") + " tried your " + l.label());
			}
		}
		return Use.STOP;
	}

	/**
	 * A player sets about breaking a block. False when it carries a lock: nobody breaks it, the owner
	 * takes the lock off first.
	 */
	public boolean mayBreak(String who, String dim, int x, int y, int z) {
		Lock l = at(dim, x, y, z);
		if (l == null) return true;
		say(who, l.owner.equals(who) ? "Locked. Take the lock off in DynaLock first." : "Locked by " + l.ownerName);
		return false;
	}

	/** The block a lock was on is gone from the world (blown up, burnt, broken by an operator): the lock goes with it. */
	public void lost(String dim, int x, int y, int z) {
		Lock l = at(dim, x, y, z);
		if (l != null) remove(l, "lost");
	}

	/** Once a tick of the game: locks whose time is up close, and doors are kept as their lock says. */
	public void tick() {
		ticks++;
		if (byId.isEmpty()) return;
		long now = clock.getAsLong();
		List<Lock> lostOnes = null;
		for (Lock l : byId.values()) {
			if (l.until != 0 && l.until <= now) shut(l, now);
			if ((ticks + l.id) % LOOK_EVERY == 0) {
				String here = doors.blockAt(l.dim, l.x, l.y, l.z);
				if (here != null && !l.block.isEmpty() && !here.equals(l.block)) {
					if (lostOnes == null) lostOnes = new ArrayList<>();
					lostOnes.add(l);
					continue;
				}
			}
			if (!l.swings) continue;
			// Open for everybody: it stands open. Open for one player: that player moves it. Locked: it stays shut,
			// whatever redstone, villagers or anything else did to it.
			boolean openForAll = l.until > now && l.who.isEmpty();
			if (l.until > now && !openForAll) continue;
			Boolean is = doors.open(l.dim, l.x, l.y, l.z);
			if (is != null && is != openForAll) doors.swing(l.dim, l.x, l.y, l.z, openForAll);
		}
		if (lostOnes != null) {
			for (Lock l : lostOnes) remove(l, "lost");
		}
	}

	// ---------------------------------------------------------------- what the phone asks

	public void handle(String id, Map<String, Object> p) {
		if (!phones.contains(id)) return;
		long now = clock.getAsLong();
		// A phone has no reason to talk fast here.
		Long last = said.get(id);
		String type = Json.str(p.get("t"), "");
		if (last != null && now - last < 100 && now >= last && !type.equals(Protocol.LOCK_SYNC)) return;
		said.put(id, now);
		switch (type) {
			case Protocol.LOCK_SYNC -> {
				if (Json.bool(p.get("on"), true)) armed.add(id);
				else armed.remove(id);
				List<Object> all = new ArrayList<>();
				for (Lock l : byId.values()) {
					if (l.owner.equals(id)) all.add(view(l, now));
				}
				send(id, "t", Protocol.LOCK_STATE, "locks", all);
			}
			case Protocol.LOCK_OPEN -> {
				Lock l = mine(id, p);
				if (l == null) return;
				int secs = (int) Math.max(1, Math.min(Protocol.LOCK_MAX_SECS, Json.num(p.get("secs"), 10)));
				String who = Json.str(p.get("who"), "");
				if (!who.isEmpty() && !names.containsKey(who)) {
					note(id, "err", "That player is not here", l.id);
					return;
				}
				l.until = now + secs * 1000L;
				l.who = who;
				l.whoName = who.isEmpty() ? "" : names.get(who);
				l.inside.clear();
				dirty = true;
				if (l.swings && who.isEmpty()) doors.swing(l.dim, l.x, l.y, l.z, true);
				send(id, "t", Protocol.LOCK_UPDATE, "lock", view(l, now));
				if (!who.isEmpty() && !who.equals(id)) {
					say(who, l.ownerName + " opened the " + l.label() + " for you: " + secs + (secs == 1 ? " second" : " seconds"));
				}
			}
			case Protocol.LOCK_SHUT -> {
				Lock l = mine(id, p);
				if (l != null && l.until != 0) shut(l, now);
			}
			case Protocol.LOCK_DELETE -> {
				Lock l = mine(id, p);
				if (l != null) remove(l, "removed");
			}
			case Protocol.LOCK_RENAME -> {
				Lock l = mine(id, p);
				if (l == null) return;
				l.name = MessageBook.clean(Json.str(p.get("name"), ""), Protocol.LOCK_NAME_MAX, false).trim();
				dirty = true;
				send(id, "t", Protocol.LOCK_UPDATE, "lock", view(l, now));
			}
			default -> {
			}
		}
	}

	private Lock mine(String id, Map<String, Object> p) {
		Lock l = byId.get(Json.num(p.get("id"), -1));
		if (l == null || !l.owner.equals(id)) {
			note(id, "err", "That lock is gone", Json.num(p.get("id"), -1));
			return null;
		}
		return l;
	}

	/** The time is up, or the owner locked it again: doors swing shut, and nobody goes on looking into the chest. */
	private void shut(Lock l, long now) {
		l.until = 0;
		l.who = "";
		l.whoName = "";
		dirty = true;
		if (l.swings) doors.swing(l.dim, l.x, l.y, l.z, false);
		for (String who : l.inside) doors.closeScreen(who);
		l.inside.clear();
		if (phones.contains(l.owner)) send(l.owner, "t", Protocol.LOCK_UPDATE, "lock", view(l, now));
	}

	private void remove(Lock l, String why) {
		byId.remove(l.id);
		byPlace.remove(key(l.dim, l.x, l.y, l.z));
		dirty = true;
		if (phones.contains(l.owner)) send(l.owner, "t", Protocol.LOCK_GONE, "id", l.id, "why", why, "name", l.label());
	}

	private Map<String, Object> view(Lock l, long now) {
		return Json.map("id", l.id, "title", l.title, "name", l.name, "dim", l.dim, "x", l.x, "y", l.y, "z", l.z,
				"swings", l.swings, "left", Math.max(0, l.until - now), "who", l.who, "whoName", l.whoName);
	}

	private void note(String id, String kind, String text, long lock) {
		send(id, "t", Protocol.LOCK_NOTE, "kind", kind, "text", text, "id", lock);
	}

	private void say(String who, String text) {
		doors.say(who, text);
	}

	private void send(String id, Object... kv) {
		out.send(id, Json.write(Json.map(kv)));
	}

	// ---------------------------------------------------------------- keeping

	public boolean dirty() {
		return dirty;
	}

	public void load(Path dir) throws IOException {
		Path file = dir.resolve("locks.json");
		if (!Files.isRegularFile(file)) return;
		try {
			Map<String, Object> all = Json.readObject(Files.readString(file, StandardCharsets.UTF_8));
			// A file that is not what this class wrote: it is kept aside rather than written over with nothing.
			if (!all.containsKey("locks")) throw new IllegalStateException("not a list of locks");
			long now = clock.getAsLong();
			for (Object o : Json.list(all.get("locks"))) {
				Map<String, Object> m = Json.obj(o);
				Lock l = new Lock();
				l.id = Json.num(m.get("id"), 0);
				l.owner = Json.str(m.get("owner"), "");
				l.ownerName = MessageBook.clean(Json.str(m.get("ownerName"), "Player"), 32, false);
				l.dim = Json.str(m.get("dim"), "");
				l.x = (int) Json.num(m.get("x"), 0);
				l.y = (int) Json.num(m.get("y"), 0);
				l.z = (int) Json.num(m.get("z"), 0);
				l.block = Json.str(m.get("block"), "");
				l.title = MessageBook.clean(Json.str(m.get("title"), "Block"), 32, false);
				l.name = MessageBook.clean(Json.str(m.get("name"), ""), Protocol.LOCK_NAME_MAX, false);
				l.swings = Json.bool(m.get("swings"), false);
				// A lock that stood open when the server stopped is open for what was left of its time.
				l.until = Json.num(m.get("until"), 0);
				if (l.until <= now) l.until = 0;
				l.who = l.until == 0 ? "" : Json.str(m.get("who"), "");
				l.whoName = l.until == 0 ? "" : Json.str(m.get("whoName"), "");
				if (l.id <= 0 || l.owner.isEmpty() || l.dim.isEmpty() || byId.containsKey(l.id) || locked(l.dim, l.x, l.y, l.z)) continue;
				byId.put(l.id, l);
				byPlace.put(key(l.dim, l.x, l.y, l.z), l);
				nextId = Math.max(nextId, l.id + 1);
			}
			nextId = Math.max(nextId, Json.num(all.get("next"), 1));
		} catch (RuntimeException e) {
			Files.move(file, file.resolveSibling("locks.json.broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("saved locks were unreadable and have been set aside", e);
		}
	}

	public void save(Path dir) throws IOException {
		List<Object> all = new ArrayList<>();
		for (Lock l : byId.values()) {
			all.add(Json.map("id", l.id, "owner", l.owner, "ownerName", l.ownerName, "dim", l.dim, "x", l.x, "y", l.y, "z", l.z,
					"block", l.block, "title", l.title, "name", l.name, "swings", l.swings, "until", l.until, "who", l.who, "whoName", l.whoName));
		}
		Files.createDirectories(dir);
		Path tmp = dir.resolve("locks.json.tmp");
		Files.writeString(tmp, Json.write(Json.map("next", nextId, "locks", all)), StandardCharsets.UTF_8);
		Files.move(tmp, dir.resolve("locks.json"), StandardCopyOption.REPLACE_EXISTING);
		dirty = false;
	}
}

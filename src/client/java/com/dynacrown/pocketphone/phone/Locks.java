package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * DynaLock on the phone: the doors, gates, chests and other blocks this player has locked. A lock
 * is put on in the world, by crouching and right clicking the block with the phone in hand; here
 * it is opened, for a number of seconds, for everybody or for one player. The server keeps them.
 */
public final class Locks {
	public static final class Lock {
		public long id;
		/** What the game calls the block, and the owner's own name for it (may be empty). */
		public String title = "", name = "";
		public String dim = "";
		public int x, y, z;
		public boolean swings;
		/** Open until this time of the phone's clock; 0 when locked. */
		public long until;
		/** Open for this player only; empty for everybody. */
		public String who = "", whoName = "";

		public String label() {
			return name.isEmpty() ? title : name;
		}
	}

	/** Something worth telling the owner. {@code kind}: "new", "knock", "lost", "err". */
	public record Note(String kind, String text, long id) {
	}

	private final Host host;
	private final List<Lock> locks = new ArrayList<>();
	private boolean synced;
	/** A lock the owner pointed at in the world: the app opens on it. */
	private long show = -1;

	Locks(Host host) {
		this.host = host;
	}

	public List<Lock> locks() {
		return locks;
	}

	public boolean synced() {
		return synced;
	}

	public Lock find(long id) {
		for (Lock l : locks) {
			if (l.id == id) return l;
		}
		return null;
	}

	/** Seconds this lock stays open; 0 when it is locked. */
	public int secondsLeft(Lock l) {
		long left = l.until - host.nowMillis();
		return left <= 0 ? 0 : (int) ((left + 999) / 1000);
	}

	public boolean open(Lock l) {
		return l.until > host.nowMillis();
	}

	/** The lock the owner pointed at since the last call, or -1. */
	public long takeShow() {
		long s = show;
		show = -1;
		return s;
	}

	private void send(Object... kv) {
		if (host.serverHasMod()) host.send(Json.write(Json.map(kv)));
	}

	/** Tells the server that this phone locks blocks, and asks for the locks. */
	public void sync() {
		send("t", Protocol.LOCK_SYNC, "on", true);
	}

	/** Opens a lock for some seconds: for everybody when {@code who} is empty, else for that player alone. */
	public void open(long id, int seconds, String who) {
		send("t", Protocol.LOCK_OPEN, "id", id, "secs", Math.max(1, Math.min(Protocol.LOCK_MAX_SECS, seconds)), "who", who == null ? "" : who);
	}

	public void shut(long id) {
		send("t", Protocol.LOCK_SHUT, "id", id);
	}

	public void remove(long id) {
		send("t", Protocol.LOCK_DELETE, "id", id);
	}

	public void rename(long id, String name) {
		send("t", Protocol.LOCK_RENAME, "id", id, "name", name == null ? "" : name.trim());
	}

	void reset() {
		locks.clear();
		synced = false;
		show = -1;
	}

	private Lock read(Object o) {
		Map<String, Object> m = Json.obj(o);
		Lock l = new Lock();
		l.id = Json.num(m.get("id"), -1);
		l.title = Json.str(m.get("title"), "Block");
		l.name = Json.str(m.get("name"), "");
		l.dim = Json.str(m.get("dim"), "");
		l.x = (int) Json.num(m.get("x"), 0);
		l.y = (int) Json.num(m.get("y"), 0);
		l.z = (int) Json.num(m.get("z"), 0);
		l.swings = Json.bool(m.get("swings"), false);
		long left = Json.num(m.get("left"), 0);
		l.until = left <= 0 ? 0 : host.nowMillis() + left;
		l.who = Json.str(m.get("who"), "");
		l.whoName = Json.str(m.get("whoName"), "");
		return l;
	}

	private void put(Lock l) {
		if (l.id < 0) return;
		for (int i = 0; i < locks.size(); i++) {
			if (locks.get(i).id == l.id) {
				locks.set(i, l);
				return;
			}
		}
		// Newest first.
		locks.add(0, l);
	}

	/** Takes a packet; returns something to tell the owner, or null. */
	Note apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.LOCK_STATE -> {
				locks.clear();
				for (Object o : Json.list(p.get("locks"))) {
					Lock l = read(o);
					if (l.id >= 0) locks.add(l);
				}
				locks.sort((a, b) -> Long.compare(b.id, a.id));
				synced = true;
			}
			case Protocol.LOCK_NEW -> {
				Lock l = read(p.get("lock"));
				put(l);
				return new Note("new", l.label() + " locked", l.id);
			}
			case Protocol.LOCK_UPDATE -> put(read(p.get("lock")));
			case Protocol.LOCK_SHOW -> show = Json.num(p.get("id"), -1);
			case Protocol.LOCK_GONE -> {
				long id = Json.num(p.get("id"), -1);
				locks.removeIf(l -> l.id == id);
				if (Json.str(p.get("why"), "").equals("lost")) {
					return new Note("lost", "Your " + Json.str(p.get("name"), "lock") + " is gone: the block was destroyed", id);
				}
			}
			case Protocol.LOCK_NOTE -> {
				return new Note(Json.str(p.get("kind"), "err"), Json.str(p.get("text"), ""), Json.num(p.get("id"), -1));
			}
			default -> {
			}
		}
		return null;
	}
}

package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/** Client-side copy of the player's conversations, kept in sync by packets from the server. */
public final class Messages {
	public static final class Msg {
		public boolean mine;
		public String text;
		public long time;
		/** Wrapped text, cached by the chat screen so it is not re-wrapped every frame. */
		public List<String> lines;
	}

	public static final class Conv {
		public String peer;
		public final List<Msg> msgs = new ArrayList<>();
		public long read;

		public int unread() {
			int n = 0;
			for (Msg m : msgs) {
				if (!m.mine && m.time > read) n++;
			}
			return n;
		}

		public long lastTime() {
			return msgs.isEmpty() ? 0 : msgs.get(msgs.size() - 1).time;
		}
	}

	public static final class Contact {
		public String id;
		public String name;
		public boolean online;
	}

	private final Host host;
	private final Map<String, Conv> convs = new LinkedHashMap<>();
	private final Map<String, Contact> contacts = new LinkedHashMap<>();
	private String me = "";
	private boolean synced;

	Messages(Host host) {
		this.host = host;
	}

	public boolean synced() {
		return synced;
	}

	public void reset() {
		convs.clear();
		contacts.clear();
		synced = false;
	}

	public Conv conv(String peer) {
		return convs.computeIfAbsent(peer, k -> {
			Conv c = new Conv();
			c.peer = k;
			return c;
		});
	}

	public Conv existing(String peer) {
		return convs.get(peer);
	}

	public List<Conv> sorted() {
		List<Conv> l = new ArrayList<>();
		for (Conv c : convs.values()) {
			if (!c.msgs.isEmpty()) l.add(c);
		}
		l.sort(Comparator.comparingLong(Conv::lastTime).reversed());
		return l;
	}

	/** Everyone you can message: players the server knows about, online ones first. */
	public List<Contact> contacts() {
		List<Contact> l = new ArrayList<>();
		String self = selfId();
		for (Contact c : contacts.values()) {
			if (!c.id.equals(self)) l.add(c);
		}
		l.sort(Comparator.comparing((Contact c) -> !c.online).thenComparing(c -> c.name.toLowerCase()));
		return l;
	}

	public String name(String id) {
		Contact c = contacts.get(id);
		if (c != null) return c.name;
		for (Host.Player p : host.onlinePlayers()) {
			if (p.id().equals(id)) return p.name();
		}
		return "Unknown";
	}

	public boolean online(String id) {
		Contact c = contacts.get(id);
		return c != null && c.online;
	}

	public int totalUnread() {
		int n = 0;
		for (Conv c : convs.values()) n += c.unread();
		return n;
	}

	private String selfId() {
		return me.isEmpty() ? host.playerId() : me;
	}

	// ---------------------------------------------------------------- outgoing

	public void hello() {
		host.send(Json.write(Json.map("t", Protocol.HELLO, "v", Protocol.VERSION)));
	}

	public void send(String peer, String text) {
		host.send(Json.write(Json.map("t", Protocol.SEND, "to", peer, "text", text)));
	}

	public void markRead(String peer) {
		Conv c = convs.get(peer);
		if (c == null || c.unread() == 0) return;
		c.read = Math.max(c.read, c.lastTime());
		host.send(Json.write(Json.map("t", Protocol.READ, "peer", peer)));
	}

	// ---------------------------------------------------------------- incoming

	/** Applies a server packet. Returns the new incoming message, if this packet carried one. */
	public Msg apply(Map<String, Object> p, String[] fromOut) {
		String t = Json.str(p.get("t"), "");
		switch (t) {
			case Protocol.SYNC -> {
				me = Json.str(p.get("me"), host.playerId());
				convs.clear();
				readPlayers(p.get("players"));
				for (Object o : Json.list(p.get("convs"))) {
					Map<String, Object> cm = Json.obj(o);
					String peer = Json.str(cm.get("peer"), "");
					if (peer.isEmpty()) continue;
					Conv c = conv(peer);
					c.read = Json.num(cm.get("read"), 0);
					for (Object mo : Json.list(cm.get("msgs"))) {
						Map<String, Object> mm = Json.obj(mo);
						Msg m = new Msg();
						m.mine = Json.str(mm.get("f"), "").equals(me);
						m.text = Json.str(mm.get("x"), "");
						m.time = Json.num(mm.get("ts"), 0);
						c.msgs.add(m);
					}
				}
				synced = true;
			}
			case Protocol.PLAYERS -> readPlayers(p.get("players"));
			case Protocol.MSG -> {
				String peer = Json.str(p.get("peer"), "");
				if (peer.isEmpty()) return null;
				Conv c = conv(peer);
				Msg m = new Msg();
				m.mine = Json.str(p.get("f"), "").equals(selfId());
				m.text = Json.str(p.get("x"), "");
				m.time = Json.num(p.get("ts"), 0);
				c.msgs.add(m);
				while (c.msgs.size() > Protocol.HISTORY_KEPT) c.msgs.remove(0);
				if (m.mine) {
					c.read = Math.max(c.read, m.time);
					return null;
				}
				if (fromOut != null) fromOut[0] = peer;
				return m;
			}
			default -> {
				// unknown packet types are ignored so newer servers stay compatible
			}
		}
		return null;
	}

	private void readPlayers(Object list) {
		contacts.clear();
		for (Object o : Json.list(list)) {
			Map<String, Object> m = Json.obj(o);
			Contact c = new Contact();
			c.id = Json.str(m.get("id"), "");
			c.name = Json.str(m.get("name"), "?");
			c.online = Json.bool(m.get("online"), false);
			if (!c.id.isEmpty()) contacts.put(c.id, c);
		}
	}
}

package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Server-side message store and router for the phone's Messages app.
 *
 * <p>Has no Minecraft dependencies: the game glue feeds it joins, leaves and packets, and gives it
 * a way to send packets back. Everything a client sends is validated here; the client is never
 * trusted for the sender id, text length or send rate.
 */
public final class MessageBook {
	/** Delivers a packet to a player. Implementations must ignore players that are offline or lack the mod. */
	public interface Out {
		void send(String playerId, String json);
	}

	private record Msg(String from, String text, long time) {
	}

	private static final int RATE_COUNT = 6;
	private static final long RATE_WINDOW_MS = 4000;

	private final Out out;
	private final LongSupplier clock;
	private final Map<String, String> names = new LinkedHashMap<>();
	private final Set<String> online = new HashSet<>();
	private final Map<String, List<Msg>> convs = new HashMap<>();
	private final Map<String, Long> read = new HashMap<>();
	private final Map<String, Deque<Long>> recent = new HashMap<>();
	private boolean dirty;

	public MessageBook(Out out, LongSupplier clock) {
		this.out = out;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- lifecycle

	public void join(String id, String name) {
		String old = names.put(id, name);
		if (!name.equals(old)) dirty = true;
		online.add(id);
		broadcastPlayers();
	}

	public void leave(String id) {
		online.remove(id);
		recent.remove(id);
		broadcastPlayers();
	}

	public boolean dirty() {
		return dirty;
	}

	// ---------------------------------------------------------------- packets

	/** Handles one packet from a client. {@code id} must come from the connection, never from the packet. */
	public void handle(String id, String json) {
		if (json == null || json.length() > Protocol.MAX_CHAT_PACKET_CHARS || !names.containsKey(id)) return;
		Map<String, Object> p = Json.readObject(json);
		switch (Json.str(p.get("t"), "")) {
			case Protocol.HELLO -> out.send(id, Json.write(sync(id)));
			case Protocol.SEND -> send(id, Json.str(p.get("to"), ""), Json.str(p.get("text"), ""));
			case Protocol.READ -> {
				String peer = Json.str(p.get("peer"), "");
				List<Msg> c = convs.get(key(id, peer));
				if (c != null && !c.isEmpty()) {
					read.put(id + ">" + peer, c.get(c.size() - 1).time);
					dirty = true;
				}
			}
			default -> {
				// ignore unknown packets
			}
		}
	}

	private void send(String from, String to, String rawText) {
		if (to.equals(from) || !names.containsKey(to)) {
			error(from, "That player is not known on this server");
			return;
		}
		String text = clean(rawText);
		if (text.isEmpty()) return;
		long now = clock.getAsLong();
		Deque<Long> times = recent.computeIfAbsent(from, k -> new ArrayDeque<>());
		while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
		if (times.size() >= RATE_COUNT) {
			error(from, "You are sending messages too fast");
			return;
		}
		times.addLast(now);

		List<Msg> c = convs.computeIfAbsent(key(from, to), k -> new ArrayList<>());
		long time = c.isEmpty() ? now : Math.max(now, c.get(c.size() - 1).time + 1);
		c.add(new Msg(from, text, time));
		while (c.size() > Protocol.HISTORY_KEPT) c.remove(0);
		read.put(from + ">" + to, time);
		dirty = true;

		out.send(to, Json.write(Json.map("t", Protocol.MSG, "peer", from, "f", from, "x", text, "ts", time)));
		out.send(from, Json.write(Json.map("t", Protocol.MSG, "peer", to, "f", from, "x", text, "ts", time)));
	}

	private void error(String id, String text) {
		out.send(id, Json.write(Json.map("t", Protocol.ERROR, "text", text)));
	}

	/** Removes control and formatting characters, trims, and enforces the length limit. */
	static String clean(String s) {
		return clean(s, Protocol.MAX_TEXT, false);
	}

	/** As {@link #clean(String)} with a chosen length limit; line breaks can be kept. */
	public static String clean(String s, int max, boolean keepNewlines) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < s.length() && sb.length() < max; ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == '\t' || (cp == '\n' && !keepNewlines)) cp = ' ';
			if ((cp < 0x20 && cp != '\n') || cp == 0x7F || cp == 0xA7) continue;
			sb.appendCodePoint(cp);
		}
		return sb.toString().trim();
	}

	private Map<String, Object> sync(String id) {
		List<Object> cl = new ArrayList<>();
		for (Map.Entry<String, List<Msg>> e : convs.entrySet()) {
			String k = e.getKey();
			int bar = k.indexOf('|');
			String a = k.substring(0, bar);
			String b = k.substring(bar + 1);
			if (!a.equals(id) && !b.equals(id)) continue;
			String peer = a.equals(id) ? b : a;
			List<Msg> all = e.getValue();
			List<Object> ml = new ArrayList<>();
			for (int i = Math.max(0, all.size() - Protocol.HISTORY_SYNCED); i < all.size(); i++) {
				Msg m = all.get(i);
				ml.add(Json.map("f", m.from, "x", m.text, "ts", m.time));
			}
			cl.add(Json.map("peer", peer, "read", read.getOrDefault(id + ">" + peer, 0L), "msgs", ml));
		}
		return Json.map("t", Protocol.SYNC, "v", Protocol.VERSION, "me", id, "players", players(), "convs", cl);
	}

	private List<Object> players() {
		List<Object> l = new ArrayList<>();
		for (Map.Entry<String, String> e : names.entrySet()) {
			l.add(Json.map("id", e.getKey(), "name", e.getValue(), "online", online.contains(e.getKey())));
		}
		return l;
	}

	private void broadcastPlayers() {
		String json = Json.write(Json.map("t", Protocol.PLAYERS, "players", players()));
		for (String id : online) out.send(id, json);
	}

	private static String key(String a, String b) {
		return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
	}

	// ---------------------------------------------------------------- persistence

	public String toJson() {
		Map<String, Object> cm = new LinkedHashMap<>();
		for (Map.Entry<String, List<Msg>> e : convs.entrySet()) {
			List<Object> l = new ArrayList<>();
			for (Msg m : e.getValue()) l.add(List.of(m.from, m.text, m.time));
			cm.put(e.getKey(), l);
		}
		return Json.write(Json.map("version", 1, "names", names, "convs", cm, "read", read));
	}

	public void fromJson(String json) {
		Map<String, Object> root = Json.obj(Json.read(json));
		names.clear();
		convs.clear();
		read.clear();
		for (Map.Entry<String, Object> e : Json.obj(root.get("names")).entrySet()) {
			names.put(e.getKey(), Json.str(e.getValue(), "?"));
		}
		for (Map.Entry<String, Object> e : Json.obj(root.get("convs")).entrySet()) {
			if (e.getKey().indexOf('|') < 0) continue;
			List<Msg> l = new ArrayList<>();
			for (Object o : Json.list(e.getValue())) {
				List<Object> t = Json.list(o);
				if (t.size() < 3) continue;
				l.add(new Msg(Json.str(t.get(0), ""), Json.str(t.get(1), ""), Json.num(t.get(2), 0)));
			}
			while (l.size() > Protocol.HISTORY_KEPT) l.remove(0);
			if (!l.isEmpty()) convs.put(e.getKey(), l);
		}
		for (Map.Entry<String, Object> e : Json.obj(root.get("read")).entrySet()) {
			read.put(e.getKey(), Json.num(e.getValue(), 0));
		}
		dirty = false;
	}

	/** Loads saved messages; a missing file is fine, a damaged one is set aside and reported. */
	public void load(Path file) throws IOException {
		if (!Files.isRegularFile(file)) return;
		try {
			fromJson(Files.readString(file, StandardCharsets.UTF_8));
		} catch (RuntimeException e) {
			Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("saved messages were unreadable and have been set aside", e);
		}
	}

	public void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		dirty = false;
	}
}

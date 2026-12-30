package com.dynacrown.pocketphone.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * DynaStream on the server: who is live, who watches whom, and the passing on of pictures, sound
 * and the lines written underneath. Nothing of a stream is kept: when it is over, it is gone.
 *
 * <p>The maker of a stream is always the player of the connection, pictures and sound are only
 * taken from somebody who is live, and both are limited to what a phone sends when all is well.
 */
public final class LiveBook {
	private static final class Stream {
		String title = "";
		long since;
		long hearts;
		final Set<String> viewers = new LinkedHashSet<>();
	}

	private final MessageBook.Out out;
	private final LongSupplier clock;
	/** The phones that are signed in. */
	private final Map<String, String> names = new HashMap<>();
	/** The streams, by their maker, oldest first. */
	private final Map<String, Stream> streams = new LinkedHashMap<>();
	/** For each viewer: whose stream they watch. */
	private final Map<String, String> watching = new HashMap<>();
	/** For each player: start of the running second, then pictures, sound and other packets sent in it. */
	private final Map<String, long[]> rate = new HashMap<>();
	private final Map<String, Long> lastStart = new HashMap<>();

	public LiveBook(MessageBook.Out out, LongSupplier clock) {
		this.out = out;
		this.clock = clock;
	}

	public void join(String id, String name) {
		names.put(id, name);
	}

	public void leave(String id) {
		end(id, "left");
		unwatch(id);
		names.remove(id);
		rate.remove(id);
		lastStart.remove(id);
	}

	/** How many streams run. */
	public int count() {
		return streams.size();
	}

	/** True while this player is live. */
	public boolean live(String id) {
		return streams.containsKey(id);
	}

	/** How many watch this player's stream; -1 when there is none. */
	public int viewers(String id) {
		Stream s = streams.get(id);
		return s == null ? -1 : s.viewers.size();
	}

	/** Whose stream this player watches, or null. */
	public String watching(String id) {
		return watching.get(id);
	}

	private void send(String id, Object... kv) {
		out.send(id, Json.write(Json.map(kv)));
	}

	private boolean allow(String id, long now, int slot, int max) {
		long[] r = rate.computeIfAbsent(id, k -> new long[4]);
		if (now - r[0] >= 1000 || now < r[0]) {
			r[0] = now;
			r[1] = 0;
			r[2] = 0;
			r[3] = 0;
		}
		return ++r[slot] <= max;
	}

	private List<Object> list(long now) {
		List<Object> all = new ArrayList<>();
		for (Map.Entry<String, Stream> e : streams.entrySet()) {
			Stream s = e.getValue();
			all.add(Json.map("id", e.getKey(), "name", names.getOrDefault(e.getKey(), "Player"), "title", s.title,
					"ago", Math.max(0, now - s.since), "viewers", s.viewers.size()));
		}
		return all;
	}

	private void end(String id, String why) {
		Stream s = streams.remove(id);
		if (s == null) return;
		for (String v : s.viewers) watching.remove(v);
		for (String to : names.keySet()) send(to, "t", Protocol.LIVE_END, "id", id, "why", why);
	}

	private void unwatch(String id) {
		String maker = watching.remove(id);
		if (maker == null) return;
		Stream s = streams.get(maker);
		if (s == null || !s.viewers.remove(id)) return;
		count(maker, s);
	}

	/** Everybody is told how many watch: the list shows it too. */
	private void count(String maker, Stream s) {
		for (String to : names.keySet()) send(to, "t", Protocol.LIVE_COUNT, "id", maker, "viewers", s.viewers.size());
	}

	public void handle(String id, Map<String, Object> p) {
		if (!names.containsKey(id)) return;
		long now = clock.getAsLong();
		String type = Json.str(p.get("t"), "");
		if (type.equals(Protocol.LIVE_FRAME)) {
			Stream s = streams.get(id);
			if (s == null || s.viewers.isEmpty()) return;
			if (!allow(id, now, 1, (Protocol.LIVE_FPS + 4) * Protocol.CALL_BANDS)) return;
			String d = Json.str(p.get("d"), "");
			if (d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return;
			String packet = Json.write(Json.map("t", Protocol.LIVE_FRAME, "d", d, "k", Json.bool(p.get("k"), false),
					"n", Json.num(p.get("n"), 0), "b", Json.num(p.get("b"), 0), "c", Json.num(p.get("c"), 0)));
			for (String v : s.viewers) out.send(v, packet);
			return;
		}
		if (type.equals(Protocol.LIVE_VOICE)) {
			Stream s = streams.get(id);
			if (s == null || s.viewers.isEmpty()) return;
			if (!allow(id, now, 2, Protocol.VOICE_PACKETS)) return;
			String d = Json.str(p.get("d"), "");
			if (d.isEmpty() || d.length() > Protocol.VOICE_CHARS) return;
			String packet = Json.write(Json.map("t", Protocol.LIVE_VOICE, "d", d, "n", Json.num(p.get("n"), 0)));
			for (String v : s.viewers) out.send(v, packet);
			return;
		}
		if (!allow(id, now, 3, 8)) return;
		switch (type) {
			case Protocol.LIVE_SYNC -> send(id, "t", Protocol.LIVE_STATE, "lives", list(now));
			case Protocol.LIVE_START -> {
				Long last = lastStart.get(id);
				if (last != null && now - last < 2000 && now >= last) return;
				lastStart.put(id, now);
				if (streams.containsKey(id)) return;
				if (streams.size() >= Protocol.LIVE_MAX) {
					send(id, "t", Protocol.LIVE_ERR, "text", "Too many streams right now. Try again later.");
					return;
				}
				unwatch(id);
				Stream s = new Stream();
				s.title = MessageBook.clean(Json.str(p.get("title"), ""), Protocol.LIVE_TITLE, false).trim();
				s.since = now;
				streams.put(id, s);
				send(id, "t", Protocol.LIVE_ON, "title", s.title);
				for (String to : names.keySet()) {
					if (!to.equals(id)) send(to, "t", Protocol.LIVE_NEW, "id", id, "name", names.get(id), "title", s.title);
				}
			}
			case Protocol.LIVE_STOP -> end(id, "ended");
			case Protocol.LIVE_WATCH -> {
				String maker = Json.str(p.get("id"), "");
				Stream s = streams.get(maker);
				if (s == null || maker.equals(id)) {
					send(id, "t", Protocol.LIVE_END, "id", maker, "why", "ended");
					return;
				}
				// Whoever is live does not watch at the same time: their phone is busy filming.
				if (streams.containsKey(id)) return;
				if (maker.equals(watching.get(id))) return;
				if (s.viewers.size() >= Protocol.LIVE_VIEWERS) {
					send(id, "t", Protocol.LIVE_ERR, "text", "This stream is full");
					return;
				}
				unwatch(id);
				s.viewers.add(id);
				watching.put(id, maker);
				send(id, "t", Protocol.LIVE_IN, "id", maker, "name", names.getOrDefault(maker, "Player"), "title", s.title,
						"viewers", s.viewers.size(), "hearts", s.hearts, "ago", Math.max(0, now - s.since));
				// The newcomer has no picture to add differences to.
				send(maker, "t", Protocol.LIVE_KEY);
				count(maker, s);
			}
			case Protocol.LIVE_LEAVE -> unwatch(id);
			case Protocol.LIVE_SAY -> {
				String maker = streams.containsKey(id) ? id : watching.get(id);
				Stream s = maker == null ? null : streams.get(maker);
				if (s == null) return;
				String text = MessageBook.clean(Json.str(p.get("text"), ""), Protocol.LIVE_TEXT, false).trim();
				if (text.isEmpty()) return;
				String packet = Json.write(Json.map("t", Protocol.LIVE_SAID, "from", id, "name", names.get(id), "text", text));
				out.send(maker, packet);
				for (String v : s.viewers) out.send(v, packet);
			}
			case Protocol.LIVE_HEART -> {
				String maker = watching.get(id);
				Stream s = maker == null ? null : streams.get(maker);
				if (s == null) return;
				s.hearts++;
				String packet = Json.write(Json.map("t", Protocol.LIVE_HEART, "n", s.hearts));
				out.send(maker, packet);
				for (String v : s.viewers) out.send(v, packet);
			}
			default -> {
			}
		}
	}
}

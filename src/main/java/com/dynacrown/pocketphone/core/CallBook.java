package com.dynacrown.pocketphone.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Calls between two phones. The server is only the exchange: it rings the other player, tells
 * both when the call begins and ends, and passes the pictures of a video call from one to the
 * other. Nothing is kept. Who is calling is always the player of the connection, never a name
 * from a packet.
 *
 * <p>Sound is not carried here. A call tells both games who is talking to whom; carrying the
 * voices is the job of the game side.
 */
public final class CallBook {
	private static final class Call {
		String from, to;
		boolean video;
		/** False while it rings. */
		boolean on;
		long at;
		/** Who has said their microphone is off: nothing they send as sound is passed on. */
		boolean fromMuted, toMuted;
	}

	/** Reasons a call ended, as sent to the phones. */
	public static final String ENDED = "ended", DECLINED = "declined", BUSY = "busy", OFFLINE = "offline",
			MISSED = "missed", NO_ANSWER = "noanswer", LEFT = "left";

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Map<String, String> names = new HashMap<>();
	/** Every call is in here twice: under the caller and under the called. */
	private final Map<String, Call> calls = new HashMap<>();
	private final Map<String, Long> lastStart = new HashMap<>();
	/** For each player: start of the running second, and pictures and other packets sent in it. */
	private final Map<String, long[]> rate = new HashMap<>();

	public CallBook(MessageBook.Out out, LongSupplier clock) {
		this.out = out;
		this.clock = clock;
	}

	public void join(String id, String name) {
		names.put(id, name);
	}

	public void leave(String id) {
		end(id, LEFT, LEFT);
		names.remove(id);
		lastStart.remove(id);
		rate.remove(id);
	}

	/** Who this player is in a call with, ringing or talking; null for nobody. */
	public String peer(String id) {
		Call c = calls.get(id);
		return c == null ? null : c.from.equals(id) ? c.to : c.from;
	}

	public boolean talking(String id) {
		Call c = calls.get(id);
		return c != null && c.on;
	}

	private void send(String id, Object... kv) {
		out.send(id, Json.write(Json.map(kv)));
	}

	/** Ends the call {@code id} is in. The other side is told {@code toOther}, {@code id} itself {@code toSelf}. */
	private void end(String id, String toSelf, String toOther) {
		Call c = calls.remove(id);
		if (c == null) return;
		String other = c.from.equals(id) ? c.to : c.from;
		calls.remove(other);
		if (names.containsKey(id)) send(id, "t", Protocol.CALL_END, "why", toSelf);
		if (names.containsKey(other)) send(other, "t", Protocol.CALL_END, "why", toOther);
	}

	/** At most {@code max} packets of one kind in a second; {@code slot} 1 is pictures, 2 everything else. */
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

	/** Calls that have rung for too long without the caller giving up: its phone may be gone or lying. */
	private void sweep(long now) {
		List<String> stale = new ArrayList<>();
		for (Map.Entry<String, Call> e : calls.entrySet()) {
			Call c = e.getValue();
			if (!c.on && e.getKey().equals(c.from) && now - c.at > Protocol.CALL_RING_MS + 5000) stale.add(c.from);
		}
		for (String from : stale) end(from, NO_ANSWER, MISSED);
	}

	public void handle(String id, Map<String, Object> p) {
		if (!names.containsKey(id)) return;
		long now = clock.getAsLong();
		String type = Json.str(p.get("t"), "");
		if (type.equals(Protocol.CALL_FRAME)) {
			frame(id, p, now);
			return;
		}
		if (type.equals(Protocol.CALL_VOICE)) {
			voice(id, p, now);
			return;
		}
		if (!allow(id, now, 2, 10)) return;
		switch (type) {
			case Protocol.CALL_START -> start(id, Json.str(p.get("to"), ""), Json.bool(p.get("video"), false), now);
			case Protocol.CALL_ACCEPT -> {
				Call c = calls.get(id);
				if (c == null || c.on || !c.to.equals(id)) return;
				c.on = true;
				c.at = now;
				send(c.from, "t", Protocol.CALL_ON, "peer", c.to, "name", names.get(c.to), "video", c.video);
				send(c.to, "t", Protocol.CALL_ON, "peer", c.from, "name", names.get(c.from), "video", c.video);
			}
			case Protocol.CALL_DECLINE -> {
				Call c = calls.get(id);
				if (c == null || c.on || !c.to.equals(id)) return;
				end(id, ENDED, DECLINED);
			}
			case Protocol.CALL_END -> {
				Call c = calls.get(id);
				if (c == null) return;
				// Hanging up while it still rings: for the caller that is giving up, for the called saying no.
				if (c.on) end(id, ENDED, ENDED);
				else if (c.from.equals(id)) end(id, ENDED, MISSED);
				else end(id, ENDED, DECLINED);
			}
			case Protocol.CALL_SET -> {
				Call c = calls.get(id);
				if (c == null || !c.on) return;
				boolean mute = Json.bool(p.get("mute"), false);
				if (c.from.equals(id)) c.fromMuted = mute;
				else c.toMuted = mute;
				send(c.from.equals(id) ? c.to : c.from, "t", Protocol.CALL_PEER,
						"cam", Json.bool(p.get("cam"), true), "mute", mute);
			}
			default -> {
			}
		}
	}

	private void start(String id, String to, boolean video, long now) {
		Long last = lastStart.get(id);
		if (last != null && now - last < 1000 && now >= last) return;
		lastStart.put(id, now);
		sweep(now);
		if (to.equals(id) || calls.containsKey(id)) return;
		if (!names.containsKey(to)) {
			send(id, "t", Protocol.CALL_END, "why", OFFLINE);
			return;
		}
		if (calls.containsKey(to)) {
			send(id, "t", Protocol.CALL_END, "why", BUSY);
			return;
		}
		Call c = new Call();
		c.from = id;
		c.to = to;
		c.video = video;
		c.at = now;
		calls.put(id, c);
		calls.put(to, c);
		send(id, "t", Protocol.CALL_OUT, "to", to, "name", names.get(to), "video", video);
		send(to, "t", Protocol.CALL_RING, "from", id, "name", names.get(id), "video", video);
	}

	private void frame(String id, Map<String, Object> p, long now) {
		Call c = calls.get(id);
		if (c == null || !c.on || !c.video) return;
		// A little over the speed phones film at; what is over is dropped, and the phones cope with gaps.
		if (!allow(id, now, 1, (Protocol.CALL_FPS + 4) * Protocol.CALL_BANDS)) return;
		String d = Json.str(p.get("d"), "");
		if (d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return;
		send(c.from.equals(id) ? c.to : c.from, "t", Protocol.CALL_FRAME, "d", d,
				"k", Json.bool(p.get("k"), false), "n", Json.num(p.get("n"), 0), "b", Json.num(p.get("b"), 0), "c", Json.num(p.get("c"), 0));
	}

	/** Sound: passed on as it is, in voice and video calls alike, unless the speaker is muted. */
	private void voice(String id, Map<String, Object> p, long now) {
		Call c = calls.get(id);
		if (c == null || !c.on) return;
		if (c.from.equals(id) ? c.fromMuted : c.toMuted) return;
		if (!allow(id, now, 3, Protocol.VOICE_PACKETS)) return;
		String d = Json.str(p.get("d"), "");
		if (d.isEmpty() || d.length() > Protocol.VOICE_CHARS) return;
		send(c.from.equals(id) ? c.to : c.from, "t", Protocol.CALL_VOICE, "d", d, "n", Json.num(p.get("n"), 0));
	}
}

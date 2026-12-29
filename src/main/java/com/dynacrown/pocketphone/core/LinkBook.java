package com.dynacrown.pocketphone.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Bluetooth on the server: passes packets from one phone to another, and only while the two
 * players are within reach of each other. It keeps nothing and reads nothing of what it passes on.
 */
public final class LinkBook {
	/** Whether two players are close enough. The game knows; this class does not. */
	public interface Reach {
		boolean near(String a, String b);
	}

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Reach reach;
	private final Set<String> online = new HashSet<>();
	/** Per player: the second last counted, and the packets in it. */
	private final Map<String, long[]> sent = new HashMap<>();

	public LinkBook(MessageBook.Out out, LongSupplier clock, Reach reach) {
		this.out = out;
		this.clock = clock;
		this.reach = reach;
	}

	public void join(String id) {
		online.add(id);
	}

	public void leave(String id) {
		online.remove(id);
		sent.remove(id);
	}

	/** {@code from} must come from the connection, never from the packet. */
	public void handle(String from, Map<String, Object> p) {
		String to = Json.str(p.get("to"), "");
		if (to.isEmpty() || to.equals(from) || !online.contains(from)) return;
		long second = clock.getAsLong() / 1000;
		long[] count = sent.computeIfAbsent(from, k -> new long[2]);
		if (count[0] != second) {
			count[0] = second;
			count[1] = 0;
		}
		if (++count[1] > Protocol.BT_PACKETS_PER_SECOND) return;
		if (!online.contains(to) || !reach.near(from, to)) {
			out.send(from, Json.write(Json.map("t", Protocol.BT_GONE, "f", to)));
			return;
		}
		Map<String, Object> copy = new LinkedHashMap<>(p);
		copy.remove("to");
		copy.put("f", from);
		out.send(to, Json.write(copy));
	}
}

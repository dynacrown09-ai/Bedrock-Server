package com.dynacrown.pocketphone.phone;

/**
 * The monster alarm of the Mob Checker app: speaks up once when a monster comes close, then stays
 * quiet until the area has been clear again, so one zombie at the door is one warning.
 */
public final class MobAlarm {
	/** A monster this close raises the alarm. */
	public static final double NEAR = 10;
	/** Nothing hostile within this distance counts as clear again. */
	public static final double CLEAR = 16;
	/** Shortest time between two warnings. */
	public static final long QUIET_MS = 15_000;

	private boolean raised;
	private boolean warned;
	private long lastAt;

	/** The nearest monster within {@code radius} blocks, or null. */
	public static Host.Mob nearestHostile(Host h, double radius) {
		Host.Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Host.Mob m : h.nearbyMobs(radius)) {
			if (!m.hostile()) continue;
			double d = m.distance(h.x(), h.y(), h.z());
			if (d <= radius && d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	/** Returns the monster to warn about now, or null when there is nothing new to say. */
	public Host.Mob check(Host h, long now) {
		Host.Mob m = nearestHostile(h, CLEAR);
		if (m == null) {
			raised = false;
			return null;
		}
		if (raised || m.distance(h.x(), h.y(), h.z()) > NEAR) return null;
		if (warned && now >= lastAt && now - lastAt < QUIET_MS) return null;
		raised = true;
		warned = true;
		lastAt = now;
		return m;
	}

	public void reset() {
		raised = false;
		warned = false;
	}
}

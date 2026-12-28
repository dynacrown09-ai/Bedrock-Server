package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Theme;

/** Shared by the two mob apps: distances, directions and colours. */
final class Mobs {
	static final int HOSTILE = Theme.RED;
	static final int FRIENDLY = Theme.GREEN;

	private Mobs() {
	}

	static double distance(Host h, Host.Mob m) {
		return m.distance(h.x(), h.y(), h.z());
	}

	/** Distance on the map, ignoring height. */
	static double flat(Host h, Host.Mob m) {
		double dx = m.x() - h.x(), dz = m.z() - h.z();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Degrees clockwise from the direction the player looks in to the mob. */
	static double bearing(Host h, Host.Mob m) {
		double dx = m.x() - h.x(), dz = m.z() - h.z();
		return Math.toDegrees(Math.atan2(-dx, dz)) - h.yaw();
	}

	/** Creatures within the radius, nearest first. */
	static List<Host.Mob> sorted(Host h, double radius) {
		List<Host.Mob> list = new ArrayList<>();
		for (Host.Mob m : h.nearbyMobs(radius)) {
			if (distance(h, m) <= radius) list.add(m);
		}
		list.sort(Comparator.comparingDouble(m -> distance(h, m)));
		return list;
	}

	static int color(Host.Mob m) {
		return m.hostile() ? HOSTILE : FRIENDLY;
	}

	static String metres(double d) {
		return Math.max(0, Math.round(d)) + " m";
	}

	/** Thin circle outline. */
	static void ring(Gfx g, int cx, int cy, int r, int c) {
		int x = r, y = 0, err = 1 - r;
		while (x >= y) {
			g.fill(cx + x, cy + y, 1, 1, c);
			g.fill(cx - x, cy + y, 1, 1, c);
			g.fill(cx + x, cy - y, 1, 1, c);
			g.fill(cx - x, cy - y, 1, 1, c);
			g.fill(cx + y, cy + x, 1, 1, c);
			g.fill(cx - y, cy + x, 1, 1, c);
			g.fill(cx + y, cy - x, 1, 1, c);
			g.fill(cx - y, cy - x, 1, 1, c);
			y++;
			if (err < 0) {
				err += 2 * y + 1;
			} else {
				x--;
				err += 2 * (y - x) + 1;
			}
		}
	}
}

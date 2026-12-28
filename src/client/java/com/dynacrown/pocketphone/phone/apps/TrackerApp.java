package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** Mob Tracker: pick a kind of creature nearby and follow an arrow to the closest one. */
public final class TrackerApp extends App {
	public static final int RANGE = 64;
	private static final int ROW = 22;

	/** One kind of creature in range: how many, and the closest of them. */
	public record Kind(String type, String name, boolean hostile, int count, Host.Mob nearest) {
	}

	private final Scroller scroll = new Scroller();
	private String tracking;
	private String trackingName = "";
	private boolean trackingHostile;

	@Override
	public String title() {
		return "Mob Tracker";
	}

	public String tracking() {
		return tracking;
	}

	public void track(Kind k) {
		tracking = k.type();
		trackingName = k.name();
		trackingHostile = k.hostile();
	}

	/** The kinds of creatures in range, the closest kind first. */
	public static List<Kind> kinds(Host h, double range) {
		List<Kind> out = new ArrayList<>();
		for (Host.Mob m : Mobs.sorted(h, range)) {
			int at = -1;
			for (int i = 0; i < out.size(); i++) {
				if (out.get(i).type().equals(m.type())) at = i;
			}
			if (at < 0) {
				out.add(new Kind(m.type(), m.name(), m.hostile(), 1, m));
			} else {
				Kind k = out.get(at);
				out.set(at, new Kind(k.type(), k.name(), k.hostile(), k.count() + 1, k.nearest()));
			}
		}
		return out;
	}

	/** "3 blocks above you", "2 blocks below you" or "On your level". */
	public static String heightText(double dy) {
		long n = Math.round(Math.abs(dy));
		if (n < 1) return "On your level";
		return n + (n == 1 ? " block " : " blocks ") + (dy > 0 ? "above you" : "below you");
	}

	@Override
	public boolean back() {
		if (tracking == null) return false;
		tracking = null;
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<Kind> kinds = kinds(phone.host, RANGE);
		if (tracking != null) follow(g, mx, my, kinds);
		else list(g, mx, my, kinds);
	}

	private void list(Gfx g, int mx, int my, List<Kind> kinds) {
		Host h = phone.host;
		if (kinds.isEmpty()) {
			empty(g, "tracker", "Nothing nearby", "Creatures within " + RANGE + " blocks show up here.");
			return;
		}
		int top = Phone.TOP;
		int vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		scroll.content(16 + kinds.size() * ROW + 6);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 5 - scroll.off;
		g.text("TAP ONE TO TRACK IT", 8, y, Theme.DIM);
		y += 11;
		for (Kind k : kinds) {
			if (y + ROW > top && y < top + vh) {
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Draw.circle(g, 13, y + ROW / 2, 4, k.hostile() ? Mobs.HOSTILE : Mobs.FRIENDLY);
				String d = Mobs.metres(Mobs.distance(h, k.nearest()));
				g.text(Draw.fit(g, k.name(), Phone.W - 23 - 24 - g.textWidth(d)), 23, y + 3, Theme.TEXT);
				g.text(k.count() == 1 ? (k.hostile() ? "Monster" : "Animal") : k.count() + " nearby", 23, y + 13, Theme.SUB);
				Draw.textR(g, d, Phone.W - 21, y + 7, Theme.SUB);
				GpsApp.arrow(g, Phone.W - 11, y + ROW / 2, 5, Mobs.bearing(h, k.nearest()), accent());
				g.fill(23, y + ROW - 1, Phone.W - 23, 1, Theme.LINE);
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					track(k);
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private void follow(Gfx g, int mx, int my, List<Kind> kinds) {
		Host h = phone.host;
		Kind k = null;
		for (Kind c : kinds) {
			if (c.type().equals(tracking)) k = c;
		}
		int color = trackingHostile ? Mobs.HOSTILE : Mobs.FRIENDLY;
		int y = Phone.TOP + 6;
		Draw.textC(g, Draw.fit(g, "Tracking: " + trackingName, Phone.W - 12), Phone.W / 2, y, Theme.TEXT);
		y += 14;

		int cx = Phone.W / 2, cy = y + 40;
		Draw.circle(g, cx, cy, 40, Theme.CARD_HI);
		Draw.circle(g, cx, cy, 38, Theme.CARD);
		if (k == null) {
			// Lost: keep looking, the arrow comes back when one walks into range.
			long dots = phone.host.nowMillis() / 400 % 4;
			Draw.textC(g, "Searching" + ".".repeat((int) dots), cx, cy - 3, Theme.SUB);
			y += 88;
			Draw.textC(g, "No " + trackingName + " within " + RANGE + " m", cx, y, Theme.TEXT);
			y += 22;
		} else {
			Host.Mob m = k.nearest();
			double d = Mobs.distance(h, m);
			boolean found = d < 3;
			if (found) {
				Draw.circle(g, cx, cy, 12, color);
				Draw.circle(g, cx, cy, 6, Theme.WHITE);
			} else {
				arrow(g, cx, cy, Mobs.bearing(h, m), color);
			}
			y += 88;
			if (found) {
				Draw.textC(g, "Right here!", cx, y + 3, color);
			} else {
				String dist = Mobs.metres(d);
				g.textScaled(dist, cx - g.textWidth(dist), y, 2, Theme.TEXT);
			}
			y += 20;
			Draw.textC(g, heightText(m.y() - h.y()), cx, y, Theme.SUB);
			y += 11;
			Draw.textC(g, "at " + (int) Math.floor(m.x()) + " " + (int) Math.floor(m.y()) + " " + (int) Math.floor(m.z()), cx, y, Theme.DIM);
			y += 11;
			if (k.count() > 1) Draw.textC(g, "nearest of " + k.count(), cx, y, Theme.DIM);
		}
		button(g, mx, my, 16, Phone.BOTTOM - 22, Phone.W - 32, 16, "Track another", Theme.CARD_HI, Theme.TEXT, () -> tracking = null);
	}

	/** A broad arrow for the big dial; {@code rel} is degrees clockwise from straight ahead. */
	private static void arrow(Gfx g, int cx, int cy, double rel, int c) {
		double a = Math.toRadians(rel);
		double sx = Math.sin(a), sy = -Math.cos(a);
		// Tip, two barbs and the tail, joined by lines drawn three wide.
		int tx = cx + (int) Math.round(sx * 28), ty = cy + (int) Math.round(sy * 28);
		int bx = cx - (int) Math.round(sx * 24), by = cy - (int) Math.round(sy * 24);
		for (int o = -1; o <= 1; o++) {
			int ox = (int) Math.round(-sy * o), oy = (int) Math.round(sx * o);
			Draw.line(g, bx + ox, by + oy, tx + ox, ty + oy, c);
		}
		for (int side = -1; side <= 1; side += 2) {
			double b = a + side * Math.toRadians(148);
			int hx = tx + (int) Math.round(Math.sin(b) * 18), hy = ty - (int) Math.round(Math.cos(b) * 18);
			Draw.line(g, tx, ty, hx, hy, c);
			Draw.line(g, tx, ty + 1, hx, hy + 1, c);
			Draw.line(g, tx + 1, ty, hx + 1, hy, c);
		}
	}

	@Override
	public void scroll(int x, int y, double amount) {
		if (tracking == null) scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (tracking == null) scroll.drag(dy);
	}
}

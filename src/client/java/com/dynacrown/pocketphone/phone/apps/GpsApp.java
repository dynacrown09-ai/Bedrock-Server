package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

public final class GpsApp extends App {
	static final int[] COLORS = {0xFFE5484D, 0xFF3D8BFF, 0xFF3CCB7F, 0xFFFFC83D, 0xFF9B6BFF, 0xFFFF8B3D};
	private static final int ROW = 24;
	private static final int CARD_H = 87;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "GPS";
	}

	@Override
	public String action() {
		return "plus";
	}

	/** Saves the current position as a new waypoint and opens it for naming. */
	@Override
	public void onAction() {
		Host h = phone.host;
		List<Store.Waypoint> list = phone.store.waypoints(h.worldId());
		if (list.size() >= Store.MAX_WAYPOINTS) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Waypoint list is full");
			return;
		}
		Store.Waypoint w = new Store.Waypoint();
		w.name = "Waypoint " + (list.size() + 1);
		w.x = (int) Math.floor(h.x());
		w.y = (int) Math.floor(h.y());
		w.z = (int) Math.floor(h.z());
		w.dim = h.dimension();
		w.color = list.size() % COLORS.length;
		list.add(w);
		phone.save();
		phone.launch(new WaypointApp(w, true));
	}

	/** Arrow that points towards a target; {@code rel} is degrees clockwise from straight ahead. */
	static void arrow(Gfx g, int cx, int cy, int r, double rel, int c) {
		double a = Math.toRadians(rel);
		double sx = Math.sin(a), sy = -Math.cos(a);
		int tx = cx + (int) Math.round(sx * r), ty = cy + (int) Math.round(sy * r);
		int bx = cx - (int) Math.round(sx * r), by = cy - (int) Math.round(sy * r);
		Draw.line(g, bx, by, tx, ty, c);
		double head = r * 0.75;
		for (int side = -1; side <= 1; side += 2) {
			double b = a + side * Math.toRadians(150);
			Draw.line(g, tx, ty, tx + (int) Math.round(Math.sin(b) * head), ty - (int) Math.round(Math.cos(b) * head), c);
		}
	}

	/** Degrees clockwise from the player's view direction to the waypoint. */
	static double bearing(Host h, Store.Waypoint w) {
		double dx = w.x + 0.5 - h.x();
		double dz = w.z + 0.5 - h.z();
		double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
		return targetYaw - h.yaw();
	}

	static String distance(Host h, Store.Waypoint w) {
		double dx = w.x + 0.5 - h.x();
		double dz = w.z + 0.5 - h.z();
		double d = Math.sqrt(dx * dx + dz * dz);
		if (d >= 10000) return String.format("%.1fkm", d / 1000);
		return Math.round(d) + "m";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		List<Store.Waypoint> list = phone.store.waypoints(h.worldId());
		int top = Phone.TOP;
		int vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		scroll.content(CARD_H + 18 + Math.max(1, list.size()) * ROW + 4);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 4 - scroll.off;

		// Position card.
		Draw.round(g, 5, y, Phone.W - 10, CARD_H - 6, 6, Theme.CARD);
		String[] axis = {"X", "Y", "Z"};
		int[] val = {(int) Math.floor(h.x()), (int) Math.floor(h.y()), (int) Math.floor(h.z())};
		int[] col = {0xFFFF6B6B, 0xFF6BE08A, 0xFF6BA8FF};
		for (int i = 0; i < 3; i++) {
			g.text(axis[i], 11, y + 6 + i * 11, col[i]);
			g.text(String.valueOf(val[i]), 21, y + 6 + i * 11, Theme.TEXT);
		}
		// Compass.
		int cx = Phone.W - 30, cy = y + 22;
		Draw.circle(g, cx, cy, 17, Theme.CARD_HI);
		Draw.circle(g, cx, cy, 15, Theme.BG);
		float yaw = h.yaw();
		String[] pts = {"N", "E", "S", "W"};
		double[] yawOf = {180, 270, 0, 90};
		for (int i = 0; i < 4; i++) {
			double a = Math.toRadians(yawOf[i] - yaw);
			int px = cx + (int) Math.round(Math.sin(a) * 10);
			int py = cy - (int) Math.round(Math.cos(a) * 10);
			g.text(pts[i], px - g.textWidth(pts[i]) / 2 + 1, py - 3, i == 0 ? Theme.RED : Theme.SUB);
		}
		g.fill(cx, cy - 17, 1, 5, accent());
		g.text(Draw.fit(g, Ui.dimName(h.dimension()), 64), 11, y + 42, Theme.SUB);
		int deg = Math.floorMod(Math.round(yaw + 180), 360);
		g.text("Facing " + Ui.facing(yaw) + " " + deg, 11, y + 53, Theme.SUB);
		// The other dimension's matching coordinates.
		String other = switch (h.dimension()) {
			case "minecraft:overworld" -> "Nether " + Math.floorDiv(val[0], 8) + " " + Math.floorDiv(val[2], 8);
			case "minecraft:the_nether" -> "Overworld " + val[0] * 8 + " " + val[2] * 8;
			default -> "";
		};
		if (!other.isEmpty()) g.text(Draw.fit(g, other, Phone.W - 22), 11, y + 64, Theme.DIM);
		hit(5, y, Phone.W - 10, CARD_H - 6, () -> { });
		y += CARD_H;

		g.text("WAYPOINTS", 8, y, Theme.DIM);
		Draw.textR(g, list.size() + "/" + Store.MAX_WAYPOINTS, Phone.W - 8, y, Theme.DIM);
		y += 12;
		if (list.isEmpty()) {
			Draw.textC(g, "Tap + to save this spot", Phone.W / 2, y + 8, Theme.DIM);
		}
		for (Store.Waypoint w : list) {
			if (y + ROW > top && y < top + vh) {
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				boolean here = w.dim.equals(h.dimension());
				int c = COLORS[Math.floorMod(w.color, COLORS.length)];
				Draw.circle(g, 13, y + ROW / 2, 4, c);
				String dist = here ? distance(h, w) : "";
				g.text(Draw.fit(g, w.name, Phone.W - 23 - 22 - g.textWidth(dist)), 23, y + 4, Theme.TEXT);
				g.text(Draw.fit(g, here ? w.x + " " + w.y + " " + w.z : Ui.dimName(w.dim), Phone.W - 23 - 20), 23, y + 14, Theme.SUB);
				if (here) {
					Draw.textR(g, dist, Phone.W - 19, y + 4, Theme.SUB);
					arrow(g, Phone.W - 11, y + ROW / 2, 5, bearing(h, w), accent());
				}
				g.fill(23, y + ROW - 1, Phone.W - 23, 1, Theme.LINE);
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					phone.launch(new WaypointApp(w, false));
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}

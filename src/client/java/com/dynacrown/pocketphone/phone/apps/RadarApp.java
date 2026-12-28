package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.MobAlarm;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Mob Checker: a radar of the creatures around the player, how close the nearest monster is, and
 * the switch for the monster alarm.
 */
public final class RadarApp extends App {
	public static final int SAFE = 0;
	public static final int CAUTION = 1;
	public static final int DANGER = 2;
	private static final int[] RANGES = {16, 32, 64};
	private static final int R = 44;
	private static final int MAX_ROWS = 6;

	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Mob Checker";
	}

	@Override
	public void closed() {
		phone.save();
	}

	/** How worried to be about a monster at this distance; pass a negative distance for "none". */
	public static int level(double nearestHostile) {
		if (nearestHostile < 0) return SAFE;
		if (nearestHostile <= MobAlarm.NEAR) return DANGER;
		return nearestHostile <= 24 ? CAUTION : SAFE;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		Store s = phone.store;
		int range = s.radarRange;
		List<Host.Mob> mobs = Mobs.sorted(h, range);
		Host.Mob threat = null;
		int monsters = 0;
		for (Host.Mob m : mobs) {
			if (!m.hostile()) continue;
			monsters++;
			if (threat == null) threat = m;
		}
		int animals = mobs.size() - monsters;
		int level = level(threat == null ? -1 : Mobs.distance(h, threat));
		long now = h.nowMillis();

		int top = Phone.TOP;
		int vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 4 - scroll.off;
		int start = y;

		// The dish. Up is the way the player looks.
		int cx = Phone.W / 2, cy = y + R + 2;
		Draw.circle(g, cx, cy, R + 2, level == DANGER ? 0xFF5A1F22 : 0xFF1E4A30);
		Draw.circle(g, cx, cy, R, 0xFF07150D);
		int grid = 0xFF123B25;
		Mobs.ring(g, cx, cy, R * 2 / 3, grid);
		Mobs.ring(g, cx, cy, R / 3, grid);
		g.fill(cx - R, cy, 2 * R + 1, 1, grid);
		g.fill(cx, cy - R, 1, 2 * R + 1, grid);
		// The sweep goes round once in three seconds, with a fading tail.
		double sweep = now % 3000 / 3000.0 * Math.PI * 2;
		int[] tail = {0xFF1A6B3C, 0xFF239452, 0xFF3CCB7F};
		for (int i = 0; i < tail.length; i++) {
			double a = sweep - (tail.length - 1 - i) * 0.09;
			Draw.line(g, cx, cy, cx + (int) Math.round(Math.sin(a) * (R - 1)), cy - (int) Math.round(Math.cos(a) * (R - 1)), tail[i]);
		}
		// North.
		double north = Math.toRadians(180 - h.yaw());
		g.text("N", cx + (int) Math.round(Math.sin(north) * (R - 7)) - 2, cy - (int) Math.round(Math.cos(north) * (R - 7)) - 3, 0xFF9BE8B8);
		// Creatures, far ones first so the near ones end up on top. A monster inside the alarm distance blinks.
		for (int i = mobs.size() - 1; i >= 0; i--) {
			Host.Mob m = mobs.get(i);
			double a = Math.toRadians(Mobs.bearing(h, m));
			double r = Math.min(1, Mobs.flat(h, m) / range) * (R - 3);
			int px = cx + (int) Math.round(Math.sin(a) * r), py = cy - (int) Math.round(Math.cos(a) * r);
			boolean close = m.hostile() && Mobs.distance(h, m) <= MobAlarm.NEAR;
			int c = Mobs.color(m);
			if (close && now % 600 < 300) {
				g.fill(px - 2, py - 2, 5, 5, 0x60E5484D);
				c = Theme.WHITE;
			}
			g.fill(px - 1, py - 1, 3, 3, c);
		}
		// The player.
		g.fill(cx, cy - 2, 1, 1, Theme.WHITE);
		g.fill(cx - 1, cy - 1, 3, 1, Theme.WHITE);
		g.fill(cx - 2, cy, 5, 2, Theme.WHITE);
		g.text(range + " m", 6, y + 1, Theme.DIM);
		y += 2 * R + 9;

		// What it means.
		int lc = level == DANGER ? Theme.RED : level == CAUTION ? Theme.ORANGE : Theme.GREEN;
		Draw.round(g, 5, y, Phone.W - 10, 36, 6, Theme.CARD);
		Draw.round(g, 5, y, 4, 36, 2, lc);
		g.text(level == DANGER ? "DANGER" : level == CAUTION ? "CAUTION" : "ALL CLEAR", 14, y + 5, lc);
		String line = threat == null ? "No monsters within " + range + " m"
				: threat.name() + " " + Mobs.metres(Mobs.distance(h, threat)) + " away";
		g.text(Draw.fit(g, line, Phone.W - 24), 14, y + 15, Theme.TEXT);
		String counts = monsters + " hostile, " + animals + " other";
		g.text(Draw.fit(g, counts, Phone.W - 24), 14, y + 25, Theme.SUB);
		y += 41;

		// Settings.
		boolean hot = over(mx, my, 5, y, Phone.W - 10, 17);
		Draw.round(g, 5, y, Phone.W - 10, 17, 5, hot ? Theme.CARD_HI : Theme.CARD);
		g.text("Range", 11, y + 5, Theme.TEXT);
		Draw.textR(g, range + " blocks", Phone.W - 11, y + 5, accent());
		hit(5, y, Phone.W - 10, 17, () -> {
			phone.click();
			int i = 0;
			while (i < RANGES.length - 1 && RANGES[i] != s.radarRange) i++;
			s.radarRange = RANGES[(i + 1) % RANGES.length];
		});
		y += 19;
		hot = over(mx, my, 5, y, Phone.W - 10, 17);
		Draw.round(g, 5, y, Phone.W - 10, 17, 5, hot ? Theme.CARD_HI : Theme.CARD);
		g.text("Monster alarm", 11, y + 5, Theme.TEXT);
		Ui.toggle(g, Phone.W - 30, y + 4, s.mobAlarm, accent());
		hit(5, y, Phone.W - 10, 17, () -> {
			phone.click();
			s.mobAlarm = !s.mobAlarm;
		});
		y += 20;
		for (String l : Draw.wrap(g, "Warns you when a monster comes within " + (int) MobAlarm.NEAR + " blocks, also while the phone is put away.", Phone.W - 20)) {
			g.text(l, 10, y, Theme.DIM);
			y += 10;
		}
		y += 5;

		// The nearest ones by name.
		g.text("NEAREST", 8, y, Theme.DIM);
		y += 11;
		if (mobs.isEmpty()) {
			Draw.round(g, 5, y, Phone.W - 10, 18, 5, Theme.CARD);
			Draw.textC(g, "Nothing in range", Phone.W / 2, y + 5, Theme.SUB);
			y += 20;
		} else {
			int rows = Math.min(MAX_ROWS, mobs.size());
			Draw.round(g, 5, y, Phone.W - 10, rows * 15 + 4, 6, Theme.CARD);
			for (int i = 0; i < rows; i++) {
				Host.Mob m = mobs.get(i);
				int ry = y + 2 + i * 15;
				Draw.circle(g, 13, ry + 7, 3, Mobs.color(m));
				String d = Mobs.metres(Mobs.distance(h, m));
				g.text(Draw.fit(g, m.name(), Phone.W - 48 - g.textWidth(d)), 21, ry + 4, Theme.TEXT);
				Draw.textR(g, d, Phone.W - 22, ry + 4, Theme.SUB);
				GpsApp.arrow(g, Phone.W - 13, ry + 7, 4, Mobs.bearing(h, m), accent());
			}
			y += rows * 15 + 6;
		}

		unclip(g);
		scroll.content(y - start + 8);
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

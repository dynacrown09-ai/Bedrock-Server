package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

/** Death Log: where you died, how long ago, and how long your things are still safe on the ground. */
public final class DeathApp extends App {
	public static final String DATA_KEY = "deaths";
	public static final int MAX = 20;
	/** Dropped items disappear after five minutes in a loaded chunk. */
	public static final long ITEMS_LAST_MS = 5 * 60_000L;

	public record Death(long time, int x, int y, int z, String dim, String world) {
	}

	/** Watches the player's health from the phone's tick, also while the phone is put away. */
	public static final class Watch {
		private boolean alive = true;

		public void tick(Phone phone) {
			boolean now = phone.host.health() > 0;
			if (!now && alive && phone.store.installed(Catalog.DEATHS)) {
				Host h = phone.host;
				List<Death> all = load(phone.store);
				all.add(0, new Death(h.nowMillis(), (int) Math.floor(h.x()), (int) Math.floor(h.y()), (int) Math.floor(h.z()), h.dimension(), h.worldId()));
				while (all.size() > MAX) all.remove(all.size() - 1);
				keep(phone, all);
				Death d = all.get(0);
				phone.notify("Death Log", "Saved: " + d.x() + " " + d.y() + " " + d.z(), () -> {
					phone.goHome();
					phone.launch(new DeathApp());
				});
			}
			alive = now;
		}
	}

	public static List<Death> load(Store store) {
		List<Death> out = new ArrayList<>();
		for (String line : store.data(DATA_KEY).split("\n")) {
			String[] p = line.split("\\|");
			if (p.length != 6 || out.size() >= MAX) continue;
			try {
				out.add(new Death(Long.parseLong(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4], p[5]));
			} catch (NumberFormatException ignored) {
				// a damaged line is dropped
			}
		}
		return out;
	}

	private static void keep(Phone phone, List<Death> all) {
		StringBuilder sb = new StringBuilder();
		for (Death d : all) {
			sb.append(d.time()).append('|').append(d.x()).append('|').append(d.y()).append('|').append(d.z()).append('|')
				.append(d.dim().replace('|', ' ')).append('|').append(d.world().replace('|', ' ').replace('\n', ' ')).append('\n');
		}
		phone.store.data(DATA_KEY, sb.toString().trim());
		phone.save();
	}

	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Death Log";
	}

	private void pin(Death d, int number) {
		List<Store.Waypoint> list = phone.store.waypoints(d.world());
		if (list.size() >= Store.MAX_WAYPOINTS) {
			phone.toast("GPS is full");
			return;
		}
		Store.Waypoint w = new Store.Waypoint();
		w.name = "Death " + number;
		w.x = d.x();
		w.y = d.y();
		w.z = d.z();
		w.dim = d.dim();
		list.add(w);
		phone.save();
		phone.toast("Saved to GPS");
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<Death> all = load(phone.store);
		List<Death> here = new ArrayList<>();
		for (Death d : all) {
			if (d.world().equals(phone.host.worldId())) here.add(d);
		}
		if (here.isEmpty()) {
			empty(g, "heart", "No deaths yet", "When you die, the place is saved here so you can get your things back.");
			return;
		}
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 5 - scroll.off;
		int begin = y;
		long now = phone.host.nowMillis();
		for (int i = 0; i < here.size(); i++) {
			Death d = here.get(i);
			int number = here.size() - i;
			Draw.round(g, 5, y, Phone.W - 10, 53, 6, Theme.CARD);
			g.text(Draw.fit(g, d.x() + " " + d.y() + " " + d.z(), Phone.W - 22), 11, y + 5, Theme.TEXT);
			g.text(Draw.fit(g, Ui.dimName(d.dim()) + ", " + ago(now - d.time()), Phone.W - 22), 11, y + 16, Theme.SUB);
			long left = Math.min(ITEMS_LAST_MS, ITEMS_LAST_MS - (now - d.time()));
			g.text(left > 0 ? "Items safe for " + TimersApp.clock(left) : "Items may be gone", 11, y + 27, left > 0 ? Theme.YELLOW : Theme.DIM);
			button(g, mx, my, 10, y + 37, 70, 13, "Save to GPS", Theme.CARD_HI, Theme.TEXT, () -> pin(d, number));
			button(g, mx, my, 84, y + 37, 32, 13, "Drop", Theme.CARD_HI, Theme.SUB, () -> {
				all.remove(d);
				keep(phone, all);
			});
			y += 57;
		}
		for (String l : Draw.wrap(g, "Items last five minutes while someone is near; far away the clock stands still.", Phone.W - 16)) {
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
		unclip(g);
		scroll.content(y - begin + 8);
		scroll.bar(g, Phone.W);
	}

	private static String ago(long ms) {
		long s = Math.max(0, ms / 1000);
		if (s < 60) return "just now";
		if (s < 3600) return s / 60 + " min ago";
		if (s < 86400) return s / 3600 + " h ago";
		return s / 86400 + " d ago";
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

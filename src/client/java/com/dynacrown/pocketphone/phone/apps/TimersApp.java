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

/** Farm Timers: several named countdowns for breeding, growing and smelting, running in the pocket too. */
public final class TimersApp extends App {
	public static final String DATA_KEY = "timers";
	public static final int MAX = 6;

	/** A running countdown: what it is for, when it ends and how long it was, in milliseconds. */
	public record Timer(String label, long end, long length) {
	}

	/** {name, seconds}. All of these are fixed times in the game; crops are not, they grow by chance. */
	public static final String[][] PRESETS = {
		{"Animals breed", "300"},
		{"Baby grows up", "1200"},
		{"Villagers breed", "300"},
		{"Bees come out", "120"},
		{"Furnace: stack", "640"},
		{"Smoker: stack", "320"},
	};

	/** The running timers; lives in the phone so they ring while other apps are open or the phone is away. */
	public static final class State {
		private final List<Timer> list = new ArrayList<>();
		private boolean loaded;

		public List<Timer> list(Phone phone) {
			if (!loaded) {
				loaded = true;
				for (String line : phone.store.data(DATA_KEY).split("\n")) {
					String[] p = line.split("\\|");
					if (p.length != 3 || list.size() >= MAX) continue;
					try {
						list.add(new Timer(p[0], Long.parseLong(p[1]), Long.parseLong(p[2])));
					} catch (NumberFormatException ignored) {
						// a damaged line is dropped
					}
				}
			}
			return list;
		}

		public boolean start(Phone phone, String label, long seconds) {
			List<Timer> l = list(phone);
			if (l.size() >= MAX || seconds <= 0) return false;
			String clean = label.replace('|', ' ').replace('\n', ' ');
			l.add(new Timer(clean, phone.host.nowMillis() + seconds * 1000, seconds * 1000));
			keep(phone);
			return true;
		}

		public void stop(Phone phone, Timer t) {
			if (list(phone).remove(t)) keep(phone);
		}

		private void keep(Phone phone) {
			StringBuilder sb = new StringBuilder();
			for (Timer t : list) sb.append(t.label()).append('|').append(t.end()).append('|').append(t.length()).append('\n');
			phone.store.data(DATA_KEY, sb.toString().trim());
			phone.save();
		}

		public void tick(Phone phone) {
			if (phone.ticks % 10 != 0) return;
			List<Timer> l = list(phone);
			if (l.isEmpty()) return;
			long now = phone.host.nowMillis();
			boolean rang = false;
			for (int i = l.size() - 1; i >= 0; i--) {
				Timer t = l.get(i);
				if (now < t.end()) continue;
				l.remove(i);
				rang = true;
				phone.notify("Farm Timers", t.label(), () -> {
					phone.goHome();
					phone.launch(new TimersApp());
				});
			}
			if (rang) {
				phone.sound(Host.Sound.ALARM);
				keep(phone);
			}
		}
	}

	private final Scroller scroll = new Scroller();
	private int custom = 10;

	@Override
	public String title() {
		return "Farm Timers";
	}

	public static String clock(long millis) {
		long s = Math.max(0, (millis + 999) / 1000);
		return s >= 3600 ? s / 3600 + ":" + two(s % 3600 / 60) + ":" + two(s % 60) : s / 60 + ":" + two(s % 60);
	}

	private static String two(long n) {
		return n < 10 ? "0" + n : String.valueOf(n);
	}

	private void start(String label, long seconds) {
		if (!phone.timers.start(phone, label, seconds)) phone.toast("Six timers at most");
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 5 - scroll.off;
		int begin = y;
		long now = phone.host.nowMillis();

		List<Timer> running = phone.timers.list(phone);
		if (!running.isEmpty()) {
			g.text("RUNNING", 8, y, Theme.DIM);
			y += 11;
			for (Timer t : new ArrayList<>(running)) {
				Draw.round(g, 5, y, Phone.W - 10, 27, 6, Theme.CARD);
				g.text(Draw.fit(g, t.label(), Phone.W - 36), 11, y + 4, Theme.TEXT);
				g.text(clock(t.end() - now), 11, y + 15, Theme.GREEN);
				int bw = Phone.W - 22 - 40;
				double done = t.length() <= 0 ? 1 : 1 - Math.max(0, Math.min(1, (t.end() - now) / (double) t.length()));
				g.fill(48, y + 18, bw, 3, Theme.CARD_HI);
				g.fill(48, y + 18, (int) Math.round(bw * done), 3, Theme.GREEN);
				boolean hot = over(mx, my, Phone.W - 22, y + 1, 16, 14);
				Icons.draw(g, "x", Phone.W - 17, y + 5, hot ? Theme.WHITE : Theme.DIM);
				hit(Phone.W - 22, y + 1, 16, 14, () -> {
					phone.click();
					phone.timers.stop(phone, t);
				});
				y += 31;
			}
			y += 3;
		}

		g.text("START A TIMER", 8, y, Theme.DIM);
		y += 11;
		for (String[] p : PRESETS) {
			long seconds = Long.parseLong(p[1]);
			boolean hot = over(mx, my, 5, y, Phone.W - 10, 16);
			Draw.round(g, 5, y, Phone.W - 10, 16, 5, hot ? Theme.CARD_HI : Theme.CARD);
			g.text(Draw.fit(g, p[0], Phone.W - 48), 10, y + 4, Theme.TEXT);
			Draw.textR(g, clock(seconds * 1000), Phone.W - 10, y + 4, Theme.SUB);
			hit(5, y, Phone.W - 10, 16, () -> {
				phone.click();
				start(p[0], seconds);
			});
			y += 18;
		}
		y += 3;
		g.text("Your own", 8, y + 4, Theme.SUB);
		button(g, mx, my, 50, y, 13, 15, "-", Theme.CARD_HI, Theme.TEXT, () -> custom = Math.max(1, custom - (custom > 10 ? 5 : 1)));
		Draw.textC(g, custom + "m", 75, y + 4, Theme.TEXT);
		button(g, mx, my, 86, y, 13, 15, "+", Theme.CARD_HI, Theme.TEXT, () -> custom = Math.min(180, custom + (custom >= 10 ? 5 : 1)));
		button(g, mx, my, 102, y, 19, 15, "Go", accent(), Theme.WHITE, () -> start(custom + " minutes", custom * 60L));
		y += 21;
		for (String l : Draw.wrap(g, "Timers count real minutes and ring with the phone put away. Crops grow by chance, so they have no timer.", Phone.W - 16)) {
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
		unclip(g);
		scroll.content(y - begin + 8);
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

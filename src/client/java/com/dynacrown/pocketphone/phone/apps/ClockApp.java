package com.dynacrown.pocketphone.phone.apps;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

public final class ClockApp extends App {
	/** Timer and stopwatch state; lives in the phone so it keeps running while other apps are open. */
	public static final class State {
		long timerEnd;
		long timerLength;
		boolean swRunning;
		long swStart;
		long swBanked;

		public void tick(Phone phone) {
			if (timerEnd > 0 && phone.host.nowMillis() >= timerEnd) {
				timerEnd = 0;
				phone.sound(Host.Sound.ALARM);
				phone.notify("Timer", "Time is up", () -> phone.launch(new ClockApp()));
			}
		}

		long stopwatch(long now) {
			return swBanked + (swRunning ? now - swStart : 0);
		}
	}

	private static final String[] TABS = {"Clock", "Timer", "Stopwatch"};
	private static final int[] PRESETS = {1, 3, 5, 10, 20, 30};
	private static final DateTimeFormatter REAL_24 = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter REAL_12 = DateTimeFormatter.ofPattern("h:mm a");
	private int tab;

	@Override
	public String title() {
		return "Clock";
	}

	static String mmss(long ms) {
		long s = (ms + 999) / 1000;
		return String.format("%02d:%02d", s / 60, s % 60);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		// Tabs.
		int[] tabW = {32, 32, Phone.W - 10 - 64};
		Draw.round(g, 5, top + 4, Phone.W - 10, 14, 5, Theme.CARD);
		int tx = 5;
		for (int i = 0; i < 3; i++) {
			int tw = tabW[i];
			if (tab == i) Draw.round(g, tx + 1, top + 5, tw - 2, 12, 4, accent());
			Draw.textC(g, TABS[i], tx + tw / 2 + 1, top + 8, tab == i ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(tx, top + 4, tw, 14, () -> {
				phone.click();
				tab = idx;
			});
			tx += tw;
		}
		int y = top + 26;
		State st = phone.clock;
		long now = phone.host.nowMillis();
		switch (tab) {
			case 0 -> {
				Draw.textC(g, "WORLD TIME", Phone.W / 2, y, Theme.DIM);
				String t = phone.timeText();
				g.textScaled(t, (Phone.W - g.textWidth(t) * 3) / 2 + 1, y + 13, 3, Theme.TEXT);
				String sub = (phone.amPm().isEmpty() ? "" : phone.amPm() + "  -  ") + "Day " + phone.day();
				Draw.textC(g, sub, Phone.W / 2, y + 42, Theme.SUB);
				dayBar(g, 10, y + 68, Phone.W - 20);
				Draw.textC(g, phone.night() ? "Night: beds can be used" : "Day: beds work at night", Phone.W / 2, y + 82, Theme.DIM);
				y += 100;
				Draw.round(g, 5, y, Phone.W - 10, 28, 6, Theme.CARD);
				g.text("Real time", 11, y + 5, Theme.SUB);
				String real = (phone.store.clock24 ? REAL_24 : REAL_12).format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()));
				Draw.textR(g, real, Phone.W - 11, y + 5, Theme.TEXT);
				g.text("From your computer", 11, y + 16, Theme.DIM);
			}
			case 1 -> {
				boolean running = st.timerEnd > 0;
				long left = running ? Math.max(0, st.timerEnd - now) : 0;
				String t = running ? mmss(left) : "00:00";
				g.textScaled(t, (Phone.W - g.textWidth(t) * 3) / 2 + 1, y + 8, 3, running ? Theme.TEXT : Theme.DIM);
				// Progress bar.
				Draw.round(g, 10, y + 40, Phone.W - 20, 4, 2, Theme.CARD_HI);
				if (running && st.timerLength > 0) {
					int w = (int) ((Phone.W - 20) * (st.timerLength - left) / st.timerLength);
					Draw.round(g, 10, y + 40, Math.max(2, w), 4, 2, accent());
				}
				y += 54;
				if (running) {
					button(g, mx, my, 5, y, Phone.W - 10, 18, "Cancel timer", Theme.CARD, Theme.RED, () -> st.timerEnd = 0);
					Draw.textC(g, "Keeps running while the", Phone.W / 2, y + 28, Theme.DIM);
					Draw.textC(g, "phone is closed", Phone.W / 2, y + 38, Theme.DIM);
				} else {
					Draw.textC(g, "START A TIMER (MINUTES)", Phone.W / 2, y - 4, Theme.DIM);
					int gap = 4;
					int bw = (Phone.W - 10 - 2 * gap) / 3;
					for (int i = 0; i < PRESETS.length; i++) {
						int min = PRESETS[i];
						int bx = 5 + (i % 3) * (bw + gap);
						int by = y + 8 + (i / 3) * 22;
						button(g, mx, my, bx, by, bw, 18, String.valueOf(min), Theme.CARD, Theme.TEXT, () -> {
							st.timerLength = min * 60_000L;
							st.timerEnd = phone.host.nowMillis() + st.timerLength;
						});
					}
				}
			}
			default -> {
				long ms = st.stopwatch(now);
				String t = String.format("%02d:%02d", ms / 60000, ms / 1000 % 60);
				int x = (Phone.W - g.textWidth(t) * 3 - g.textWidth(".00") - 2) / 2;
				g.textScaled(t, x, y + 8, 3, Theme.TEXT);
				g.text(String.format(".%02d", ms / 10 % 100), x + g.textWidth(t) * 3 + 1, y + 22, Theme.SUB);
				y += 50;
				int bw = (Phone.W - 14) / 2;
				button(g, mx, my, 5, y, bw, 18, st.swRunning ? "Stop" : "Start", st.swRunning ? Theme.RED : accent(), Theme.WHITE, () -> {
					long n = phone.host.nowMillis();
					if (st.swRunning) {
						st.swBanked += n - st.swStart;
					} else {
						st.swStart = n;
					}
					st.swRunning = !st.swRunning;
				});
				button(g, mx, my, 9 + bw, y, bw, 18, "Reset", Theme.CARD, Theme.TEXT, () -> {
					st.swRunning = false;
					st.swBanked = 0;
				});
			}
		}
	}

	/** Bar showing where the day is, with the night part shaded. */
	private void dayBar(Gfx g, int x, int y, int w) {
		long ticks = phone.host.clockTicks();
		// The bar starts at 06:00 (tick 0); night covers ticks 12542..23460.
		Draw.round(g, x, y, w, 6, 3, 0xFF6FB7FF);
		int n0 = w * 12542 / 24000, n1 = w * 23460 / 24000;
		g.fill(x + n0, y, n1 - n0, 6, 0xFF1B2450);
		if (ticks >= 0) {
			int pos = (int) (w * Math.floorMod(ticks, 24000L) / 24000);
			g.fill(x + pos - 1, y - 2, 2, 10, Theme.WHITE);
		}
		g.text("06", x, y - 11, Theme.DIM);
		Draw.textR(g, "06", x + w, y - 11, Theme.DIM);
		Draw.textC(g, "18", x + w / 2, y - 11, Theme.DIM);
	}
}

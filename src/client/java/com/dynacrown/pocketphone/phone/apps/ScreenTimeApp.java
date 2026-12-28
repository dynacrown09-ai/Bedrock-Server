package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Usage;

/** Screen Time: how long the phone was used today and this week, which apps, and a daily reminder. */
public final class ScreenTimeApp extends App {
	private final Scroller scroll = new Scroller();
	private boolean confirmClear;

	@Override
	public String title() {
		return "Screen Time";
	}

	@Override
	public void closed() {
		phone.save();
	}

	/** 45s, 24m, 1h 05m. */
	public static String duration(long millis) {
		long s = Math.max(0, millis) / 1000;
		if (s < 60) return s + "s";
		long m = s / 60;
		if (m < 60) return m + "m";
		return m / 60 + "h " + (m % 60 < 10 ? "0" : "") + m % 60 + "m";
	}

	public static String limitText(int minutes) {
		if (minutes <= 0) return "Off";
		return minutes < 60 ? minutes + " min" : minutes / 60 + " h";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Usage u = phone.store.usage;
		long now = phone.host.nowMillis();
		Usage.Day today = u.today(now);
		long total = today.total();
		long limit = u.limitMinutes * 60_000L;
		boolean over = limit > 0 && total >= limit;

		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 5 - scroll.off;
		int start = y;

		// Today.
		int cardH = limit > 0 ? 50 : 40;
		Draw.round(g, 5, y, Phone.W - 10, cardH, 6, Theme.CARD);
		g.text("TODAY", 11, y + 5, Theme.DIM);
		g.textScaled(duration(total), 11, y + 16, 2, over ? Theme.RED : Theme.TEXT);
		Draw.textR(g, today.pickups + (today.pickups == 1 ? " pickup" : " pickups"), Phone.W - 11, y + 5, Theme.SUB);
		Draw.textR(g, today.alerts + (today.alerts == 1 ? " alert" : " alerts"), Phone.W - 11, y + 16, Theme.SUB);
		if (limit > 0) {
			int bw = Phone.W - 22;
			Draw.round(g, 11, y + 37, bw, 3, 1, Theme.CARD_HI);
			int fill = (int) Math.min(bw, bw * total / limit);
			if (fill > 0) Draw.round(g, 11, y + 37, fill, 3, 1, over ? Theme.RED : accent());
			g.text(over ? "Over your limit" : duration(limit - total) + " left", 11, y + 42, over ? Theme.RED : Theme.DIM);
		}
		y += cardH + 7;

		// The last seven days.
		List<String> week = u.lastDays(now, 7);
		g.text("LAST 7 DAYS", 8, y, Theme.DIM);
		Draw.textR(g, "avg " + duration(u.average(week)), Phone.W - 8, y, Theme.DIM);
		y += 11;
		Draw.round(g, 5, y, Phone.W - 10, 56, 6, Theme.CARD);
		long most = Math.max(limit, 60_000);
		for (String k : week) most = Math.max(most, u.day(k).total());
		int barMax = 34;
		int colW = (Phone.W - 22) / 7;
		for (int i = 0; i < week.size(); i++) {
			long t = u.day(week.get(i)).total();
			boolean isToday = i == week.size() - 1;
			int bx = 11 + i * colW + (colW - 10) / 2;
			int bh = t <= 0 ? 0 : (int) Math.max(2, barMax * t / most);
			int by = y + 6 + barMax - bh;
			g.fill(bx, y + 6 + barMax, 10, 1, Theme.LINE);
			if (bh > 0) Draw.round(g, bx, by, 10, bh, 2, isToday ? accent() : 0xFF4A5263);
			Draw.textC(g, String.valueOf(Usage.weekday(week.get(i))), bx + 5, y + 45, isToday ? Theme.TEXT : Theme.DIM);
		}
		if (limit > 0) {
			// The reminder as a dashed line across the chart.
			int ly = y + 6 + barMax - (int) (barMax * limit / most);
			for (int x = 10; x < Phone.W - 10; x += 6) g.fill(x, ly, 3, 1, Theme.ORANGE);
		}
		y += 63;

		// Apps, most used first.
		g.text("MOST USED TODAY", 8, y, Theme.DIM);
		y += 11;
		List<String> names = today.ranked();
		if (names.isEmpty()) {
			Draw.round(g, 5, y, Phone.W - 10, 18, 5, Theme.CARD);
			Draw.textC(g, "Nothing yet today", Phone.W / 2, y + 5, Theme.SUB);
			y += 20;
		} else {
			long first = Math.max(1, today.apps.get(names.get(0)));
			int rows = Math.min(8, names.size());
			Draw.round(g, 5, y, Phone.W - 10, rows * 17 + 3, 6, Theme.CARD);
			for (int i = 0; i < rows; i++) {
				String name = names.get(i);
				long t = today.apps.get(name);
				int color = HomeScreen.colorOf(name);
				int ry = y + 3 + i * 17;
				Draw.round(g, 10, ry + 2, 8, 8, 2, color);
				String time = duration(t);
				Draw.textR(g, time, Phone.W - 10, ry + 2, Theme.SUB);
				g.text(Draw.fit(g, name, Phone.W - 36 - g.textWidth(time)), 22, ry + 2, Theme.TEXT);
				int bw = (int) Math.max(2, (Phone.W - 32) * t / first);
				Draw.round(g, 22, ry + 12, bw, 2, 1, color);
			}
			y += rows * 17 + 5;
		}
		y += 5;

		// Daily reminder.
		g.text("DAILY LIMIT", 8, y, Theme.DIM);
		y += 11;
		boolean hot = over(mx, my, 5, y, Phone.W - 10, 18);
		Draw.round(g, 5, y, Phone.W - 10, 18, 5, hot ? Theme.CARD_HI : Theme.CARD);
		g.text("Remind me after", 11, y + 5, Theme.TEXT);
		Draw.textR(g, limitText(u.limitMinutes), Phone.W - 11, y + 5, u.limitMinutes > 0 ? accent() : Theme.SUB);
		hit(5, y, Phone.W - 10, 18, () -> {
			phone.click();
			u.nextLimit();
		});
		y += 21;
		for (String l : Draw.wrap(g, "Tap to change. The phone tells you once a day when you pass it.", Phone.W - 20)) {
			g.text(l, 10, y, Theme.DIM);
			y += 10;
		}
		y += 5;
		button(g, mx, my, 5, y, Phone.W - 10, 16, confirmClear ? "Tap again to clear" : "Clear history", confirmClear ? Theme.RED : Theme.CARD_HI, Theme.TEXT, () -> {
			if (confirmClear) {
				u.clear();
				phone.toast("History cleared");
			}
			confirmClear = !confirmClear;
		});
		y += 20;

		unclip(g);
		scroll.content(y - start + 4);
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

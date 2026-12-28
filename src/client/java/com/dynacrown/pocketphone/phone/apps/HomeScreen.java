package com.dynacrown.pocketphone.phone.apps;

import java.util.function.Supplier;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.DynaBookIcon;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Wallpaper;

public final class HomeScreen extends App {
	private record Entry(String label, String icon, int top, int bottom, Supplier<App> make) {
	}

	private static final int ICON = 26;

	private static final Entry[] GRID = {
		new Entry("DynaBook", "dynabook", 0xFF4C8DFF, 0xFF1A56D6, DynaBookApp::new),
		new Entry("GPS", "gps", 0xFF41C7F5, 0xFF1E7FD6, GpsApp::new),
		new Entry("Notes", "notes", 0xFFFFD866, 0xFFF0A21E, NotesApp::new),
		new Entry("Weather", "weather", 0xFF6FB7FF, 0xFF2E6FE0, WeatherApp::new),
		new Entry("Clock", "clock", 0xFF3A3F4B, 0xFF14161B, ClockApp::new),
		new Entry("Settings", "settings", 0xFF9AA3B2, 0xFF5B6475, SettingsApp::new),
		new Entry("Calc", "calc", 0xFF5B6475, 0xFF2D323D, CalcApp::new),
		new Entry("Bricks", "bricks", 0xFFFF7A59, 0xFFD63A2F, BrickApp::new),
		new Entry("Munch", "munch", 0xFF8A5CF6, 0xFF4B2BB8, MunchApp::new),
	};
	private static final Entry[] DOCK = {
		new Entry("Messages", "chat", 0xFF5EE07A, 0xFF1FA84B, MessagesApp::new),
		new Entry("Contacts", "contacts", 0xFFB48CFF, 0xFF6B3FE0, ContactsApp::new),
		new Entry("Camera", "camera", 0xFF4A505C, 0xFF1D2026, CameraApp::new),
		new Entry("Photos", "photos", 0xFFFF8FB0, 0xFFE0477A, GalleryApp::new),
	};

	@Override
	public String title() {
		return "";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Wallpaper.draw(g, phone.store.wallpaper, 0, 0, Phone.W, Phone.H);
		g.gradient(0, 0, Phone.W, 40, 0x60000000, 0x00000000);

		// Small information widget.
		Draw.round(g, 9, 18, Phone.W - 18, 28, 6, 0x78101319);
		String time = phone.timeText();
		g.textScaled(time, 15, 24, 2, Theme.WHITE);
		int tx = 15 + g.textWidth(time) * 2 + 6;
		g.text("Day " + phone.day(), tx, 23, Theme.WHITE);
		g.text(Draw.fit(g, phone.weatherText(), Phone.W - 12 - tx), tx, 33, 0xC8FFFFFF);

		int gap = (Phone.W - 3 * ICON) / 4;
		for (int i = 0; i < GRID.length; i++) {
			int x = gap + (i % 3) * (ICON + gap);
			int y = 53 + (i / 3) * 41;
			icon(g, mx, my, GRID[i], x, y, true);
		}

		int dockY = Phone.H - 46;
		Draw.round(g, 6, dockY, Phone.W - 12, 34, 9, 0x70101319);
		int dgap = (Phone.W - 12 - 4 * ICON) / 5;
		for (int i = 0; i < DOCK.length; i++) {
			int x = 6 + dgap + i * (ICON + dgap);
			icon(g, mx, my, DOCK[i], x, dockY + 4, false);
		}
	}

	private void icon(Gfx g, int mx, int my, Entry e, int x, int y, boolean label) {
		boolean hot = over(mx, my, x - 2, y - 2, ICON + 4, ICON + (label ? 14 : 4));
		g.fill(x + 2, y + ICON, ICON - 4, 1, 0x40000000);
		if (e.icon.equals("dynabook")) {
			// DynaBook has its own picture instead of a glyph on a colour.
			Draw.sprite(g, DynaBookIcon.PIXELS, DynaBookIcon.SIZE, DynaBookIcon.SIZE, x + (ICON - DynaBookIcon.SIZE) / 2, y + (ICON - DynaBookIcon.SIZE) / 2);
			if (hot) Draw.round(g, x, y, ICON, ICON, 7, 0x30FFFFFF);
		} else {
			Draw.roundGradient(g, x, y, ICON, ICON, 7, hot ? Draw.lighten(e.top, 0.18f) : e.top, hot ? Draw.lighten(e.bottom, 0.18f) : e.bottom);
			Icons.draw(g, e.icon, x + (ICON - 14) / 2, y + (ICON - 14) / 2, Theme.WHITE, Draw.darken(e.bottom, 0.35f));
		}
		if (label) {
			String s = Draw.fit(g, e.label, ICON + 22);
			int tw = g.textWidth(s);
			g.text(s, x + ICON / 2 - tw / 2 + 1, y + ICON + 4, 0x90000000);
			g.text(s, x + ICON / 2 - tw / 2, y + ICON + 3, Theme.WHITE);
		}
		if (e.icon.equals("chat") || e.icon.equals("dynabook")) {
			int n = e.icon.equals("chat") ? phone.messages.totalUnread() : phone.social.incoming.size();
			if (n > 0) {
				String s = n > 9 ? "9+" : String.valueOf(n);
				int bw = Math.max(9, g.textWidth(s) + 4);
				Draw.round(g, x + ICON - bw + 3, y - 3, bw, 9, 4, Theme.RED);
				Draw.textC(g, s, x + ICON - bw + 3 + bw / 2 + 1, y - 2, Theme.WHITE);
			}
		}
		hit(x - 2, y - 2, ICON + 4, ICON + (label ? 14 : 4), () -> {
			phone.click();
			phone.launch(e.make.get());
		});
	}
}

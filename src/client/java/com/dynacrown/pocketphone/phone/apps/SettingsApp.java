package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Wallpaper;

public final class SettingsApp extends App {
	public static final String VERSION = "0.11.0";
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Settings";
	}

	@Override
	public void closed() {
		phone.save();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Store s = phone.store;
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 6 - scroll.off;
		int start = y;

		g.text("WALLPAPER", 8, y, Theme.DIM);
		y += 11;
		int tw = 32, th = 44;
		int gap = (Phone.W - 3 * tw) / 4;
		for (int i = 0; i < Wallpaper.NAMES.length; i++) {
			int x = gap + (i % 3) * (tw + gap);
			int ty = y + (i / 3) * (th + 15);
			Wallpaper.draw(g, i, x, ty, tw, th, phone.animSeconds());
			if (Wallpaper.live(i)) {
				g.fill(x + tw - 12, ty + 1, 11, 9, 0xC0101319);
				g.text("3D", x + tw - 11, ty + 2, Theme.WHITE);
			}
			boolean sel = Math.floorMod(s.wallpaper, Wallpaper.NAMES.length) == i;
			Draw.roundOutline(g, x - 1, ty - 1, tw + 2, th + 2, 0, sel ? accent() : Theme.LINE);
			if (sel) Draw.roundOutline(g, x - 2, ty - 2, tw + 4, th + 4, 0, accent());
			Draw.textC(g, Draw.fit(g, Wallpaper.NAMES[i], tw + gap - 2), x + tw / 2, ty + th + 4, sel ? Theme.TEXT : Theme.SUB);
			int idx = i;
			hit(x - 2, ty - 2, tw + 4, th + 14, () -> {
				phone.click();
				s.wallpaper = idx;
			});
		}
		y += (Wallpaper.NAMES.length + 2) / 3 * (th + 15) + 4;

		g.text("ACCENT COLOUR", 8, y, Theme.DIM);
		y += 12;
		for (int i = 0; i < Theme.ACCENTS.length; i++) {
			int cx = 15 + i * 19;
			boolean sel = Math.floorMod(s.accent, Theme.ACCENTS.length) == i;
			if (sel) Draw.circle(g, cx, y + 6, 7, Theme.WHITE);
			Draw.circle(g, cx, y + 6, 5, Theme.ACCENTS[i]);
			int idx = i;
			hit(cx - 9, y - 3, 19, 19, () -> {
				phone.click();
				s.accent = idx;
			});
		}
		y += 22;

		g.text("GENERAL", 8, y, Theme.DIM);
		y += 11;
		y = toggle(g, mx, my, y, "Lock screen", s.lockScreen, () -> s.lockScreen = !s.lockScreen);
		y = toggle(g, mx, my, y, "Sounds", s.sounds, () -> s.sounds = !s.sounds);
		y = toggle(g, mx, my, y, "24-hour clock", s.clock24, () -> s.clock24 = !s.clock24);
		y = toggle(g, mx, my, y, "Pop-up alerts", s.notifications, () -> s.notifications = !s.notifications);
		y += 6;

		g.text("CONNECTIONS", 8, y, Theme.DIM);
		y += 11;
		y = row(g, mx, my, y, "Bluetooth", phone.bluetooth.on() ? "On" : "Off", () -> phone.launch(new BluetoothApp()));
		y += 6;

		g.text("SECURITY", 8, y, Theme.DIM);
		y += 11;
		if (s.hasPasscode()) {
			y = row(g, mx, my, y, "Change passcode", "", () -> phone.launch(new PasscodeApp(PasscodeApp.Mode.CHANGE)));
			y = row(g, mx, my, y, "Passcode off", "", () -> phone.launch(new PasscodeApp(PasscodeApp.Mode.OFF)));
		} else {
			y = row(g, mx, my, y, "Passcode", "Off", () -> phone.launch(new PasscodeApp(PasscodeApp.Mode.SET)));
		}
		y += 6;

		g.text("ACCOUNT", 8, y, Theme.DIM);
		y += 11;
		y = row(g, mx, my, y, CloudApp.NAME, phone.cloud.signedIn() ? "On" : "Off", () -> phone.launch(new CloudAccountApp()));
		y += 6;

		g.text("ABOUT", 8, y, Theme.DIM);
		y += 11;
		Draw.round(g, 5, y, Phone.W - 10, 48, 6, Theme.CARD);
		g.text("Pocket Phone", 11, y + 6, Theme.TEXT);
		Draw.textR(g, VERSION, Phone.W - 11, y + 6, Theme.SUB);
		g.text("Owner", 11, y + 20, Theme.SUB);
		Draw.textR(g, Draw.fit(g, phone.host.playerName(), 70), Phone.W - 11, y + 20, Theme.TEXT);
		g.text("Signal", 11, y + 33, Theme.SUB);
		boolean on = phone.host.serverHasMod();
		Draw.textR(g, on ? "Connected" : "No service", Phone.W - 11, y + 33, on ? Theme.GREEN : Theme.RED);
		y += 54;

		unclip(g);
		scroll.content(y - start + 6);
		scroll.bar(g, Phone.W);
	}

	/** A row that leads to another page: a label, its present value, and an arrow. */
	private int row(Gfx g, int mx, int my, int y, String label, String value, Runnable open) {
		boolean hot = over(mx, my, 5, y, Phone.W - 10, 16);
		Draw.round(g, 5, y, Phone.W - 10, 16, 4, hot ? Theme.CARD_HI : Theme.CARD);
		g.text(label, 11, y + 5, Theme.TEXT);
		Draw.textR(g, value.isEmpty() ? ">" : value + " >", Phone.W - 11, y + 5, Theme.SUB);
		hit(5, y, Phone.W - 10, 16, () -> {
			phone.click();
			open.run();
		});
		return y + 18;
	}

	private int toggle(Gfx g, int mx, int my, int y, String label, boolean on, Runnable flip) {
		boolean hot = over(mx, my, 5, y, Phone.W - 10, 16);
		Draw.round(g, 5, y, Phone.W - 10, 16, 4, hot ? Theme.CARD_HI : Theme.CARD);
		g.text(label, 11, y + 5, Theme.TEXT);
		Ui.toggle(g, Phone.W - 29, y + 3, on, accent());
		hit(5, y, Phone.W - 10, 16, () -> {
			phone.click();
			flip.run();
		});
		return y + 18;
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

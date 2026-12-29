package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Wallpaper;

/** The lock screen; with a passcode set, a tap turns it into the number pad. */
public final class LockScreen extends PadApp {
	@Override
	public String title() {
		return "";
	}

	@Override
	public String usageName() {
		return "Home screen";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Wallpaper.draw(g, phone.store.wallpaper, 0, 0, Phone.W, Phone.H, phone.animSeconds());
		g.gradient(0, 0, Phone.W, 70, 0x70000000, 0x00000000);
		g.gradient(0, Phone.H - 60, Phone.W, 60, 0x00000000, 0x80000000);

		if (phone.askingCode()) {
			g.fill(0, 0, Phone.W, Phone.H, 0x9010131A);
			Icons.drawC(g, "lock", Phone.W / 2, 30, Theme.WHITE);
			Draw.textC(g, "Enter passcode", Phone.W / 2, 44, Theme.WHITE);
			dots(g, 64, phone.codeLength(), Theme.WHITE);
			String note = phone.codeNote();
			if (!note.isEmpty()) Draw.textC(g, note, Phone.W / 2, 75, 0xFFFF8A80);
			pad(g, mx, my, 90, 0xC0252A34, phone::codeDigit, phone::codeErase);
			Draw.round(g, Phone.W / 2 - 17, Phone.H - 5, 34, 2, 1, 0xB0FFFFFF);
			return;
		}
		boolean guarded = phone.store.hasPasscode();
		Icons.drawC(g, "lock", Phone.W / 2, 22, Theme.WHITE);
		String time = phone.timeText();
		int tw = g.textWidth(time) * 3;
		g.textScaled(time, (Phone.W - tw) / 2 + 1, 33, 3, Theme.WHITE);
		String sub = "Day " + phone.day() + "  -  " + phone.weatherText();
		if (!phone.amPm().isEmpty()) sub = phone.amPm() + "  -  " + sub;
		Draw.textC(g, sub, Phone.W / 2, 60, 0xE0FFFFFF);

		int y = 80;
		int shown = 0;
		for (Phone.Notice n : phone.notices) {
			if (shown == 3) break;
			Draw.round(g, 6, y, Phone.W - 12, 26, 5, 0xB0151820);
			g.text(Draw.fit(g, n.title(), Phone.W - 24), 11, y + 4, Theme.WHITE);
			// A guarded phone shows who wrote, not what.
			g.text(Draw.fit(g, guarded ? "Unlock to read" : n.body() == null ? "" : n.body(), Phone.W - 24), 11, y + 14, 0xC0FFFFFF);
			y += 29;
			shown++;
		}
		if (phone.notices.size() > shown) {
			Draw.textC(g, "+" + (phone.notices.size() - shown) + " more", Phone.W / 2, y + 1, 0xC0FFFFFF);
		}

		// One breath every 2.4 seconds, by the clock and not by the tick: it swells evenly.
		int pulse = (int) (150 + 80 * Math.sin(phone.animSeconds() * Math.PI * 2 / 2.4));
		Draw.textC(g, "Click to unlock", Phone.W / 2, Phone.H - 33, Draw.alpha(Theme.WHITE, pulse));
		Draw.madeBy(g, Phone.W / 2, Phone.H - 19, 0xB0FFFFFF);
		Draw.round(g, Phone.W / 2 - 17, Phone.H - 5, 34, 2, 1, 0xB0FFFFFF);
	}
}

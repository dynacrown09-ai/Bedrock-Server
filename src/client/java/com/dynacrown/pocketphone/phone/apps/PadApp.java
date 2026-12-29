package com.dynacrown.pocketphone.phone.apps;

import java.util.function.IntConsumer;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

/** A screen with the number pad of the passcode: the lock screen, and the passcode page of Settings. */
abstract class PadApp extends App {
	static final int KEY_W = 30, KEY_H = 20, KEY_GAP = 4;
	static final int PAD_X = (Phone.W - 3 * KEY_W - 2 * KEY_GAP) / 2;
	static final int PAD_H = 4 * KEY_H + 3 * KEY_GAP;

	/** The row of dots: one per digit of the passcode, filled as far as typed. */
	protected final void dots(Gfx g, int y, int filled, int color) {
		int step = 14, x = Phone.W / 2 - (Store.CODE_LEN - 1) * step / 2;
		for (int i = 0; i < Store.CODE_LEN; i++) {
			Draw.circle(g, x + i * step, y, 4, color);
			if (i >= filled) Draw.circle(g, x + i * step, y, 3, 0xFF14171D);
		}
	}

	/** The keys 1 to 9, 0 and erase, from {@code y} down. */
	protected final void pad(Gfx g, int mx, int my, int y, int keyColor, IntConsumer digit, Runnable erase) {
		String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<"};
		for (int i = 0; i < keys.length; i++) {
			if (keys[i].isEmpty()) continue;
			int x = PAD_X + (i % 3) * (KEY_W + KEY_GAP), ky = y + (i / 3) * (KEY_H + KEY_GAP);
			boolean hot = over(mx, my, x, ky, KEY_W, KEY_H);
			Draw.round(g, x, ky, KEY_W, KEY_H, 6, hot ? Draw.lighten(keyColor, 0.15f) : keyColor);
			Draw.textC(g, keys[i], x + KEY_W / 2 + 1, ky + (KEY_H - Gfx.FONT_H) / 2 + 1, Theme.TEXT);
			String key = keys[i];
			hit(x, ky, KEY_W, KEY_H, () -> {
				if (key.equals("<")) erase.run();
				else digit.accept(key.charAt(0) - '0');
			});
		}
	}
}

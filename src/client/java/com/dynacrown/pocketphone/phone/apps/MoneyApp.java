package com.dynacrown.pocketphone.phone.apps;

import java.util.function.IntConsumer;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.ItemIcon;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** What the screens of DynaBank and the Shop share: number boxes, the pad under them, the words for "no server". */
abstract class MoneyApp extends App {
	static final int PAD_KEY_H = 15, PAD_STEP = 17, PAD_H = 4 * PAD_STEP - 2;

	/** True when the account can be shown; else the reason has been drawn. */
	protected final boolean ready(Gfx g) {
		if (!phone.host.serverHasMod()) {
			empty(g, "cloud", "No bank here", "This server does not have Pocket Phone, so there is no bank and no shop.");
			return false;
		}
		if (!phone.bank.synced()) {
			empty(g, "hourglass", "Opening your account..", null);
			return false;
		}
		return true;
	}

	/**
	 * A box that holds a number: a small heading, the number, a line below it. The chosen box has
	 * a rim in the accent colour; the pad types into it.
	 *
	 * @param money 'd' for an emerald before the heading, 'c' for a gold nugget, anything else for none
	 */
	protected final void box(Gfx g, int mx, int my, int x, int y, int w, int h, char money, String head, long value, String below, boolean chosen, Runnable choose) {
		if (chosen) Draw.round(g, x - 1, y - 1, w + 2, h + 2, 6, accent());
		Draw.round(g, x, y, w, h, 5, over(mx, my, x, y, w, h) && !chosen ? Theme.CARD_HI : Theme.CARD);
		int tx = x + 5;
		if (money == 'd') {
			ItemIcon.dollar(g, tx, y + 4);
			tx += ItemIcon.MONEY + 2;
		} else if (money == 'c') {
			ItemIcon.coin(g, tx, y + 4);
			tx += ItemIcon.MONEY + 2;
		}
		g.text(head, tx, y + 4, Theme.DIM);
		String n = String.valueOf(value);
		int scale = g.textWidth(n) * 2 <= w - 10 ? 2 : 1;
		g.textScaled(n, x + 5, y + (scale == 2 ? 14 : 18), scale, value > 0 ? Theme.TEXT : Theme.SUB);
		if (below != null) g.text(Draw.fit(g, below, w - 8), x + 5, y + h - 10, Theme.SUB);
		hit(x, y, w, h, () -> {
			phone.click();
			choose.run();
		});
	}

	/** The keys 1 to 9, C, 0 and erase, three in a row, from {@code y} down; {@link #PAD_H} high. */
	protected final void pad(Gfx g, int mx, int my, int y, IntConsumer digit, Runnable erase, Runnable clear) {
		String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "<"};
		int kw = (Phone.W - 10 - 2 * 3) / 3;
		for (int i = 0; i < keys.length; i++) {
			int x = 5 + (i % 3) * (kw + 3), ky = y + (i / 3) * PAD_STEP;
			String k = keys[i];
			button(g, mx, my, x, ky, kw, PAD_KEY_H, k, Theme.CARD_HI, Theme.TEXT, () -> {
				if (k.equals("C")) clear.run();
				else if (k.equals("<")) erase.run();
				else digit.accept(k.charAt(0) - '0');
			});
		}
	}

	/** A number with one more digit at its end, kept at or under {@code max}. */
	protected static long add(long value, int digit, long max) {
		long v = value * 10 + digit;
		return v > max ? max : v;
	}

	/** A line "Your account" with both sums at the right. */
	protected final void account(Gfx g, int y, int color) {
		g.text("Account", 8, y, Theme.SUB);
		both(g, phone.bank.dollars(), phone.bank.coins(), Phone.W - 8, y, color);
	}

	/** Dollars and coins, both always, with their little pictures; the right end at {@code right}. */
	protected static void both(Gfx g, long d, long c, int right, int y, int color) {
		String cs = String.valueOf(c), ds = String.valueOf(d);
		int x = right - g.textWidth(cs);
		g.text(cs, x, y, color);
		x -= ItemIcon.MONEY + 2;
		ItemIcon.coin(g, x, y);
		x -= 5 + g.textWidth(ds);
		g.text(ds, x, y, color);
		ItemIcon.dollar(g, x - ItemIcon.MONEY - 2, y);
	}
}

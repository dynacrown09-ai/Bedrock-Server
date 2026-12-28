package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** XP Calculator: how much experience lies between two levels, and what it takes to collect it. */
public final class XpApp extends App {
	public static final int MAX_LEVEL = 200;
	/** A Bottle o' Enchanting gives 3 to 11 points. */
	public static final int BOTTLE_AVERAGE = 7;
	/** Zombies, skeletons, creepers and most other monsters give 5 points. */
	public static final int MONSTER = 5;

	private int from;
	private int to = 30;

	@Override
	public String title() {
		return "XP Calculator";
	}

	/** Experience points needed to reach a level from nothing (the game's own three formulas). */
	public static long pointsAt(int level) {
		if (level <= 0) return 0;
		if (level <= 16) return (long) level * level + 6L * level;
		if (level <= 31) return Math.round(2.5 * level * level - 40.5 * level + 360);
		return Math.round(4.5 * level * level - 162.5 * level + 2220);
	}

	public static long between(int fromLevel, int toLevel) {
		return Math.max(0, pointsAt(toLevel) - pointsAt(fromLevel));
	}

	public static long bottles(long points) {
		return (points + BOTTLE_AVERAGE - 1) / BOTTLE_AVERAGE;
	}

	public void set(int fromLevel, int toLevel) {
		from = Math.max(0, Math.min(MAX_LEVEL, fromLevel));
		to = Math.max(0, Math.min(MAX_LEVEL, toLevel));
	}

	private int stepper(Gfx g, int mx, int my, int y, String label, int value, java.util.function.IntConsumer change) {
		g.text(label, 8, y, Theme.SUB);
		y += 11;
		int[] steps = {-5, -1, 1, 5};
		int[] xs = {5, 26, 84, 105};
		for (int i = 0; i < 4; i++) {
			int d = steps[i];
			button(g, mx, my, xs[i], y, 17, 16, (d > 0 ? "+" : "") + d, Theme.CARD_HI, Theme.TEXT, () -> change.accept(d));
		}
		String v = String.valueOf(value);
		g.textScaled(v, (Phone.W - g.textWidth(v) * 2) / 2 + 1, y + 1, 2, Theme.TEXT);
		return y + 22;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 5;
		y = stepper(g, mx, my, y, "Your level now", from, d -> set(from + d, to));
		y = stepper(g, mx, my, y, "The level you want", to, d -> set(from, to + d));

		long need = between(from, to);
		Draw.round(g, 5, y, Phone.W - 10, 30, 6, Theme.CARD);
		if (to <= from) {
			Draw.textC(g, "You are there already.", Phone.W / 2, y + 11, Theme.GREEN);
		} else {
			g.text("POINTS NEEDED", 11, y + 4, Theme.DIM);
			g.textScaled(String.valueOf(need), 11, y + 14, 2, 0xFF9BE15D);
		}
		y += 35;

		if (to > from) {
			long b = bottles(need);
			String[][] rows = {
				{"Bottles", "about " + b},
				{"that is", b / 64 + " stacks + " + b % 64},
				{"Monsters", "about " + (need + MONSTER - 1) / MONSTER},
			};
			Draw.round(g, 5, y, Phone.W - 10, rows.length * 12 + 6, 6, Theme.CARD);
			for (int i = 0; i < rows.length; i++) {
				g.text(rows[i][0], 11, y + 5 + i * 12, Theme.SUB);
				Draw.textR(g, rows[i][1], Phone.W - 11, y + 5 + i * 12, Theme.TEXT);
			}
			y += rows.length * 12 + 11;
		}
		for (String l : Draw.wrap(g, "A level 30 enchantment costs 3 levels. Getting back from 27 to 30 takes " + between(27, 30) + " points.", Phone.W - 16)) {
			if (y + 9 > Phone.BOTTOM) break;
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
	}
}

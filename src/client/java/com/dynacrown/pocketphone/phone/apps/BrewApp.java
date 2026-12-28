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

/** Brewing Guide: what goes into every potion, how long it lasts, and what can be done to it afterwards. */
public final class BrewApp extends App {
	/**
	 * @param from     what the ingredient goes into; "Awkward potion" for most
	 * @param time     how long it lasts, or "at once"
	 * @param longer   with redstone, or null when redstone does nothing
	 * @param stronger with glowstone (level II), or null when glowstone does nothing
	 */
	public record Potion(String name, String ingredient, String from, String does, String time, String longer, String stronger, int color) {
	}

	private static final String AWKWARD = "Awkward potion";

	public static final List<Potion> POTIONS = List.of(
		new Potion("Healing", "Glistering melon slice", AWKWARD, "Gives back 2 hearts.", "at once", null, "4 hearts", 0xFFF82423),
		new Potion("Regeneration", "Ghast tear", AWKWARD, "Heals half a heart every 2.5 seconds.", "0:45", "1:30", "0:22, twice as fast", 0xFFCD5CAB),
		new Potion("Strength", "Blaze powder", AWKWARD, "Hits 1.5 hearts harder.", "3:00", "8:00", "1:30, 3 hearts harder", 0xFFFFC700),
		new Potion("Swiftness", "Sugar", AWKWARD, "Walk a fifth faster.", "3:00", "8:00", "1:30, two fifths faster", 0xFF33EBFF),
		new Potion("Fire Resistance", "Magma cream", AWKWARD, "Fire and lava do not hurt.", "3:00", "8:00", null, 0xFFFF9900),
		new Potion("Night Vision", "Golden carrot", AWKWARD, "See in the dark and under water.", "3:00", "8:00", null, 0xFFC2FF66),
		new Potion("Invisibility", "Fermented spider eye", "Night Vision potion", "You cannot be seen; armour still can.", "3:00", "8:00", null, 0xFFF6F6F6),
		new Potion("Water Breathing", "Pufferfish", AWKWARD, "No drowning.", "3:00", "8:00", null, 0xFF98DAC0),
		new Potion("Leaping", "Rabbit's foot", AWKWARD, "Jump half a block higher.", "3:00", "8:00", "1:30, over a block higher", 0xFFFDFF84),
		new Potion("Slow Falling", "Phantom membrane", AWKWARD, "Fall slowly and take no fall damage.", "1:30", "4:00", null, 0xFFF3CFB9),
		new Potion("Turtle Master", "Turtle shell", AWKWARD, "Much slower, but takes far less damage.", "0:20", "0:40", "0:20, stronger both ways", 0xFF8D82E6),
		new Potion("Poison", "Spider eye", AWKWARD, "Hurts down to half a heart, never kills.", "0:45", "1:30", "0:21, twice as fast", 0xFF87A363),
		new Potion("Weakness", "Fermented spider eye", "Water bottle", "Hits 2 hearts softer. Cures zombie villagers with a golden apple.", "1:30", "4:00", null, 0xFF484D48),
		new Potion("Slowness", "Fermented spider eye", "Swiftness or Leaping potion", "Walk slower.", "1:30", "4:00", "0:20, far slower still", 0xFF8BAFE0),
		new Potion("Harming", "Fermented spider eye", "Healing or Poison potion", "Takes 3 hearts.", "at once", null, "6 hearts", 0xFFA9656A),
		new Potion("Wind Charging", "Breeze rod", AWKWARD, "A burst of wind when you die.", "3:00", null, null, 0xFFBDC9FF),
		new Potion("Weaving", "Cobweb", AWKWARD, "Leaves cobwebs when you die.", "3:00", null, null, 0xFF78695A),
		new Potion("Oozing", "Slime block", AWKWARD, "Two slimes appear when you die.", "3:00", null, null, 0xFF99FFA3),
		new Potion("Infestation", "Stone", AWKWARD, "Silverfish may appear when you are hurt.", "3:00", null, null, 0xFF8C9B8C)
	);

	private final Scroller scroll = new Scroller();
	private final Scroller detail = new Scroller();
	private Potion open;

	@Override
	public String title() {
		return open == null ? "Brewing Guide" : open.name();
	}

	public static Potion find(String name) {
		for (Potion p : POTIONS) {
			if (p.name().equals(name)) return p;
		}
		return null;
	}

	/** The steps from a water bottle to this potion, in order. */
	public static List<String> steps(Potion p) {
		List<String> out = new ArrayList<>();
		out.add("Put blaze powder in the stand as fuel, and water bottles below.");
		if (p.from().equals(AWKWARD)) {
			out.add("Add nether wart: Awkward potion.");
		} else if (!p.from().equals("Water bottle")) {
			out.add("Brew a " + p.from() + " first.");
		}
		out.add("Add " + lower(p.ingredient()) + ": Potion of " + p.name() + ".");
		return out;
	}

	private static String lower(String s) {
		return s.substring(0, 1).toLowerCase() + s.substring(1);
	}

	public void show(Potion p) {
		open = p;
		detail.toTop();
	}

	@Override
	public boolean back() {
		if (open == null) return false;
		open = null;
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		Scroller s = open == null ? scroll : detail;
		s.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 4 - s.off;
		int begin = y;
		if (open == null) {
			for (Potion p : POTIONS) {
				if (y + 22 > top && y < top + vh) {
					if (over(mx, my, 0, y, Phone.W, 22)) g.fill(0, y, Phone.W, 22, Theme.CARD);
					bottle(g, 8, y + 4, p.color());
					g.text(Draw.fit(g, p.name(), Phone.W - 30), 24, y + 3, Theme.TEXT);
					g.text(Draw.fit(g, p.ingredient(), Phone.W - 30), 24, y + 12, Theme.SUB);
					g.fill(24, y + 21, Phone.W - 24, 1, Theme.LINE);
					hit(0, y, Phone.W, 22, () -> {
						phone.click();
						show(p);
					});
				}
				y += 22;
			}
		} else {
			Potion p = open;
			List<String> does = Draw.wrap(g, p.does(), Phone.W - 44);
			Draw.round(g, 5, y, Phone.W - 10, Math.max(30, does.size() * 10 + 9), 6, Theme.CARD);
			bottle(g, 12, y + 8, p.color());
			int ty = y + 5;
			for (String l : does) {
				g.text(l, 30, ty, Theme.TEXT);
				ty += 10;
			}
			y = Math.max(y + 34, ty + 6);
			y = head(g, "HOW TO BREW IT", y);
			List<String> steps = steps(p);
			for (int i = 0; i < steps.size(); i++) {
				g.text((i + 1) + ".", 8, y, Theme.SUB);
				for (String l : Draw.wrap(g, steps.get(i), Phone.W - 30)) {
					g.text(l, 22, y, Theme.TEXT);
					y += 10;
				}
				y += 2;
			}
			y += 3;
			y = head(g, "LASTS", y);
			y = row(g, "As brewed", p.time(), y);
			y = row(g, "+ redstone", p.longer() == null ? "no change" : p.longer(), y);
			y = row(g, "+ glowstone", p.stronger() == null ? "no change" : p.stronger(), y);
			y += 3;
			y = head(g, "AFTERWARDS", y);
			for (String l : Draw.wrap(g, "Gunpowder makes it a splash potion to throw. Dragon's breath turns a splash potion into one that lingers as a cloud.", Phone.W - 16)) {
				g.text(l, 8, y, Theme.SUB);
				y += 10;
			}
		}
		unclip(g);
		s.content(y - begin + 8);
		s.bar(g, Phone.W);
	}

	private static int head(Gfx g, String text, int y) {
		g.text(text, 8, y, Theme.DIM);
		return y + 11;
	}

	private static int row(Gfx g, String left, String right, int y) {
		g.text(left, 8, y, Theme.SUB);
		List<String> lines = Draw.wrap(g, right, Phone.W - 16 - g.textWidth(left) - 6);
		for (String l : lines) {
			Draw.textR(g, l, Phone.W - 8, y, Theme.TEXT);
			y += 10;
		}
		return y + 1;
	}

	private static void bottle(Gfx g, int x, int y, int color) {
		g.fill(x + 4, y, 4, 2, 0xFFB8875A);
		g.fill(x + 4, y + 2, 4, 3, 0xFFDDE6F0);
		g.fill(x + 2, y + 5, 8, 1, 0xFFDDE6F0);
		g.fill(x + 1, y + 6, 10, 7, 0xFFDDE6F0);
		g.fill(x + 2, y + 13, 8, 1, 0xFFDDE6F0);
		g.fill(x + 2, y + 8, 8, 5, color);
	}

	@Override
	public void scroll(int x, int y, double amount) {
		(open == null ? scroll : detail).wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		(open == null ? scroll : detail).drag(dy);
	}
}

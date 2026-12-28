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

/** Converter: items into stacks, chests and shulker boxes, and places between the Overworld and the Nether. */
public final class ConvertApp extends App {
	private static final String[] TABS = {"Items", "Portal"};
	private static final int[] STACKS = {64, 16};
	private int tab;
	private long items;
	private int stack;

	@Override
	public String title() {
		return "Converter";
	}

	/** {full, left over}: how many times {@code size} goes into {@code n}. */
	public static long[] split(long n, long size) {
		return new long[] {n / size, n % size};
	}

	/** The Nether block that lies under an Overworld place: both numbers divided by eight, rounded down. */
	public static int[] toNether(double x, double z) {
		return new int[] {(int) Math.floor(x / 8), (int) Math.floor(z / 8)};
	}

	public static int[] toOverworld(double x, double z) {
		return new int[] {(int) Math.floor(x) * 8, (int) Math.floor(z) * 8};
	}

	public long items() {
		return items;
	}

	public void showTab(int t) {
		tab = Math.max(0, Math.min(TABS.length - 1, t));
	}

	private void digit(int d) {
		if (items < 100_000_000L) items = items * 10 + d;
	}

	@Override
	public boolean typed(String s) {
		if (tab != 0) return false;
		boolean any = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= '0' && c <= '9') {
				digit(c - '0');
				any = true;
			}
		}
		return any;
	}

	@Override
	public boolean key(Key k) {
		if (tab == 0 && (k == Key.BACKSPACE || k == Key.DELETE)) {
			items = k == Key.DELETE ? 0 : items / 10;
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 4;
		int tw = (Phone.W - 10 - 4) / 2;
		for (int i = 0; i < TABS.length; i++) {
			int x = 5 + i * (tw + 4);
			boolean on = tab == i;
			Draw.round(g, x, y, tw, 14, 5, on ? accent() : over(mx, my, x, y, tw, 14) ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, TABS[i], x + tw / 2 + 1, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, tw, 14, () -> {
				phone.click();
				tab = idx;
			});
		}
		y += 19;
		if (tab == 0) items(g, mx, my, y);
		else portal(g, y);
	}

	private void items(Gfx g, int mx, int my, int y) {
		Draw.round(g, 5, y, Phone.W - 10, 26, 6, Theme.CARD);
		g.text("ITEMS", 11, y + 4, Theme.DIM);
		String n = String.valueOf(items);
		g.textScaled(n, Phone.W - 11 - g.textWidth(n) * 2, y + 8, 2, Theme.TEXT);
		y += 30;

		g.text("A stack holds", 8, y + 3, Theme.SUB);
		for (int i = 0; i < STACKS.length; i++) {
			int x = 84 + i * 20;
			boolean on = stack == i;
			Draw.round(g, x, y, 18, 13, 5, on ? accent() : Theme.CARD);
			Draw.textC(g, String.valueOf(STACKS[i]), x + 10, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, 18, 13, () -> {
				phone.click();
				stack = idx;
			});
		}
		y += 17;

		long size = STACKS[stack];
		long[] st = split(items, size);
		long[] box = split(items, size * 27);
		long[] dbl = split(items, size * 54);
		String[][] rows = {
			{"Stacks", st[0] + " + " + st[1]},
			{"Shulkers", box[0] + " + " + (box[1] + size - 1) / size + " st"},
			{"Big chests", dbl[0] + " + " + (dbl[1] + size - 1) / size + " st"},
		};
		Draw.round(g, 5, y, Phone.W - 10, rows.length * 12 + 6, 6, Theme.CARD);
		for (int i = 0; i < rows.length; i++) {
			g.text(rows[i][0], 11, y + 5 + i * 12, Theme.SUB);
			Draw.textR(g, Draw.fit(g, rows[i][1], Phone.W - 26 - g.textWidth(rows[i][0])), Phone.W - 11, y + 5 + i * 12, Theme.TEXT);
		}
		y += rows.length * 12 + 10;

		// The pad, for when there is no keyboard at hand.
		String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "<"};
		int kw = (Phone.W - 10 - 2 * 3) / 3;
		for (int i = 0; i < keys.length; i++) {
			int x = 5 + (i % 3) * (kw + 3), ky = y + (i / 3) * 17;
			String k = keys[i];
			button(g, mx, my, x, ky, kw, 15, k, Theme.CARD_HI, Theme.TEXT, () -> {
				if (k.equals("C")) items = 0;
				else if (k.equals("<")) items /= 10;
				else digit(k.charAt(0) - '0');
			});
		}
	}

	private void portal(Gfx g, int y) {
		Host h = phone.host;
		String dim = h.dimension();
		boolean over = "minecraft:overworld".equals(dim), nether = "minecraft:the_nether".equals(dim);
		if (!over && !nether) {
			for (String l : Draw.wrap(g, "Portals link only the Overworld and the Nether. Come back from one of them.", Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, y + 20, Theme.SUB);
				y += 10;
			}
			return;
		}
		int hx = (int) Math.floor(h.x()), hz = (int) Math.floor(h.z());
		int[] other = over ? toNether(h.x(), h.z()) : toOverworld(h.x(), h.z());
		String[] names = {over ? "Overworld" : "Nether", over ? "Nether" : "Overworld"};
		int[][] at = {{hx, hz}, other};
		for (int i = 0; i < 2; i++) {
			Draw.round(g, 5, y, Phone.W - 10, 40, 6, Theme.CARD);
			g.text(names[i].toUpperCase(), 11, y + 4, Theme.DIM);
			Draw.textR(g, i == 0 ? "here" : "matches", Phone.W - 11, y + 4, i == 0 ? Theme.GREEN : Theme.SUB);
			g.text("X", 11, y + 16, Theme.SUB);
			g.textScaled(String.valueOf(at[i][0]), 22, y + 13, 1, Theme.TEXT);
			g.text("Z", 11, y + 27, Theme.SUB);
			g.text(String.valueOf(at[i][1]), 22, y + 27, Theme.TEXT);
			y += 45;
		}
		String tip = over
			? "Build the Nether side of your portal at the lower pair and the two will link."
			: "A portal built here comes out at the lower pair in the Overworld.";
		for (String l : Draw.wrap(g, tip + " One block in the Nether is eight in the Overworld.", Phone.W - 16)) {
			if (y + 9 > Phone.BOTTOM) break;
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
	}
}

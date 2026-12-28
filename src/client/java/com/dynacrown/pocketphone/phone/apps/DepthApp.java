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

/** Depth Gauge: the height you stand at, and how far each ore's best level is from there. */
public final class DepthApp extends App {
	/**
	 * @param best the level where the ore is most common
	 * @param low  lowest level it is found at
	 * @param high highest level it is found at
	 * @param even true when it is as common at every level between the two, so there is no best one
	 */
	public record Ore(String name, int best, int low, int high, boolean even, int color, String dim) {
		public boolean foundAt(int y) {
			return y >= low && y <= high;
		}
	}

	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";

	/** Where ores generate since the world got deeper (1.18). Emerald only under mountains. */
	public static final List<Ore> ORES = List.of(
		new Ore("Emerald", 232, -16, 320, false, 0xFF3CCB7F, OVERWORLD),
		new Ore("Coal", 96, 0, 256, false, 0xFF5B6475, OVERWORLD),
		new Ore("Copper", 48, -16, 112, false, 0xFFE0834A, OVERWORLD),
		new Ore("Iron", 16, -64, 72, false, 0xFFD8B49A, OVERWORLD),
		new Ore("Lapis", 0, -64, 64, false, 0xFF3D6BFF, OVERWORLD),
		new Ore("Gold", -16, -64, 32, false, 0xFFFFC83D, OVERWORLD),
		new Ore("Redstone", -59, -64, 16, false, 0xFFE5484D, OVERWORLD),
		new Ore("Diamond", -59, -64, 16, false, 0xFF5ED4F5, OVERWORLD),
		new Ore("Quartz", 64, 10, 117, true, 0xFFF1F3F7, NETHER),
		new Ore("Nether gold", 64, 10, 117, true, 0xFFFFC83D, NETHER),
		new Ore("Ancient debris", 15, 8, 119, false, 0xFF9A6B5B, NETHER)
	);

	@Override
	public String title() {
		return "Depth Gauge";
	}

	public static List<Ore> oresOf(String dimension) {
		List<Ore> out = new ArrayList<>();
		for (Ore o : ORES) {
			if (o.dim().equals(dimension)) out.add(o);
		}
		return out;
	}

	/** "here", "12 up" or "130 down": the way from a height to the ore's best level (or into its range). */
	public static String way(Ore o, int y) {
		if (o.even() && o.foundAt(y)) return "here";
		int target = !o.even() ? o.best() : y < o.low() ? o.low() : o.high();
		int d = target - y;
		return d == 0 ? "here" : Math.abs(d) + (d > 0 ? " up" : " down");
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		int level = (int) Math.floor(h.y());
		List<Ore> ores = oresOf(h.dimension());
		int y = Phone.TOP + 5;

		Draw.round(g, 5, y, Phone.W - 10, 36, 6, Theme.CARD);
		g.text("HEIGHT", 11, y + 4, Theme.DIM);
		g.textScaled("Y " + level, 11, y + 15, 2, Theme.TEXT);
		Draw.textR(g, Ui.dimName(h.dimension()), Phone.W - 11, y + 4, Theme.SUB);
		y += 41;

		if (ores.isEmpty()) {
			for (String l : Draw.wrap(g, "There are no ores to dig for in this dimension.", Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, y + 8, Theme.SUB);
				y += 10;
			}
			return;
		}
		g.text("ORE", 8, y, Theme.DIM);
		Draw.textR(g, "BEST", 80, y, Theme.DIM);
		Draw.textR(g, "GO", Phone.W - 8, y, Theme.DIM);
		y += 11;
		for (Ore o : ores) {
			boolean here = o.foundAt(level);
			Draw.round(g, 5, y, Phone.W - 10, 13, 4, here ? Theme.CARD : Theme.BG);
			g.fill(7, y + 4, 4, 5, o.color());
			g.text(Draw.fit(g, o.name(), 46), 13, y + 3, here ? Theme.TEXT : Theme.SUB);
			Draw.textR(g, o.even() ? "any" : String.valueOf(o.best()), 80, y + 3, here ? Theme.TEXT : Theme.SUB);
			String way = way(o, level);
			Draw.textR(g, way, Phone.W - 8, y + 3, way.equals("here") ? Theme.GREEN : here ? Theme.TEXT : Theme.DIM);
			y += 14;
		}
		y += 3;
		String note = OVERWORLD.equals(h.dimension())
			? "Bright rows can be found at your height. Emerald only under mountains; iron also high in them."
			: "Bright rows can be found at your height.";
		for (String l : Draw.wrap(g, note, Phone.W - 16)) {
			if (y + 9 > Phone.BOTTOM) break;
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
	}
}

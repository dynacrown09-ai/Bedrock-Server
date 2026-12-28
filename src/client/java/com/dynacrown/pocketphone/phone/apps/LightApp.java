package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Light Meter: the light at the player's feet, and whether monsters can spawn there. */
public final class LightApp extends App {
	public static final int SAFE = 0;
	/** Lit by the sky only: safe now, not after dark. */
	public static final int SAFE_BY_DAY = 1;
	public static final int SPAWNS = 2;
	public static final int UNKNOWN = 3;

	@Override
	public String title() {
		return "Light Meter";
	}

	/**
	 * The Overworld rule: monsters need block light 0, and it must be dark as well, which it is
	 * under a roof (sky light 7 or less), at night and in a thunderstorm. The Nether and the End
	 * have their own rules, so no verdict is given there.
	 */
	public static int verdict(int block, int sky, boolean night, boolean thunder, String dimension) {
		if (block < 0 || sky < 0 || !"minecraft:overworld".equals(dimension)) return UNKNOWN;
		if (block > 0) return SAFE;
		if (sky <= 7 || night || thunder) return SPAWNS;
		return SAFE_BY_DAY;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		int block = h.blockLight(), sky = h.skyLight();
		int v = verdict(block, sky, phone.night(), h.thundering(), h.dimension());
		int color = v == SAFE ? Theme.GREEN : v == SAFE_BY_DAY ? Theme.YELLOW : v == SPAWNS ? Theme.RED : Theme.SUB;
		int y = Phone.TOP + 5;

		// The reading.
		Draw.round(g, 5, y, Phone.W - 10, 58, 6, Theme.CARD);
		g.text("BLOCK LIGHT", 11, y + 5, Theme.DIM);
		String num = block < 0 ? "--" : String.valueOf(block);
		g.textScaled(num, 11, y + 16, 3, block < 0 ? Theme.SUB : Theme.TEXT);
		g.text("of 15", 13 + g.textWidth(num) * 3, y + 30, Theme.SUB);
		BigIcon.draw(g, "light", Phone.W - 26, y + 22, 2, block > 0 ? Theme.YELLOW : Theme.DIM);
		int seg = (Phone.W - 22) / 16;
		for (int i = 0; i < 16; i++) {
			boolean lit = block >= 0 && i <= block;
			g.fill(11 + i * seg, y + 46, seg - 1, 6, lit ? (i == 0 ? Theme.RED : Draw.mix(Theme.ORANGE, Theme.YELLOW, i / 15f)) : Theme.CARD_HI);
		}
		y += 63;

		// The verdict.
		String head = switch (v) {
			case SAFE -> "SAFE";
			case SAFE_BY_DAY -> "SAFE FOR NOW";
			case SPAWNS -> "MONSTERS CAN SPAWN";
			default -> "NO VERDICT";
		};
		String body = switch (v) {
			case SAFE -> "Nothing can spawn here.";
			case SAFE_BY_DAY -> "Lit by the sky only. Add a torch before night.";
			case SPAWNS -> "Too dark here. Place a torch.";
			default -> block < 0 ? "No reading right now." : "Other rules apply in this dimension.";
		};
		var lines = Draw.wrap(g, body, Phone.W - 26);
		int vh = 17 + lines.size() * 10;
		Draw.round(g, 5, y, Phone.W - 10, vh, 6, Theme.CARD);
		Draw.round(g, 5, y, 4, vh, 2, color);
		g.text(Draw.fit(g, head, Phone.W - 24), 14, y + 5, color);
		int ty = y + 15;
		for (String l : lines) {
			g.text(l, 14, ty, Theme.TEXT);
			ty += 10;
		}
		y += vh + 5;

		// The rest of what is known about the spot.
		String[][] rows = {
			{"Sky light", sky < 0 ? "--" : sky + " of 15"},
			{"Time", phone.night() ? "Night" : "Day"},
			{"Biome", h.biome().isEmpty() ? "--" : h.biome()},
			{"Place", Ui.dimName(h.dimension())},
		};
		Draw.round(g, 5, y, Phone.W - 10, rows.length * 13 + 5, 6, Theme.CARD);
		for (int i = 0; i < rows.length; i++) {
			int ry = y + 5 + i * 13;
			g.text(rows[i][0], 11, ry, Theme.SUB);
			Draw.textR(g, Draw.fit(g, rows[i][1], Phone.W - 26 - g.textWidth(rows[i][0])), Phone.W - 11, ry, Theme.TEXT);
		}
	}
}

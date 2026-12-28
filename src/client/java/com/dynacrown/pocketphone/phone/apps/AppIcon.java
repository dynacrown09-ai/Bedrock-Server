package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.DynaBookIcon;
import com.dynacrown.pocketphone.phone.DynaStoreIcon;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.GptIcon;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Draws an app's icon. Most apps are a white glyph on a coloured square; a few have a picture of
 * their own instead (26x26 pixels, made from the files in art/).
 */
final class AppIcon {
	static final int SIZE = 26;

	private AppIcon() {
	}

	/** The app's own picture, or null when it is drawn as a glyph. */
	static int[] picture(String icon) {
		return switch (icon) {
			case "dynabook" -> DynaBookIcon.PIXELS;
			case "dynastore" -> DynaStoreIcon.PIXELS;
			case "chatgpt" -> GptIcon.PIXELS;
			default -> null;
		};
	}

	/** The icon at home-screen size, 26x26. */
	static void draw(Gfx g, String icon, int x, int y, int top, int bottom, boolean hot) {
		int[] px = picture(icon);
		if (px != null) {
			Draw.sprite(g, px, SIZE, SIZE, x, y);
			if (hot) Draw.round(g, x, y, SIZE, SIZE, 7, 0x30FFFFFF);
		} else {
			Draw.roundGradient(g, x, y, SIZE, SIZE, 7, hot ? Draw.lighten(top, 0.18f) : top, hot ? Draw.lighten(bottom, 0.18f) : bottom);
			Icons.draw(g, icon, x + (SIZE - 14) / 2, y + (SIZE - 14) / 2, Theme.WHITE, Draw.darken(bottom, 0.35f));
		}
	}

	/** The icon large, for an app's page in the store: fills about 48x48 from (x, y). */
	static void drawBig(Gfx g, String icon, int x, int y, int top, int bottom) {
		int[] px = picture(icon);
		if (px != null) {
			// Twice the size; the rounded corners stay see-through.
			for (int row = 0; row < SIZE; row++) {
				int col = 0;
				while (col < SIZE) {
					int c = px[row * SIZE + col];
					int start = col;
					while (col < SIZE && px[row * SIZE + col] == c) col++;
					if (c >>> 24 != 0) g.fill(x - 2 + start * 2, y - 2 + row * 2, (col - start) * 2, 2, c);
				}
			}
		} else {
			Draw.roundGradient(g, x, y, 48, 48, 9, top, bottom);
			BigIcon.draw(g, icon, x + 24, y + 24, 3, Theme.WHITE);
		}
	}
}

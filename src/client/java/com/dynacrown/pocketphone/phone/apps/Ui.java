package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Small drawing helpers shared by the apps. */
final class Ui {
	private static final int[] AVATAR = {0xFF3D8BFF, 0xFF2FBF6B, 0xFF9B6BFF, 0xFFF0508F, 0xFFFF8B3D, 0xFF1FB8B0, 0xFFE5484D, 0xFFB8A21F};

	private Ui() {
	}

	/**
	 * A player's picture: the face of their skin, as Dyna Cloud has it; while that is not known, a
	 * round one with the first letter of the name.
	 */
	static void avatar(Gfx g, Phone phone, String id, String name, int cx, int cy, int r) {
		int[] face = phone.cloud.face(id);
		if (face == null) {
			avatar(g, name, cx, cy, r);
			return;
		}
		// Whole multiples of the 8 pixels where there is room for them: they stay square.
		int size = r >= 12 ? 24 : r >= 7 ? 16 : 12;
		face(g, face, cx - size / 2, cy - size / 2, size);
	}

	/** Draws a face of 8 by 8 pixels into a square of {@code size}, its corners taken off. */
	static void face(Gfx g, int[] face, int x, int y, int size) {
		int n = Protocol.FACE_SIZE;
		for (int row = 0; row < n; row++) {
			int y0 = y + row * size / n, y1 = y + (row + 1) * size / n;
			int start = 0;
			for (int col = 1; col <= n; col++) {
				if (col < n && face[row * n + col] == face[row * n + start]) continue;
				g.fill(x + start * size / n, y0, col * size / n - start * size / n, y1 - y0, face[row * n + start] | 0xFF000000);
				start = col;
			}
		}
	}

	/** Round avatar with the first letter of the name, coloured by the name. */
	static void avatar(Gfx g, String name, int cx, int cy, int r) {
		int c = AVATAR[Math.floorMod(name.hashCode(), AVATAR.length)];
		Draw.circle(g, cx, cy, r, c);
		String s = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
		g.text(s, cx - g.textWidth(s) / 2 + 1, cy - 3, Theme.WHITE);
	}

	/** "now", "5m", "3h", "2d" for a past time in milliseconds. */
	static String ago(long now, long then) {
		long s = Math.max(0, (now - then) / 1000);
		if (s < 60) return "now";
		if (s < 3600) return s / 60 + "m";
		if (s < 86400) return s / 3600 + "h";
		return s / 86400 + "d";
	}

	static String dimName(String id) {
		return switch (id) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "The End";
			default -> {
				int i = id.indexOf(':');
				yield i >= 0 ? id.substring(i + 1) : id;
			}
		};
	}

	/** Compass point for a Minecraft yaw. */
	static String facing(float yaw) {
		String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
		int i = Math.floorMod(Math.round(yaw / 45f), 8);
		return names[i];
	}

	/** Switch with a sliding knob. */
	static void toggle(Gfx g, int x, int y, boolean on, int accent) {
		Draw.round(g, x, y, 18, 10, 5, on ? accent : Theme.CARD_HI);
		Draw.circle(g, on ? x + 13 : x + 4, y + 5, 3, Theme.WHITE);
	}
}

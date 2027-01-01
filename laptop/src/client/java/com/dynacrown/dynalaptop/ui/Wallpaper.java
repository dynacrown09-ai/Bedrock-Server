package com.dynacrown.dynalaptop.ui;

/** The pictures behind the desktop, drawn from bands and blocks so that no picture file is needed. */
final class Wallpaper {
	static final String[] NAMES = {"Dusk", "Ocean", "Forest", "Nether", "Night", "Crown"};
	private static final int[][] SKY = {{0xFF2B1B4D, 0xFFF08A4B}, {0xFF0B2A5E, 0xFF39B6D8}, {0xFF0E3B2A, 0xFF8BD37A}, {0xFF2A0707, 0xFFD9542B}, {0xFF05060F, 0xFF1C2A5A}, {0xFF14151C, 0xFF30323F}};

	private Wallpaper() {
	}

	private static int mix(int a, int b, float t) {
		int out = 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			int x = (a >> shift) & 255, y = (b >> shift) & 255;
			out |= (Math.round(x + (y - x) * t) & 255) << shift;
		}
		return out;
	}

	/** A hill or a tree: rows that widen towards the ground. */
	private static void heap(Surface s, int cx, int ground, int half, int height, int colour, int left, int right) {
		int step = Math.max(1, height / 12);
		for (int y = 0; y < height; y += step) {
			int wide = Math.max(1, half * (y + step) / height);
			int x0 = Math.max(left, cx - wide), x1 = Math.min(right, cx + wide);
			if (x1 > x0) s.fill(x0, ground - height + y, x1 - x0, Math.min(step, height - y), colour);
		}
	}

	private static void disc(Surface s, int cx, int cy, int r, int colour) {
		for (int y = -r; y < r; y += Math.max(1, r / 6)) {
			int step = Math.max(1, r / 6), half = (int) Math.round(Math.sqrt(Math.max(0, r * r - (y + step / 2.0) * (y + step / 2.0))));
			if (half > 0) s.fill(cx - half, cy + y, half * 2, step, colour);
		}
	}

	static void draw(Surface s, int x, int y, int w, int h, int which, int accent) {
		which = Math.floorMod(which, NAMES.length);
		int band = h < 40 ? 2 : 4;
		for (int i = 0; i < h; i += band) s.fill(x, y + i, w, Math.min(band, h - i), mix(SKY[which][0], SKY[which][1], i / (float) Math.max(1, h - 1)));
		int ground = y + h, right = x + w;
		switch (which) {
			case 0 -> {
				disc(s, x + w * 7 / 10, y + h * 11 / 20, Math.max(2, h / 7), 0xFFFFD98A);
				heap(s, x + w / 4, ground, w / 3, h * 2 / 5, 0xFF3A2352, x, right);
				heap(s, x + w * 3 / 4, ground, w * 2 / 5, h / 3, 0xFF2A1840, x, right);
			}
			case 1 -> {
				disc(s, x + w / 5, y + h / 4, Math.max(2, h / 9), 0xFFFFF3B0);
				for (int i = 0; i < 5; i++) {
					int wy = y + h * (11 + i * 2) / 22;
					for (int wx = x + (i % 2) * w / 12; wx < right - w / 10; wx += w / 5) s.fill(wx, wy, Math.max(2, w / 10), Math.max(1, h / 60), 0x50FFFFFF);
				}
			}
			case 2 -> {
				for (int i = 0; i < 6; i++) heap(s, x + w * (1 + i * 2) / 12, ground, w / 11, h * (3 + (i * 7) % 4) / 9, i % 2 == 0 ? 0xFF0B2E1F : 0xFF14492F, x, right);
				s.fill(x, ground - Math.max(1, h / 14), w, Math.max(1, h / 14), 0xFF0A2417);
			}
			case 3 -> {
				for (int i = 0; i < 7; i++) {
					int bw = w / 7, bh = h * (2 + (i * 5) % 4) / 12;
					s.fill(x + i * bw, ground - bh, bw, bh, i % 2 == 0 ? 0xFF3B0D0D : 0xFF521313);
				}
				for (int i = 0; i < 6; i++) s.fill(x + w * (1 + i * 3) / 19, y + h * (1 + (i * 3) % 5) / 9, Math.max(1, w / 90), Math.max(1, w / 90), 0xFFFFC04A);
			}
			case 4 -> {
				for (int i = 0; i < 40; i++) {
					int sx = x + (i * 97 + 13) % Math.max(1, w - 1), sy = y + (i * 53 + 7) % Math.max(1, h * 3 / 4);
					s.fill(sx, sy, 1, 1, i % 3 == 0 ? 0xFFFFFFFF : 0xFF9FB4FF);
				}
				disc(s, x + w * 4 / 5, y + h / 4, Math.max(2, h / 8), 0xFFE9EDFF);
				heap(s, x + w / 3, ground, w / 2, h / 4, 0xFF0A0F26, x, right);
			}
			default -> {
				int scale = Math.max(1, h / 28);
				s.fill(x + w / 2 - 7 * scale, y + h / 2 - 7 * scale, 14 * scale, 14 * scale, (accent & 0xFFFFFF) | 0x30000000);
				Icons.draw(s, "crown", x + w / 2 - 6 * scale, y + h / 2 - 6 * scale, scale);
			}
		}
	}
}

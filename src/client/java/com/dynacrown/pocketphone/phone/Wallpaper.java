package com.dynacrown.pocketphone.phone;

/** Built-in wallpapers, drawn with code so the mod ships no image files for them. */
public final class Wallpaper {
	public static final String[] NAMES = {"Aurora", "Sunset", "Meadow", "Nether", "End", "Slate"};

	private Wallpaper() {
	}

	private static int rnd(int seed, int i) {
		int h = seed * 0x9E3779B1 + i * 0x85EBCA6B;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return h & 0x7FFFFFFF;
	}

	/** Draws wallpaper {@code idx} into the rectangle; scales its details to the rectangle size. */
	public static void draw(Gfx g, int idx, int x, int y, int w, int h) {
		idx = Math.floorMod(idx, NAMES.length);
		g.pushClip(x, y, w, h);
		boolean small = w < 60;
		int step = small ? 1 : 2;
		switch (idx) {
			case 0 -> {
				g.gradient(x, y, w, h, 0xFF071A33, 0xFF2A1458);
				stars(g, 11, small ? 8 : 34, x, y, w, h * 2 / 3, 0xFFFFFFFF);
				for (int i = 0; i < w; i += step) {
					double t = i / (double) w;
					int top = y + (int) (h * (0.30 + 0.07 * Math.sin(t * 6.3) + 0.03 * Math.sin(t * 17)));
					int len = (int) (h * (0.16 + 0.06 * Math.sin(t * 9 + 1)));
					g.gradient(x + i, top, step, len, 0x8833E6A0, 0x0033E6A0);
				}
				hills(g, x, y, w, h, 0.80, 0.05, 2.2, 0xFF0A1024, step);
			}
			case 1 -> {
				g.gradient(x, y, w, h * 3 / 5, 0xFF2B1B5E, 0xFFE8663D);
				g.gradient(x, y + h * 3 / 5, w, h - h * 3 / 5, 0xFFE8663D, 0xFFFFC46B);
				int r = Math.max(3, w / 7);
				Draw.circle(g, x + w / 2, y + h * 58 / 100, r, 0xFFFFE9A8);
				hills(g, x, y, w, h, 0.66, 0.05, 1.6, 0xFF7A2E4D, step);
				hills(g, x, y, w, h, 0.78, 0.06, 2.7, 0xFF3F1B3C, step);
			}
			case 2 -> {
				g.gradient(x, y, w, h, 0xFF4FA8F5, 0xFFBFE6FF);
				int u = Math.max(1, w / 42);
				cloud(g, x + w * 12 / 100, y + h * 16 / 100, u);
				cloud(g, x + w * 58 / 100, y + h * 30 / 100, u);
				hills(g, x, y, w, h, 0.66, 0.05, 1.3, 0xFF5DBB4F, step);
				hills(g, x, y, w, h, 0.76, 0.04, 2.4, 0xFF3F9A3C, step);
				g.fill(x, y + h * 90 / 100, w, h, 0xFF2F7F32);
			}
			case 3 -> {
				g.gradient(x, y, w, h, 0xFF1F0707, 0xFF6B1410);
				stars(g, 5, small ? 6 : 26, x, y, w, h, 0xFFFF8A3D);
				hills(g, x, y, w, h, 0.80, 0.06, 3.1, 0xFF2A0909, step);
				g.gradient(x, y + h * 92 / 100, w, h - h * 92 / 100, 0xFFFF7A1A, 0xFFFFC83D);
			}
			case 4 -> {
				g.gradient(x, y, w, h, 0xFF07040F, 0xFF241238);
				stars(g, 23, small ? 10 : 46, x, y, w, h, 0xFFD9B8FF);
				hills(g, x, y, w, h, 0.84, 0.03, 1.1, 0xFFD8D9A0, step);
				int u = Math.max(1, w / 30);
				g.fill(x + w * 30 / 100, y + h * 60 / 100, 2 * u, h, 0xFF120A1C);
				g.fill(x + w * 68 / 100, y + h * 68 / 100, 2 * u, h, 0xFF120A1C);
				hills(g, x, y, w, h, 0.84, 0.03, 1.1, 0xFFD8D9A0, step);
			}
			default -> {
				g.gradient(x, y, w, h, 0xFF2A2E36, 0xFF0D0F13);
				for (int i = -h; i < w; i += Math.max(6, w / 7)) {
					for (int k = 0; k < h; k += 2) {
						g.fill(x + i + k, y + k, 1, 1, 0x14FFFFFF);
					}
				}
			}
		}
		g.popClip();
	}

	private static void stars(Gfx g, int seed, int n, int x, int y, int w, int h, int c) {
		for (int i = 0; i < n; i++) {
			int sx = x + rnd(seed, i * 3) % Math.max(1, w);
			int sy = y + rnd(seed, i * 3 + 1) % Math.max(1, h);
			int a = 90 + rnd(seed, i * 3 + 2) % 160;
			g.fill(sx, sy, 1, 1, Draw.alpha(c, a));
		}
	}

	private static void hills(Gfx g, int x, int y, int w, int h, double base, double amp, double freq, int c, int step) {
		for (int i = 0; i < w; i += step) {
			double t = i / (double) w;
			int top = y + (int) (h * (base + amp * Math.sin(t * 6.283 * freq) + amp * 0.4 * Math.sin(t * 6.283 * freq * 2.7 + 1)));
			g.fill(x + i, top, step, y + h - top, c);
		}
	}

	private static void cloud(Gfx g, int x, int y, int u) {
		g.fill(x + 2 * u, y, 5 * u, 2 * u, 0xF0FFFFFF);
		g.fill(x, y + 2 * u, 10 * u, 2 * u, 0xF0FFFFFF);
	}
}

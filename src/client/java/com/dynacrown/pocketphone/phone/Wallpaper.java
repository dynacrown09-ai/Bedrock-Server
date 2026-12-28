package com.dynacrown.pocketphone.phone;

/** Built-in wallpapers, drawn with code so the mod ships no image files for them. */
public final class Wallpaper {
	public static final String[] NAMES = {"Aurora", "Sunset", "Meadow", "Nether", "End", "Slate", "Warp", "Neon", "Tunnel"};
	/** The first wallpaper that moves; this one and all after it are drawn in 3D and animated. */
	public static final int FIRST_LIVE = 6;
	/** What a new phone starts with: one that stands still, so an idle phone costs nothing to draw. */
	public static final int DEFAULT = 0;

	public static boolean live(int idx) {
		return Math.floorMod(idx, NAMES.length) >= FIRST_LIVE;
	}

	private Wallpaper() {
	}

	private static int rnd(int seed, int i) {
		int h = seed * 0x9E3779B1 + i * 0x85EBCA6B;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return h & 0x7FFFFFFF;
	}

	/**
	 * Draws wallpaper {@code idx} into the rectangle; scales its details to the rectangle size.
	 * {@code t} is a time in seconds that runs from 0 to 60 and starts again; only the moving
	 * wallpapers use it, and each of them repeats exactly after 60 seconds.
	 */
	public static void draw(Gfx g, int idx, int x, int y, int w, int h, double t) {
		idx = Math.floorMod(idx, NAMES.length);
		g.pushClip(x, y, w, h);
		boolean small = w < 60;
		int step = small ? 1 : 2;
		switch (idx) {
			case 0 -> {
				g.gradient(x, y, w, h, 0xFF071A33, 0xFF2A1458);
				stars(g, 11, small ? 8 : 34, x, y, w, h * 2 / 3, 0xFFFFFFFF);
				for (int i = 0; i < w; i += step) {
					double f = i / (double) w;
					int top = y + (int) (h * (0.30 + 0.07 * Math.sin(f * 6.3) + 0.03 * Math.sin(f * 17)));
					int len = (int) (h * (0.16 + 0.06 * Math.sin(f * 9 + 1)));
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
			case 6 -> warp(g, x, y, w, h, t, small);
			case 7 -> neon(g, x, y, w, h, t, small);
			case 8 -> tunnel(g, x, y, w, h, t, small);
			default -> {
				g.gradient(x, y, w, h, 0xFF2A2E36, 0xFF0D0F13);
				for (int i = -h; i < w; i += Math.max(6, w / 7)) {
					// Only the dots that land inside the picture, and in pairs, to keep the count down.
					for (int k = Math.max(0, -i) & ~3; k < h && i + k < w; k += 4) {
						if (i + k >= 0) g.fill(x + i + k, y + k, 2, 1, 0x14FFFFFF);
					}
				}
			}
		}
		g.popClip();
	}

	// ---------------------------------------------------------------- moving wallpapers
	//
	// These are small 3D scenes: points have a depth z, and a point at depth z is drawn at
	// (centre + position / z), so things grow and speed up as they come closer.

	/** One full turn per minute, in radians per second. */
	private static final double TURN = 2 * Math.PI / 60;

	private static double frac(double v) {
		return v - Math.floor(v);
	}

	/** Flying through stars. */
	private static void warp(Gfx g, int x, int y, int w, int h, double t, boolean small) {
		g.gradient(x, y, w, h, 0xFF04061A, 0xFF1C0B3C);
		// The point we fly towards drifts slowly, which reads as gentle turns.
		double cx = x + w * (0.5 + 0.07 * Math.sin(t * TURN * 3));
		double cy = y + h * (0.45 + 0.04 * Math.cos(t * TURN * 2));
		int n = small ? 30 : 120;
		for (int i = 0; i < n; i++) {
			double sx = rnd(31, i * 3) % 2000 / 1000.0 - 1;
			double sy = rnd(31, i * 3 + 1) % 2000 / 1000.0 - 1;
			double z = 0.05 + 0.95 * (1 - frac(t * 0.2 + rnd(31, i * 3 + 2) % 1000 / 1000.0));
			int c = i % 5 == 0 ? 0xFF9FD0FF : i % 7 == 0 ? 0xFFFFB0E0 : 0xFFFFFFFF;
			int size = !small && z < 0.2 ? 2 : 1;
			// The star, then two fainter copies where it was a moment ago: a short trail.
			for (int k = 0; k < 3; k++) {
				double zz = z * (1 + k * 0.1);
				if (k > 0 && z > 0.45) break;
				int px = (int) Math.round(cx + sx * w * 0.16 / zz);
				int py = (int) Math.round(cy + sy * h * 0.16 / zz);
				if (px < x - 1 || py < y - 1 || px > x + w || py > y + h) continue;
				double bright = Math.min(1, 0.2 + (1 - z) * 1.5) / (1 + k * 1.3);
				g.fill(px, py, size, size, Draw.alpha(c, (int) (255 * bright)));
			}
		}
	}

	/** A glowing grid rolling towards the viewer under a striped sun. */
	private static void neon(Gfx g, int x, int y, int w, int h, double t, boolean small) {
		int hy = y + h * 56 / 100;
		int fh = y + h - hy;
		int cx = x + w / 2;
		g.gradient(x, y, w, hy - y, 0xFF0D0630, 0xFF7B1E8C);
		stars(g, 17, small ? 6 : 22, x, y, w, (hy - y) * 6 / 10, 0xFFFFFFFF);

		// Sun: yellow to pink, cut by dark bands that drift downwards and widen.
		int r = Math.max(4, w * 21 / 100);
		int scy = hy - r * 7 / 10;
		int band = small ? 1 : 2;
		for (int dy = -r; dy <= r; dy += band) {
			int yy = scy + dy;
			if (yy >= hy) break;
			int rows = Math.min(band, hy - yy);
			if (dy > -r / 5 && Math.floorMod(dy - (int) Math.floor(t * 4), 8) < 1 + (dy + r / 5) * 4 / r) continue;
			int dx = (int) Math.sqrt(r * (double) r - dy * (double) dy);
			g.fill(cx - dx, yy, 2 * dx + 1, rows, Draw.mix(0xFFFFE566, 0xFFFF3D8B, (dy + r) / (2f * r)));
		}

		// Ground with a glow along the horizon.
		g.fill(x, hy, w, fh, 0xFF12052B);
		g.gradient(x, hy, w, Math.max(2, fh / 5), 0xA0FF4FD8, 0x00FF4FD8);

		// Lines along the road: they all meet in one point on the horizon.
		double lane = w * 0.2;
		int lines = small ? 6 : 9;
		for (int l = -lines; l <= lines; l++) {
			double slope = l * lane / fh;
			// The flat outer lines are drawn row by row, or they would turn into blocks.
			int rows = Math.abs(l) > 6 ? 1 : band;
			int thick = Math.max(1, (int) Math.ceil(Math.abs(slope) * rows));
			int runX = Integer.MIN_VALUE, runY = 0, runH = 0;
			for (int yy = hy + 1; yy < y + h; yy += rows) {
				int xx = (int) Math.round(cx + slope * (yy - hy));
				if (slope < 0) xx -= thick - 1;
				if (xx + thick <= x || xx >= x + w) break;
				if (xx == runX) {
					runH += rows;
					continue;
				}
				if (runH > 0) g.fill(runX, runY, thick, runH, 0xFFB44DFF);
				runX = xx;
				runY = yy;
				runH = rows;
			}
			if (runH > 0) g.fill(runX, runY, thick, runH, 0xFFB44DFF);
		}

		// Lines across the road, evenly spaced in depth, moving towards the viewer.
		double phase = frac(t * 0.9);
		int last = Integer.MAX_VALUE;
		for (int k = 0; k < 18; k++) {
			double z = 0.9 + (k + 1 - phase) * 0.5;
			int yy = hy + (int) Math.round(fh / z);
			if (last - yy < 3) break;
			last = yy;
			g.fill(x, yy, w, !small && z < 1.6 ? 2 : 1, Draw.alpha(0xFF45E3FF, (int) (255 * Math.min(1, 1.25 - z / 12))));
		}
		g.fill(x, hy, w, 1, 0xFFFF8AE6);
	}

	/** Flying through a tunnel of glowing frames that bends left and right. */
	private static void tunnel(Gfx g, int x, int y, int w, int h, double t, boolean small) {
		g.gradient(x, y, w, h, 0xFF05060F, 0xFF0B0A1E);
		int[] colors = {0xFF45E3FF, 0xFFB44DFF, 0xFFFF4FA8, 0xFF4F7BFF};
		int rings = small ? 8 : 13;
		double speed = 0.8;
		double phase = frac(t * speed);
		long passed = (long) Math.floor(t * speed);
		for (int k = rings - 1; k >= 0; k--) {
			double z = 0.3 + (k + 1 - phase) * 0.42;
			// Far frames are pushed sideways: the tunnel curves ahead of us.
			double bend = z / 6.0;
			double cx = x + w * (0.5 + 0.34 * Math.sin(t * TURN * 4) * bend);
			double cy = y + h * (0.5 + 0.16 * Math.cos(t * TURN * 3) * bend);
			int hw = (int) Math.round(w * 0.5 / z), hh = (int) Math.round(h * 0.5 / z);
			int x0 = (int) Math.round(cx) - hw, y0 = (int) Math.round(cy) - hh;
			int c = Draw.alpha(colors[(int) Math.floorMod(k + passed, (long) colors.length)], (int) (255 * Math.max(0.12, Math.min(1, 1.15 - z / 6.5))));
			int th = !small && z < 1.3 ? 2 : 1;
			g.fill(x0, y0, 2 * hw, th, c);
			g.fill(x0, y0 + 2 * hh - th, 2 * hw, th, c);
			g.fill(x0, y0 + th, th, 2 * hh - 2 * th, c);
			g.fill(x0 + 2 * hw - th, y0 + th, th, 2 * hh - 2 * th, c);
		}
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

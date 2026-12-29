package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;

/** Drawing helpers built on top of the few primitives in {@link Gfx}. */
public final class Draw {
	private static final int[][] INSETS = new int[24][];

	private Draw() {
	}

	// ---------------------------------------------------------------- colour

	public static int mix(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
				| (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
	}

	/** Replaces the alpha of a colour (0-255). */
	public static int alpha(int c, int a) {
		return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
	}

	public static int darken(int c, float t) {
		return mix(c, 0xFF000000 | 0, t) | 0xFF000000;
	}

	public static int lighten(int c, float t) {
		return mix(c, 0xFFFFFFFF, t) | 0xFF000000;
	}

	// ---------------------------------------------------------------- shapes

	/** Corner inset per row for a rounded corner of radius r. */
	private static int[] insets(int r) {
		if (r >= INSETS.length) r = INSETS.length - 1;
		int[] in = INSETS[r];
		if (in == null) {
			in = new int[r];
			for (int i = 0; i < r; i++) {
				double dy = r - i - 0.5;
				in[i] = (int) Math.round(r - Math.sqrt(r * (double) r - dy * dy));
			}
			INSETS[r] = in;
		}
		return in;
	}

	public static void round(Gfx g, int x, int y, int w, int h, int r, int c) {
		if (w <= 0 || h <= 0) return;
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		if (r == 0) {
			g.fill(x, y, w, h, c);
			return;
		}
		int[] in = insets(r);
		for (int i = 0; i < r; i++) {
			g.fill(x + in[i], y + i, w - 2 * in[i], 1, c);
			g.fill(x + in[i], y + h - 1 - i, w - 2 * in[i], 1, c);
		}
		g.fill(x, y + r, w, h - 2 * r, c);
	}

	public static void roundGradient(Gfx g, int x, int y, int w, int h, int r, int top, int bottom) {
		if (w <= 0 || h <= 0) return;
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		int[] in = insets(r);
		// Rows with the same width are drawn two at a time, which halves the number of rectangles.
		int i = 0;
		while (i < h) {
			int inset = rowInset(in, r, h, i);
			int n = i + 1 < h && rowInset(in, r, h, i + 1) == inset ? 2 : 1;
			int c = mix(top, bottom, h <= 1 ? 0 : (i + (n - 1) * 0.5f) / (h - 1));
			g.fill(x + inset, y + i, w - 2 * inset, n, c);
			i += n;
		}
	}

	private static int rowInset(int[] in, int r, int h, int i) {
		return i < r ? in[i] : (i >= h - r ? in[h - 1 - i] : 0);
	}

	/** Outline of a rounded rectangle, 1 px thick. */
	public static void roundOutline(Gfx g, int x, int y, int w, int h, int r, int c) {
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		int[] in = insets(r);
		int prev = r > 0 ? in[0] : 0;
		g.fill(x + prev, y, w - 2 * prev, 1, c);
		g.fill(x + prev, y + h - 1, w - 2 * prev, 1, c);
		for (int i = 1; i < r; i++) {
			int a = in[i];
			int len = Math.max(1, prev - a);
			g.fill(x + a, y + i, len, 1, c);
			g.fill(x + w - a - len, y + i, len, 1, c);
			g.fill(x + a, y + h - 1 - i, len, 1, c);
			g.fill(x + w - a - len, y + h - 1 - i, len, 1, c);
			prev = a;
		}
		g.fill(x, y + r, 1, h - 2 * r, c);
		g.fill(x + w - 1, y + r, 1, h - 2 * r, c);
	}

	/** Filled circle with centre (cx,cy) and radius r; covers 2r+1 pixels across. */
	public static void circle(Gfx g, int cx, int cy, int r, int c) {
		for (int dy = -r; dy <= r; dy++) {
			int dx = (int) Math.floor(Math.sqrt(r * (double) r + r * 0.8 - dy * (double) dy));
			if (dx > r) dx = r;
			g.fill(cx - dx, cy + dy, 2 * dx + 1, 1, c);
		}
	}

	public static void line(Gfx g, int x0, int y0, int x1, int y1, int c) {
		int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
		int err = dx - dy;
		int guard = 0;
		while (guard++ < 2000) {
			g.fill(x0, y0, 1, 1, c);
			if (x0 == x1 && y0 == y1) break;
			int e2 = 2 * err;
			if (e2 > -dy) {
				err -= dy;
				x0 += sx;
			}
			if (e2 < dx) {
				err += dx;
				y0 += sy;
			}
		}
	}

	/** Draws ARGB pixels as blocks of {@code scale} px, merging equal neighbours into one rectangle. */
	public static void image(Gfx g, int[] px, int w, int h, int x, int y, int scale) {
		if (px == null || px.length < w * h) return;
		for (int row = 0; row < h; row++) {
			int start = 0;
			int cur = px[row * w];
			for (int col = 1; col <= w; col++) {
				int c = col < w ? px[row * w + col] : ~cur;
				if (c != cur) {
					g.fill(x + start * scale, y + row * scale, (col - start) * scale, scale, cur | 0xFF000000);
					start = col;
					cur = c;
				}
			}
		}
	}

	/** Draws ARGB pixels 1:1; pixels with zero alpha are left untouched. Equal neighbours share a rectangle. */
	public static void sprite(Gfx g, int[] px, int w, int h, int x, int y) {
		if (px == null || px.length < w * h) return;
		for (int row = 0; row < h; row++) {
			int col = 0;
			while (col < w) {
				int c = px[row * w + col];
				int start = col;
				while (col < w && px[row * w + col] == c) col++;
				if (c >>> 24 != 0) g.fill(x + start, y + row, col - start, 1, c);
			}
		}
	}

	// ---------------------------------------------------------------- the maker's mark

	/** Who made this phone. The crown is drawn, not written: no font has to know it. */
	public static final String MADE_BY = "by Dynacrown";
	private static final String[] CROWN = {
		"#...#...#",
		"#...#...#",
		"##.###.##",
		"#########",
		"#########",
		"=========",
		"=========",
	};
	public static final int CROWN_W = 9, CROWN_H = 7;

	/** A small golden crown, its top left corner at x, y. */
	public static void crown(Gfx g, int x, int y, int alpha) {
		int gold = alpha(0xFFFFCF40, alpha), band = alpha(0xFFE59A12, alpha), gem = alpha(0xFFFF5A5F, alpha);
		for (int r = 0; r < CROWN.length; r++) {
			String row = CROWN[r];
			for (int c = 0; c < row.length(); c++) {
				char ch = row.charAt(c);
				if (ch == '.') continue;
				int from = c;
				while (c + 1 < row.length() && row.charAt(c + 1) == ch) c++;
				g.fill(x + from, y + r, c - from + 1, 1, ch == '#' ? gold : band);
			}
		}
		// A jewel on each point.
		g.fill(x, y, 1, 1, gem);
		g.fill(x + 4, y, 1, 1, gem);
		g.fill(x + 8, y, 1, 1, gem);
	}

	/** "by Dynacrown" and the crown, centred on cx. */
	public static void madeBy(Gfx g, int cx, int y, int color) {
		int w = g.textWidth(MADE_BY) + 3 + CROWN_W, x = cx - w / 2;
		g.text(MADE_BY, x, y, color);
		crown(g, x + w - CROWN_W, y, color >>> 24);
	}

	// ---------------------------------------------------------------- text

	public static void textC(Gfx g, String s, int cx, int y, int c) {
		g.text(s, cx - g.textWidth(s) / 2, y, c);
	}

	public static void textR(Gfx g, String s, int right, int y, int c) {
		g.text(s, right - g.textWidth(s), y, c);
	}

	/** Shortens text with ".." so it fits in maxW pixels. */
	public static String fit(Gfx g, String s, int maxW) {
		if (g.textWidth(s) <= maxW) return s;
		String dots = "..";
		int end = s.length();
		while (end > 0 && g.textWidth(s.substring(0, end) + dots) > maxW) end--;
		return s.substring(0, end) + dots;
	}

	/** Word-wraps text to maxW pixels. Newlines are kept; over-long words are split. */
	public static List<String> wrap(Gfx g, String s, int maxW) {
		List<String> out = new ArrayList<>();
		for (String para : s.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ", -1)) {
				String candidate = line.length() == 0 ? word : line + " " + word;
				if (g.textWidth(candidate) <= maxW) {
					line.setLength(0);
					line.append(candidate);
					continue;
				}
				if (line.length() > 0) {
					out.add(line.toString());
					line.setLength(0);
				}
				// The word alone may still be too long: split it by characters.
				String rest = word;
				while (g.textWidth(rest) > maxW && rest.length() > 1) {
					int n = rest.length() - 1;
					while (n > 1 && g.textWidth(rest.substring(0, n)) > maxW) n--;
					out.add(rest.substring(0, n));
					rest = rest.substring(n);
				}
				line.append(rest);
			}
			out.add(line.toString());
		}
		return out;
	}
}

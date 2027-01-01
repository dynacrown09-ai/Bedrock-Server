package com.dynacrown.dynalaptop.preview;

import java.awt.image.BufferedImage;

import com.dynacrown.dynalaptop.ui.Surface;

/** The laptop's screen drawn into a plain picture: for the pictures in the docs, the preview and the tests. */
public final class ImageSurface implements Surface {
	public final int w, h;
	public final int[] px;
	/** How many rectangles and texts were drawn: the game draws each one, so fewer is better. */
	public int fills, texts;
	/** Every text that was drawn, for the tests that look for words on the screen. */
	public final java.util.List<String> said = new java.util.ArrayList<>();

	public ImageSurface(int w, int h, int background) {
		this.w = w;
		this.h = h;
		this.px = new int[w * h];
		java.util.Arrays.fill(px, background);
	}

	@Override
	public void fill(int x, int y, int fw, int fh, int argb) {
		fills++;
		plot(x, y, fw, fh, argb);
	}

	private void plot(int x, int y, int fw, int fh, int argb) {
		int a = argb >>> 24;
		if (a == 0) return;
		int x0 = Math.max(0, x), y0 = Math.max(0, y), x1 = Math.min(w, x + fw), y1 = Math.min(h, y + fh);
		for (int yy = y0; yy < y1; yy++) {
			for (int xx = x0; xx < x1; xx++) {
				int at = yy * w + xx;
				if (a == 255) {
					px[at] = argb;
					continue;
				}
				int under = px[at], out = 0xFF000000;
				for (int shift = 16; shift >= 0; shift -= 8) out |= (((argb >> shift & 255) * a + (under >> shift & 255) * (255 - a)) / 255) << shift;
				px[at] = out;
			}
		}
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty()) return;
		texts++;
		said.add(s);
		PixelFont.draw(s, x, y, 1, (rx, ry, rw, rh) -> plot(rx, ry, rw, rh, argb));
	}

	@Override
	public int textWidth(String s) {
		return s == null ? 0 : PixelFont.width(s);
	}

	/** The picture, every pixel k by k. */
	public BufferedImage image(int k) {
		BufferedImage out = new BufferedImage(w * k, h * k, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h * k; y++) for (int x = 0; x < w * k; x++) out.setRGB(x, y, px[(y / k) * w + x / k]);
		return out;
	}
}

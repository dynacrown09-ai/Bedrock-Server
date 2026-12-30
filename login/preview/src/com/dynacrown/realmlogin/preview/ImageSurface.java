package com.dynacrown.realmlogin.preview;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import com.dynacrown.realmlogin.ui.Surface;

/**
 * The sign-in screen drawn into a plain picture, for the browser preview and the pictures in the
 * docs. The form is drawn on a clear sheet the size of the game's screen; the picture behind it
 * is put under that sheet afterwards, as finely as the window allows, as the game does.
 */
final class ImageSurface implements Surface {
	final int w, h;
	/** The sheet: 0xAARRGGBB, clear where nothing was drawn. */
	final int[] px;

	ImageSurface(int w, int h) {
		this.w = w;
		this.h = h;
		this.px = new int[w * h];
	}

	@Override
	public void art(int w, int h) {
		// Put under the sheet afterwards: see layer() and whole().
	}

	@Override
	public void fill(int x, int y, int fw, int fh, int argb) {
		int a = argb >>> 24;
		if (a == 0) return;
		int x0 = Math.max(0, x), y0 = Math.max(0, y), x1 = Math.min(w, x + fw), y1 = Math.min(h, y + fh);
		for (int yy = y0; yy < y1; yy++) {
			for (int xx = x0; xx < x1; xx++) {
				int at = yy * w + xx;
				px[at] = a == 255 ? argb : over(argb, px[at]);
			}
		}
	}

	/** One colour laid over another, both with their own clearness. */
	private static int over(int top, int under) {
		float ta = (top >>> 24) / 255f, ua = (under >>> 24) / 255f;
		float oa = ta + ua * (1 - ta);
		if (oa <= 0) return 0;
		int out = Math.round(oa * 255) << 24;
		for (int shift = 16; shift >= 0; shift -= 8) {
			float t = (top >> shift & 255), u = (under >> shift & 255);
			out |= Math.round((t * ta + u * ua * (1 - ta)) / oa) << shift;
		}
		return out;
	}

	private void glyphs(String s, int x, int y, int scale, int argb) {
		PixelFont.draw(s, x, y, scale, (rx, ry, rw, rh) -> fill(rx, ry, rw, rh, argb));
	}

	/** The game's shadow: the same letters a pixel down and right, at a quarter of the brightness. */
	private static int shadow(int argb) {
		return argb & 0xFF000000 | (argb >> 2) & 0x3F3F3F;
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		glyphs(s, x + 1, y + 1, 1, shadow(argb));
		glyphs(s, x, y, 1, argb);
	}

	@Override
	public void plainText(String s, int x, int y, int argb) {
		glyphs(s, x, y, 1, argb);
	}

	@Override
	public void bigText(String s, int x, int y, int argb) {
		glyphs(s, x + 2, y + 2, 2, shadow(argb));
		glyphs(s, x, y, 2, argb);
	}

	@Override
	public int textWidth(String s) {
		return PixelFont.width(s);
	}

	/**
	 * The sheet alone, each of its pixels k by k: the browser lays it over the picture. The form
	 * has few colours, so each pixel is written as a number in a short list of them: a fifth of the
	 * bytes, which matters to somebody looking at this over a phone's connection.
	 */
	BufferedImage layer(int k) {
		java.util.Map<Integer, Integer> numbers = new java.util.HashMap<>();
		for (int c : px) {
			if (numbers.size() > 256) break;
			numbers.putIfAbsent(c, numbers.size());
		}
		if (numbers.size() <= 256) {
			int n = numbers.size();
			byte[] r = new byte[n], g = new byte[n], b = new byte[n], a = new byte[n];
			numbers.forEach((c, i) -> {
				a[i] = (byte) (c >>> 24);
				r[i] = (byte) (c >> 16);
				g[i] = (byte) (c >> 8);
				b[i] = (byte) (int) c;
			});
			BufferedImage out = new BufferedImage(w * k, h * k, BufferedImage.TYPE_BYTE_INDEXED, new java.awt.image.IndexColorModel(8, n, r, g, b, a));
			byte[] row = new byte[w * k];
			java.awt.image.WritableRaster raster = out.getRaster();
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) java.util.Arrays.fill(row, x * k, x * k + k, (byte) (int) numbers.get(px[y * w + x]));
				for (int i = 0; i < k; i++) raster.setDataElements(0, y * k + i, w * k, 1, row);
			}
			return out;
		}
		BufferedImage out = new BufferedImage(w * k, h * k, BufferedImage.TYPE_INT_ARGB);
		int[] row = new int[w * k];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) java.util.Arrays.fill(row, x * k, x * k + k, px[y * w + x]);
			for (int i = 0; i < k; i++) out.setRGB(0, y * k + i, w * k, 1, row, 0, w * k);
		}
		return out;
	}

	/** The whole screen as the game shows it in a window of w*k by h*k: the picture, and the sheet over it. */
	BufferedImage whole(BufferedImage art, int k) {
		BufferedImage out = new BufferedImage(w * k, h * k, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		float[] part = Surface.cover(w, h);
		int aw = art.getWidth(), ah = art.getHeight();
		g.drawImage(art, 0, 0, w * k, h * k, Math.round(part[0] * aw), Math.round(part[1] * ah), Math.round(part[2] * aw), Math.round(part[3] * ah), null);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.drawImage(layer(1), 0, 0, w * k, h * k, null);
		g.dispose();
		return out;
	}
}

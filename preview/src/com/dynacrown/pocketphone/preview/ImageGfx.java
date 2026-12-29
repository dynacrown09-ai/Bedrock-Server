package com.dynacrown.pocketphone.preview;

import java.util.ArrayDeque;
import java.util.Deque;

import com.dynacrown.pocketphone.phone.Gfx;

/** {@link Gfx} that draws into a pixel buffer, enlarged by a whole factor. Preview only. */
final class ImageGfx implements Gfx {
	final int width;
	final int height;
	final int[] px;
	private final int scale;
	private int ox;
	private int oy;
	private final Deque<int[]> clips = new ArrayDeque<>();
	/** Number of rectangles drawn; a rough measure of how much the game will have to draw. */
	int rects;

	ImageGfx(int width, int height, int scale) {
		this.width = width;
		this.height = height;
		this.scale = scale;
		this.px = new int[width * height];
	}

	void origin(int x, int y) {
		ox = x;
		oy = y;
	}

	/** Forgets clips left over from a frame that failed half-way, so the surface can be reused. */
	void reset() {
		clips.clear();
		ox = 0;
		oy = 0;
		java.util.Arrays.fill(px, 0);
	}

	/** The colour that stands for "nothing was drawn here": the page shows the world through it. */
	static final int KEY = 0xFFFF00FF;

	/** Marks every pixel nothing was drawn on with {@link #KEY}; call once, after the frame is drawn. */
	void finish() {
		for (int i = 0; i < px.length; i++) {
			if (px[i] == 0) px[i] = KEY;
			else if (px[i] == KEY) px[i] = 0xFFFE00FF;
		}
	}

	private void raw(int x0, int y0, int x1, int y1, int argb) {
		int a = argb >>> 24;
		if (a == 0) return;
		int[] c = clips.peek();
		if (c != null) {
			x0 = Math.max(x0, c[0]);
			y0 = Math.max(y0, c[1]);
			x1 = Math.min(x1, c[2]);
			y1 = Math.min(y1, c[3]);
		}
		x0 = Math.max(x0, 0);
		y0 = Math.max(y0, 0);
		x1 = Math.min(x1, width);
		y1 = Math.min(y1, height);
		if (x1 <= x0 || y1 <= y0) return;
		int sr = argb >> 16 & 255, sg = argb >> 8 & 255, sb = argb & 255;
		for (int y = y0; y < y1; y++) {
			int i = y * width + x0;
			for (int x = x0; x < x1; x++, i++) {
				if (a == 255) {
					px[i] = argb;
				} else {
					int d = px[i];
					int r = ((d >> 16 & 255) * (255 - a) + sr * a) / 255;
					int g = ((d >> 8 & 255) * (255 - a) + sg * a) / 255;
					int b = ((d & 255) * (255 - a) + sb * a) / 255;
					px[i] = 0xFF000000 | r << 16 | g << 8 | b;
				}
			}
		}
	}

	@Override
	public void fill(int x, int y, int w, int h, int argb) {
		if (w <= 0 || h <= 0) return;
		rects++;
		raw((x + ox) * scale, (y + oy) * scale, (x + ox + w) * scale, (y + oy + h) * scale, argb);
	}

	@Override
	public void gradient(int x, int y, int w, int h, int top, int bottom) {
		if (w <= 0 || h <= 0) return;
		rects++;
		int y0 = (y + oy) * scale, n = h * scale;
		for (int i = 0; i < n; i++) {
			// One shade for each of the phone's own rows, however large they are drawn. That keeps a
			// screen of plain shapes a picture of whole phone pixels, which travels at a quarter of the cost.
			float t = h <= 1 ? 0 : (i / scale) / (float) (h - 1);
			int a = Math.round((top >>> 24) + ((bottom >>> 24) - (top >>> 24)) * t);
			int r = Math.round((top >> 16 & 255) + ((bottom >> 16 & 255) - (top >> 16 & 255)) * t);
			int g = Math.round((top >> 8 & 255) + ((bottom >> 8 & 255) - (top >> 8 & 255)) * t);
			int b = Math.round((top & 255) + ((bottom & 255) - (top & 255)) * t);
			raw((x + ox) * scale, y0 + i, (x + ox + w) * scale, y0 + i + 1, a << 24 | r << 16 | g << 8 | b);
		}
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		textScaled(s, x, y, 1, argb);
	}

	/** For tests: when not null, every text drawn inside the current clip is noted here. */
	java.util.List<String> heard;

	@Override
	public void textScaled(String s, int x, int y, int k, int argb) {
		rects++;
		if (heard != null) {
			int[] c = clips.peek();
			int top = (y + oy) * scale;
			if (c == null || top + 8 * k * scale > c[1] && top < c[3]) heard.add(s);
		}
		PixelFont.draw(s, 0, 0, k, (gx, gy, gw, gh) ->
				raw((x + ox + gx) * scale, (y + oy + gy) * scale, (x + ox + gx + gw) * scale, (y + oy + gy + gh) * scale, argb));
	}

	/** The picture at the full fineness of this surface: one of its pixels for each of ours where there are enough. */
	@Override
	public void image(int[] src, int w, int h, int x, int y, int dw, int dh) {
		if (src == null || w <= 0 || h <= 0 || src.length < w * h || dw <= 0 || dh <= 0) return;
		rects++;
		int x0 = (x + ox) * scale, y0 = (y + oy) * scale, tw = dw * scale, th = dh * scale;
		int cx0 = 0, cy0 = 0, cx1 = width, cy1 = height;
		int[] c = clips.peek();
		if (c != null) {
			cx0 = Math.max(cx0, c[0]);
			cy0 = Math.max(cy0, c[1]);
			cx1 = Math.min(cx1, c[2]);
			cy1 = Math.min(cy1, c[3]);
		}
		for (int ty = Math.max(0, cy0 - y0); ty < th && y0 + ty < cy1; ty++) {
			int from = (ty * h / th) * w, to = (y0 + ty) * width + x0;
			for (int tx = Math.max(0, cx0 - x0); tx < tw && x0 + tx < cx1; tx++) {
				px[to + tx] = src[from + tx * w / tw] | 0xFF000000;
			}
		}
	}

	@Override
	public int textWidth(String s) {
		return PixelFont.width(s);
	}

	@Override
	public void pushClip(int x, int y, int w, int h) {
		int x0 = (x + ox) * scale, y0 = (y + oy) * scale, x1 = (x + ox + w) * scale, y1 = (y + oy + h) * scale;
		int[] c = clips.peek();
		if (c != null) {
			x0 = Math.max(x0, c[0]);
			y0 = Math.max(y0, c[1]);
			x1 = Math.min(x1, c[2]);
			y1 = Math.min(y1, c[3]);
		}
		clips.push(new int[] {x0, y0, x1, y1});
	}

	@Override
	public void popClip() {
		clips.pop();
	}
}

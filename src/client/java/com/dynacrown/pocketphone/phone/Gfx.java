package com.dynacrown.pocketphone.phone;

/**
 * The only drawing surface the phone UI knows about.
 *
 * <p>In game it is backed by Minecraft's GUI renderer; in the browser preview it is backed by a
 * plain image. Coordinates are phone-screen pixels with (0,0) at the top-left of the display.
 * Colours are 0xAARRGGBB.
 */
public interface Gfx {
	/** Height of one line of text in pixels (glyphs are 7 px tall plus a descender row). */
	int FONT_H = 8;

	void fill(int x, int y, int w, int h, int argb);

	/** Vertical gradient. */
	void gradient(int x, int y, int w, int h, int topArgb, int bottomArgb);

	void text(String s, int x, int y, int argb);

	/** Text enlarged by a whole-number factor (used for the big clock). */
	void textScaled(String s, int x, int y, int scale, int argb);

	int textWidth(String s);

	/** Restricts drawing to a rectangle until {@link #popClip()}. Clips nest (intersection). */
	/**
	 * Draws a picture of {@code w} by {@code h} pixels into the rectangle {@code dw} by {@code dh}
	 * at (x, y). A screen that has more pixels than the phone counts with shows the picture as
	 * finely as it can; this plain version takes one pixel of the picture for each of the phone's.
	 */
	default void image(int[] px, int w, int h, int x, int y, int dw, int dh) {
		if (px == null || w <= 0 || h <= 0 || px.length < w * h || dw <= 0 || dh <= 0) return;
		for (int row = 0; row < dh; row++) {
			int from = (row * h / dh) * w;
			int start = 0, cur = px[from];
			for (int col = 1; col <= dw; col++) {
				boolean end = col == dw;
				int c = end ? 0 : px[from + col * w / dw];
				if (end || c != cur) {
					fill(x + start, y + row, col - start, 1, cur | 0xFF000000);
					start = col;
					cur = c;
				}
			}
		}
	}

	/**
	 * Draws the game's own picture of an item ({@code minecraft:oak_log}), {@code size} pixels wide
	 * and high. False when this surface has no such pictures; then nothing was drawn.
	 */
	default boolean item(String item, int x, int y, int size) {
		return false;
	}

	void pushClip(int x, int y, int w, int h);

	void popClip();
}

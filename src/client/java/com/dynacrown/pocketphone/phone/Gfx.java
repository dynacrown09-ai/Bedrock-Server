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
	void pushClip(int x, int y, int w, int h);

	void popClip();
}

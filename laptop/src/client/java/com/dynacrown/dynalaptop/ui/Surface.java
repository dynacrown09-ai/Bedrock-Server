package com.dynacrown.dynalaptop.ui;

/**
 * All that the laptop's screen needs to draw itself. In the game it is the game's own drawing;
 * in the preview it is a plain picture. Places are counted in the game's screen pixels, with
 * (0,0) at the top left; colours are 0xAARRGGBB.
 */
public interface Surface {
	/** The height of a line of text. */
	int LINE = 9;

	void fill(int x, int y, int w, int h, int argb);

	void text(String s, int x, int y, int argb);

	int textWidth(String s);
}

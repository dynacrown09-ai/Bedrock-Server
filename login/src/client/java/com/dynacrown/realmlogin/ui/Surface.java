package com.dynacrown.realmlogin.ui;

/**
 * All that the sign-in screen needs to draw itself. In the game it is the game's own drawing; in
 * the browser preview it is a plain picture. Places are counted in the game's screen pixels, with
 * (0,0) at the top left; colours are 0xAARRGGBB.
 */
public interface Surface {
	/** The height of a line of text. */
	int LINE = 9;
	/** The picture behind the form is this many times as wide as it is high. */
	float ART_ASPECT = 1376f / 768f;
	/** Where the picture is held when it must be cut to fit: the hero stands right of the middle. */
	float HOLD_X = 0.62f, HOLD_Y = 0.40f;

	/** The picture, covering a screen of w by h. */
	void art(int w, int h);

	void fill(int x, int y, int w, int h, int argb);

	/** Text with its shadow. */
	void text(String s, int x, int y, int argb);

	/** Text without a shadow: for dark letters on something light. */
	void plainText(String s, int x, int y, int argb);

	/** Text twice the size. */
	void bigText(String s, int x, int y, int argb);

	int textWidth(String s);

	/**
	 * The part of the picture that shows on a screen of w by h, so that it covers the screen and
	 * keeps its shape: left, top, right, bottom, each from 0 to 1.
	 */
	static float[] cover(int w, int h) {
		float aspect = h <= 0 ? ART_ASPECT : w / (float) h;
		if (aspect < ART_ASPECT) {
			float part = aspect / ART_ASPECT, left = (1 - part) * HOLD_X;
			return new float[] {left, 0, left + part, 1};
		}
		float part = ART_ASPECT / aspect, top = (1 - part) * HOLD_Y;
		return new float[] {0, top, 1, top + part};
	}
}

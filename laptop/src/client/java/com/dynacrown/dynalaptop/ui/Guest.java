package com.dynacrown.dynalaptop.ui;

/**
 * A program of another mod shown inside a page of the browser (DynaTok of the Pocket Phone).
 * The laptop gives it a rectangle of its screen and tells it of the mouse and the keys; places
 * are counted from the rectangle's top left corner, in the laptop's pixels.
 */
public interface Guest {
	/** Draws itself into that rectangle of the screen; mx, my is where the mouse is on the screen. */
	void draw(Surface s, int x, int y, int w, int h, int mx, int my);

	void down(int px, int py);

	void up(int px, int py);

	void scroll(int px, int py, int lines);

	/** True when the key was for the guest. */
	boolean key(Os.Key k);

	void typed(String text);

	/** The page came onto the screen, or left it. */
	void shown(boolean on);
}

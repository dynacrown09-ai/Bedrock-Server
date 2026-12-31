package com.dynacrown.pocketphone.phone;

/**
 * Keys the phone UI understands, independent of the windowing library. The letter keys and SPACE
 * are reported as keys (as well as typed text) so games can tell when they are held and released.
 */
public enum Key {
	ENTER, BACKSPACE, DELETE, LEFT, RIGHT, UP, DOWN, HOME, END, ESCAPE, PASTE, TAB,
	W, A, S, D, P, SPACE,
	/** With the phone in the pocket: answer a call, hang up, mute, and start or stop the voice recorder. */
	Y, U, M, J;

	/** True for keys that also arrive as typed text. */
	public boolean typing() {
		return ordinal() >= W.ordinal();
	}
}

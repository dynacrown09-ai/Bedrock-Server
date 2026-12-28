package com.dynacrown.pocketphone.preview;

import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.apps.BrickApp;

/** Plays the games with a controlled clock, for the tests and the screenshots. */
final class GameBot {
	private GameBot() {
	}

	/** Lets {@code seconds} of game time pass, one 60th of a second per frame. */
	static void run(Sim sim, double seconds) {
		if (sim.host.manualNow < 0) sim.host.manualNow = 1_000_000;
		int frames = (int) Math.round(seconds * 60);
		for (int i = 0; i < frames; i++) {
			sim.host.manualNow += (i % 3 == 2) ? 16 : 17;
			sim.renderPixels(-100, -100);
		}
	}

	/**
	 * Plays Brick Breaker with the arrow keys like a person would: keeps the paddle under the
	 * ball, a little off-centre so the ball does not go straight up and down for ever.
	 */
	static void playBricks(Sim sim, BrickApp app, double seconds, int stopAtLevel) {
		if (sim.host.manualNow < 0) sim.host.manualNow = 1_000_000;
		int frames = (int) Math.round(seconds * 60);
		boolean left = false, right = false;
		for (int i = 0; i < frames; i++) {
			if (app.gameOver() || app.level() >= stopAtLevel) break;
			if (!app.ballInPlay()) sim.phone.key(Key.SPACE);
			double aim = app.ballX() + 1.5 + ((i / 150) % 3 - 1) * 7;
			double centre = app.paddleX() + 12;
			boolean wantLeft = aim < centre - 2, wantRight = aim > centre + 2;
			if (wantLeft != left) {
				if (wantLeft) sim.phone.key(Key.LEFT);
				else sim.phone.keyUp(Key.LEFT);
				left = wantLeft;
			}
			if (wantRight != right) {
				if (wantRight) sim.phone.key(Key.RIGHT);
				else sim.phone.keyUp(Key.RIGHT);
				right = wantRight;
			}
			sim.host.manualNow += (i % 3 == 2) ? 16 : 17;
			sim.renderPixels(-100, -100);
		}
		if (left) sim.phone.keyUp(Key.LEFT);
		if (right) sim.phone.keyUp(Key.RIGHT);
	}
}

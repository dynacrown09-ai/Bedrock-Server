package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Base for the games. A game advances in small fixed steps driven by real time, so it runs at the
 * same speed and stays smooth whatever the frame rate is.
 */
abstract class GameApp extends App {
	protected boolean paused;
	private long last = -1;
	private double pending;

	/** Length of one simulation step in seconds. */
	abstract double stepSeconds();

	/** Advances the game by one step. */
	abstract void step();

	@Override
	public boolean game() {
		return true;
	}

	/** Call at the start of render: runs as many steps as real time has passed. */
	protected final void advance() {
		long now = phone.host.nowMillis();
		if (last < 0) last = now;
		// A long gap (phone was put away, a hitch) must not make the game jump.
		long dt = Math.max(0, Math.min(100, now - last));
		last = now;
		if (paused) return;
		pending += dt / 1000.0;
		double h = stepSeconds();
		int guard = 0;
		while (pending >= h && guard++ < 60) {
			step();
			pending -= h;
		}
		if (pending > h) pending = 0;
	}

	@Override
	public void closed() {
		paused = true;
	}

	/** Dimmed panel with up to three centred lines, drawn over the playing field. */
	protected final void overlay(Gfx g, int cy, String title, String line1, String line2) {
		int h = 16 + (line1 != null ? 11 : 0) + (line2 != null ? 11 : 0);
		Draw.round(g, 12, cy - h / 2, Phone.W - 24, h, 6, 0xE0101319);
		int y = cy - h / 2 + 5;
		Draw.textC(g, title, Phone.W / 2, y, Theme.WHITE);
		if (line1 != null) Draw.textC(g, line1, Phone.W / 2, y += 11, Theme.SUB);
		if (line2 != null) Draw.textC(g, line2, Phone.W / 2, y + 11, Theme.SUB);
	}

	/** Score, level and lives in the row above the playing field. */
	protected final void hud(Gfx g, int score, int level, int lives) {
		int y = Phone.TOP + 3;
		// The word is dropped once the number needs the room.
		g.text(score < 10000 ? "Score " + score : String.valueOf(score), 5, y, Theme.TEXT);
		g.text("Lv " + level, 74, y, Theme.SUB);
		lives(g, Phone.W - 4, y, lives);
	}

	/** Small hearts for remaining lives, right-aligned. */
	protected final void lives(Gfx g, int right, int y, int n) {
		for (int i = 0; i < n; i++) {
			int x = right - 7 - i * 8;
			g.fill(x, y + 1, 2, 2, Theme.RED);
			g.fill(x + 3, y + 1, 2, 2, Theme.RED);
			g.fill(x, y + 2, 5, 2, Theme.RED);
			g.fill(x + 1, y + 4, 3, 1, Theme.RED);
			g.fill(x + 2, y + 5, 1, 1, Theme.RED);
		}
	}
}

package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Elytra Glide: flap to stay in the air and slip through the gaps between the basalt pillars. */
public final class GlideApp extends GameApp {
	public static final String SCORE_KEY = "glide";
	private static final int FIELD_TOP = Phone.TOP + 14;
	private static final int FIELD_H = Phone.BOTTOM - FIELD_TOP;
	private static final double GRAVITY = 0.11;
	private static final double FLAP = -2.0;
	private static final double SPEED = 0.9;
	private static final int PILLAR_W = 16;
	private static final int GAP = 52;
	private static final int SPACING = 66;
	private static final int MAX_CLIMB = 55;
	private static final int FLYER_X = 30;
	private static final int FLYER_W = 9;
	private static final int FLYER_H = 6;

	public enum State { READY, FLYING, OVER }

	private final Random random;
	private State state = State.READY;
	private double y, vy;
	/** Each pillar: {left edge, top of the gap, 1 when already counted}. */
	private final List<double[]> pillars = new ArrayList<>();
	private int score;
	private boolean newBest;
	private long steps;

	public GlideApp() {
		this(new Random());
	}

	public GlideApp(Random random) {
		this.random = random;
		reset();
	}

	@Override
	public String title() {
		return "Elytra Glide";
	}

	public State state() {
		return state;
	}

	public int score() {
		return score;
	}

	private void reset() {
		y = FIELD_H / 2.0 - 10;
		vy = 0;
		score = 0;
		newBest = false;
		pillars.clear();
		double top = (FIELD_H - GAP) / 2.0;
		for (int i = 0; i < 3; i++) {
			top = gapTop(top);
			pillars.add(new double[] {Phone.W + 30 + i * SPACING, top, 0});
		}
	}

	/** The next gap is never further up or down than can be flown in the space between two pillars. */
	private double gapTop(double before) {
		double top = before + random.nextInt(2 * MAX_CLIMB + 1) - MAX_CLIMB;
		return Math.max(12, Math.min(FIELD_H - GAP - 12, top));
	}

	/** One beat of the wings; it also starts a flight and, after a crash, a new one. */
	public void flap() {
		if (state == State.OVER) {
			reset();
			state = State.READY;
			return;
		}
		state = State.FLYING;
		paused = false;
		vy = FLAP;
	}

	@Override
	double stepSeconds() {
		return 1 / 60.0;
	}

	@Override
	void step() {
		steps++;
		if (state != State.FLYING) return;
		vy += GRAVITY;
		y += vy;
		for (double[] p : pillars) p[0] -= SPEED;
		double[] first = pillars.get(0);
		if (first[0] + PILLAR_W < 0) {
			pillars.remove(0);
			double[] last = pillars.get(pillars.size() - 1);
			pillars.add(new double[] {last[0] + SPACING, gapTop(last[1]), 0});
		}
		boolean crashed = y < 0 || y + FLYER_H > FIELD_H;
		for (double[] p : pillars) {
			boolean beside = FLYER_X + FLYER_W > p[0] && FLYER_X < p[0] + PILLAR_W;
			if (beside && (y < p[1] || y + FLYER_H > p[1] + GAP)) crashed = true;
			if (p[2] == 0 && p[0] + PILLAR_W < FLYER_X) {
				p[2] = 1;
				score++;
			}
		}
		if (crashed) {
			state = State.OVER;
			newBest = phone.store.submitScore(SCORE_KEY, score);
			if (newBest) phone.save();
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.ERROR);
		}
	}

	/** For the self-test: flies a number of steps, flapping by itself whenever it sinks below the next gap's middle. */
	public void fly(int count, boolean steer) {
		for (int i = 0; i < count && state != State.OVER; i++) {
			if (steer) {
				double[] next = null;
				for (double[] p : pillars) {
					if (p[0] + PILLAR_W >= FLYER_X) {
						next = p;
						break;
					}
				}
				double aim = next == null ? FIELD_H / 2.0 : next[1] + GAP / 2.0 + 8;
				if (state != State.FLYING || (y + FLYER_H > aim && vy > -1)) flap();
			}
			step();
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		g.text("Score " + score, 5, Phone.TOP + 3, Theme.TEXT);
		Draw.textR(g, "Best " + Math.max(score, phone.store.score(SCORE_KEY)), Phone.W - 5, Phone.TOP + 3, Theme.SUB);

		clip(g, 0, FIELD_TOP, Phone.W, FIELD_H);
		g.gradient(0, FIELD_TOP, Phone.W, FIELD_H, 0xFF3A1418, 0xFF12080A);
		// Embers drifting past, for a sense of speed.
		for (int i = 0; i < 14; i++) {
			int ex = (int) Math.floorMod((long) (i * 53 - steps * (0.3 + i % 3 * 0.2)), Phone.W);
			g.fill(ex, FIELD_TOP + (i * 37) % FIELD_H, 1, 1, 0x80FF8B3D);
		}
		for (double[] p : pillars) {
			int px = (int) Math.round(p[0]), gt = FIELD_TOP + (int) Math.round(p[1]);
			pillar(g, px, FIELD_TOP, gt - FIELD_TOP);
			pillar(g, px, gt + GAP, FIELD_TOP + FIELD_H - gt - GAP);
		}
		int fy = FIELD_TOP + (int) Math.round(y);
		boolean up = vy < 0;
		g.fill(FLYER_X + 3, fy + 1, 4, 4, 0xFFF1D2B0);
		g.fill(FLYER_X, fy + (up ? 0 : 3), 9, 2, 0xFFB9B4D6);
		g.fill(FLYER_X + 1, fy + (up ? 2 : 2), 7, 1, 0xFF8A84B0);
		unclip(g);
		hit(0, FIELD_TOP, Phone.W, FIELD_H, this::flap);

		int cy = FIELD_TOP + FIELD_H / 2;
		if (state == State.READY) overlay(g, cy, "Elytra Glide", "Tap or Space to flap", null);
		else if (state == State.OVER) overlay(g, cy, newBest ? "New best: " + score : "Crashed at " + score, "Tap to fly again", null);
		else if (paused) overlay(g, cy, "Paused", "Tap to go on", null);
	}

	private static void pillar(Gfx g, int x, int y, int h) {
		if (h <= 0) return;
		g.fill(x, y, PILLAR_W, h, 0xFF4A4A52);
		g.fill(x, y, 3, h, 0xFF63636D);
		g.fill(x + PILLAR_W - 3, y, 3, h, 0xFF34343A);
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE || k == Key.W || k == Key.UP || k == Key.ENTER) {
			flap();
			return true;
		}
		if (k == Key.P && state == State.FLYING) {
			paused = !paused;
			return true;
		}
		return false;
	}
}

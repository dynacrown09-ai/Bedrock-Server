package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Danger Dash: an endless run down a three-lane road. A/D or Left/Right change lane, Space jumps.
 * Creepers must be passed in another lane, lava can be jumped, emeralds are worth points.
 */
public final class DashApp extends GameApp {
	public static final String SCORE_KEY = "dash";
	/** Kinds of things on the road. */
	public static final int CREEPER = 0;
	public static final int LAVA = 1;
	public static final int EMERALD = 2;

	private static final int FX = 3;
	private static final int FW = Phone.W - 6;
	private static final int FY = Phone.TOP + 13;
	private static final int FH = Phone.BOTTOM - FY - 2;
	private static final int CX = Phone.W / 2;
	/** Screen rows of the horizon and of the runner's feet. */
	private static final int HORIZON = FY + 46;
	private static final int FEET = FY + FH - 24;
	/** Width of a lane at the runner, in pixels. */
	private static final double LANE = 34;
	/** How far ahead things appear, in road units, and how quickly they shrink with distance. */
	private static final double FAR = 36;
	private static final double DEPTH = 0.15;
	private static final double JUMP_SPEED = 100;
	private static final double GRAVITY = 330;

	private enum State { READY, PLAYING, OVER }

	private static final class Thing {
		int lane;
		int type;
		double d;
		boolean gone;
	}

	private final Random rnd;
	private final List<Thing> things = new ArrayList<>();
	private State state = State.READY;
	private int lane;
	private double lx;
	private double jump;
	private double vy;
	private double dist;
	private double nextRow;
	private double safe;
	private int emeralds;
	private int lives = 3;
	private boolean newBest;
	private int swipeX;
	private int swipeY;
	private long swipeAt;
	private boolean swiped;

	public DashApp() {
		this(System.nanoTime());
	}

	/** A fixed seed gives the same road every time; used by the tests and the screenshots. */
	public DashApp(long seed) {
		rnd = new Random(seed);
		restart();
	}

	@Override
	public String title() {
		return "Danger Dash";
	}

	public int score() {
		return (int) dist + emeralds * 10;
	}

	public int emeralds() {
		return emeralds;
	}

	public int lives() {
		return lives;
	}

	public int level() {
		return 1 + (int) (dist / 150);
	}

	public boolean gameOver() {
		return state == State.OVER;
	}

	public boolean playing() {
		return state == State.PLAYING;
	}

	/** The lane the runner is in or moving to: -1, 0 or 1. */
	public int lane() {
		return lane;
	}

	public boolean inAir() {
		return jump > 0;
	}

	public double distance() {
		return dist;
	}

	/** Distance to the next thing of this kind in a lane that has not been passed yet; 99 when there is none. */
	public double next(int inLane, int type) {
		double best = 99;
		for (Thing t : things) {
			if (!t.gone && t.lane == inLane && t.type == type && t.d > -0.5 && t.d < best) best = t.d;
		}
		return best;
	}

	@Override
	double stepSeconds() {
		return 1 / 120.0;
	}

	/** Road units per second. */
	private double speed() {
		return Math.min(22, 11 + dist / 110.0);
	}

	private void restart() {
		things.clear();
		state = State.READY;
		paused = false;
		lane = 0;
		lx = 0;
		jump = 0;
		vy = 0;
		dist = 0;
		nextRow = 22;
		safe = 0;
		emeralds = 0;
		lives = 3;
		newBest = false;
		fillRoad();
	}

	private void start() {
		if (state == State.READY) state = State.PLAYING;
		paused = false;
	}

	private void fillRoad() {
		while (nextRow <= dist + FAR) {
			row(nextRow - dist);
			// The same time between rows at any speed, so the game gets quicker but stays fair.
			nextRow += speed() * (0.78 + rnd.nextDouble() * 0.22);
		}
	}

	private void add(int inLane, int type, double d) {
		Thing t = new Thing();
		t.lane = inLane;
		t.type = type;
		t.d = d;
		things.add(t);
	}

	/** One row of things across the road. There is always a way through. */
	private void row(double d) {
		int a = rnd.nextInt(3) - 1;
		int b = (a + 2 + rnd.nextInt(2)) % 3 - 1;
		int free = -a - b;
		switch (rnd.nextInt(10)) {
			case 0, 1, 2 -> {
				add(a, CREEPER, d);
				if (rnd.nextInt(3) == 0) add(b, EMERALD, d);
			}
			case 3, 4 -> {
				add(a, CREEPER, d);
				add(b, CREEPER, d);
				if (rnd.nextInt(2) == 0) add(free, EMERALD, d);
			}
			case 5 -> add(a, LAVA, d);
			case 6 -> {
				for (int l = -1; l <= 1; l++) add(l, LAVA, d);
			}
			case 7 -> {
				add(a, CREEPER, d);
				add(b, LAVA, d);
			}
			default -> add(a, EMERALD, d);
		}
	}

	@Override
	void step() {
		double h = stepSeconds();
		double slide = 9 * h;
		lx += Math.max(-slide, Math.min(slide, lane - lx));
		if (state != State.PLAYING) return;

		if (jump > 0 || vy > 0) {
			jump += vy * h;
			vy -= GRAVITY * h;
			if (jump <= 0) {
				jump = 0;
				vy = 0;
			}
		}
		double v = speed() * h;
		dist += v;
		if (safe > 0) safe -= h;
		for (Thing t : things) {
			t.d -= v;
			if (t.gone || Math.abs(t.d) > 0.45 || Math.abs(lx - t.lane) >= 0.5) continue;
			switch (t.type) {
				case EMERALD -> {
					if (jump < 16) {
						t.gone = true;
						emeralds++;
						phone.click();
					}
				}
				case LAVA -> {
					if (jump < 5) hurt(t);
				}
				default -> hurt(t);
			}
		}
		things.removeIf(t -> t.gone || t.d < -2.5);
		fillRoad();
	}

	private void hurt(Thing t) {
		if (safe > 0) return;
		t.gone = true;
		lives--;
		safe = 1.5;
		phone.sound(Host.Sound.ERROR);
		if (lives <= 0) {
			state = State.OVER;
			newBest = phone.store.submitScore(SCORE_KEY, score());
			if (newBest) phone.save();
		}
	}

	private void move(int by) {
		if (state == State.OVER) return;
		start();
		lane = Math.max(-1, Math.min(1, lane + by));
	}

	private void hop() {
		if (state == State.OVER) {
			restart();
			return;
		}
		if (state == State.READY || paused) {
			start();
			return;
		}
		if (jump <= 0) vy = JUMP_SPEED;
	}

	// ---------------------------------------------------------------- drawing

	/** Size of something at distance d compared with at the runner. */
	private static double scale(double d) {
		return 1 / Math.max(0.2, 1 + d * DEPTH);
	}

	private static int rowOf(double s) {
		return HORIZON + (int) Math.round((FEET - HORIZON) * s);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		hud(g, score(), level(), lives);

		g.fill(FX - 1, FY - 1, FW + 2, FH + 1, Theme.LINE);
		clip(g, FX, FY, FW, FH);
		// Dusk sky, far hills, then the ground.
		g.gradient(FX, FY, FW, HORIZON - FY, 0xFF1B0B33, 0xFFC2405A);
		Draw.circle(g, CX + 30, HORIZON - 14, 7, 0xFFFFD27A);
		for (int x = FX; x < FX + FW; x += 4) {
			int hh = (int) Math.round(7 + 4 * Math.sin(x * 0.21) + 3 * Math.sin(x * 0.07 + 1));
			g.fill(x, HORIZON - hh, 4, hh, 0xFF2B1038);
		}
		g.fill(FX, HORIZON, FW, FY + FH - HORIZON, 0xFF120E1A);
		road(g);

		// Far things first; whatever is already behind the runner is drawn over the runner.
		for (int i = things.size() - 1; i >= 0; i--) {
			if (things.get(i).d > 0) thing(g, things.get(i));
		}
		runner(g);
		for (int i = things.size() - 1; i >= 0; i--) {
			if (things.get(i).d <= 0) thing(g, things.get(i));
		}
		unclip(g);

		// Tap the left or right third to change lane, the middle to jump. Registered before the
		// button below, so the button wins where they overlap.
		hit(FX, FY, FW / 3, FH, () -> move(-1));
		hit(FX + FW / 3, FY, FW - 2 * (FW / 3), FH, this::hop);
		hit(FX + FW - FW / 3, FY, FW / 3, FH, () -> move(1));
		int cy = FY + 26;
		if (state == State.OVER) {
			overlay(g, cy + 30, "Game over", "Score " + score() + (newBest ? " - new best!" : ""), "Best " + phone.store.score(SCORE_KEY));
			button(g, mx, my, 30, cy + 54, Phone.W - 60, 16, "Run again", accent(), Theme.WHITE, this::restart);
		} else if (paused) {
			overlay(g, cy, "Paused", "Tap or press P", null);
		} else if (state == State.READY) {
			overlay(g, cy, "Ready?", "A / D: change lane", "Space: jump");
		}
	}

	private void road(Gfx g) {
		int bottom = FY + FH;
		for (int y = HORIZON; y < bottom; y += 2) {
			double s = (y + 1 - HORIZON) / (double) (FEET - HORIZON);
			int half = (int) Math.round(1.5 * LANE * s);
			g.fill(CX - half, y, 2 * half, 2, 0xFF2A2533);
			// Kerbs.
			int kerb = Math.max(1, (int) Math.round(2 * s));
			g.fill(CX - half - kerb, y, kerb, 2, 0xFFE5484D);
			g.fill(CX + half, y, kerb, 2, 0xFFE5484D);
			// Lane lines: dashes that slide towards the runner.
			double d = (1 / s - 1) / DEPTH;
			if (Math.floorMod((int) Math.floor((d + dist) / 1.6), 2) == 0) {
				int off = (int) Math.round(0.5 * LANE * s);
				int lw = Math.max(1, (int) Math.round(1.5 * s));
				g.fill(CX - off - lw / 2, y, lw, 2, 0xFF8A8496);
				g.fill(CX + off - lw / 2, y, lw, 2, 0xFF8A8496);
			}
		}
	}

	private void thing(Gfx g, Thing t) {
		double s = scale(t.d);
		int gx = CX + (int) Math.round(t.lane * LANE * s);
		int gy = rowOf(s);
		switch (t.type) {
			case CREEPER -> {
				int w = Math.max(2, (int) Math.round(20 * s)), h = Math.max(3, (int) Math.round(28 * s));
				int x = gx - w / 2, y = gy - h;
				g.fill(x, y, w, h, 0xFF4CB04A);
				g.fill(x, y + h - Math.max(1, h / 6), w, Math.max(1, h / 6), 0xFF2F7A30);
				if (w >= 8) {
					// The face.
					int u = Math.max(1, w / 8);
					int fy = y + 2 * u;
					g.fill(x + u, fy, 2 * u, 2 * u, 0xFF0E1A0E);
					g.fill(x + w - 3 * u, fy, 2 * u, 2 * u, 0xFF0E1A0E);
					g.fill(x + w / 2 - u, fy + 2 * u, 2 * u, 3 * u, 0xFF0E1A0E);
					g.fill(x + w / 2 - 2 * u, fy + 3 * u, u, 3 * u, 0xFF0E1A0E);
					g.fill(x + w / 2 + u, fy + 3 * u, u, 3 * u, 0xFF0E1A0E);
				}
			}
			case LAVA -> {
				int w = Math.max(2, (int) Math.round(30 * s)), h = Math.max(1, (int) Math.round(7 * s));
				g.fill(gx - w / 2, gy - h / 2, w, h, 0xFFFF7A1A);
				if (h >= 3) g.fill(gx - w / 2 + w / 5, gy - h / 2 + 1, w * 3 / 5, Math.max(1, h / 3), 0xFFFFD23D);
			}
			default -> {
				int w = Math.max(2, (int) Math.round(8 * s));
				int y = gy - (int) Math.round(11 * s) - w;
				g.fill(gx - w / 2, y, w, w + w / 2, 0xFF2FD67A);
				if (w >= 4) {
					g.fill(gx - w / 2 + 1, y + 1, Math.max(1, w / 3), Math.max(1, w / 2), 0xFFB8FFD6);
					g.fill(gx - w / 2, y + w + w / 2 - 1, w, 1, 0xFF178A4A);
				}
			}
		}
	}

	private void runner(Gfx g) {
		int x = CX + (int) Math.round(lx * LANE);
		int feet = FEET - (int) Math.round(jump);
		// Shadow shrinks as the runner leaves the ground.
		int sw = Math.max(4, 14 - (int) (jump / 3));
		g.fill(x - sw / 2, FEET, sw, 2, 0x70000000);
		// Blink while unhurtable after a knock.
		if (safe > 0 && (int) (safe * 10) % 2 == 0) return;
		boolean stride = state == State.PLAYING && jump <= 0 && Math.floorMod((int) Math.floor(dist / 1.2), 2) == 0;
		int shirt = accent();
		// Legs.
		g.fill(x - 4, feet - (stride ? 7 : 5), 3, stride ? 7 : 5, 0xFF2B3A8C);
		g.fill(x + 1, feet - (stride ? 5 : 7), 3, stride ? 5 : 7, 0xFF2B3A8C);
		// Body and arms.
		g.fill(x - 5, feet - 16, 10, 10, shirt);
		g.fill(x - 7, feet - 15, 2, stride ? 6 : 8, Draw.darken(shirt, 0.25f));
		g.fill(x + 5, feet - 15, 2, stride ? 8 : 6, Draw.darken(shirt, 0.25f));
		// Head, seen from behind: hair with a strip of neck.
		g.fill(x - 4, feet - 24, 8, 8, 0xFF4A2E1A);
		g.fill(x - 3, feet - 18, 6, 2, 0xFFE0AC7A);
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean key(Key k) {
		switch (k) {
			case LEFT, A -> move(-1);
			case RIGHT, D -> move(1);
			case SPACE, UP, W, ENTER -> hop();
			case P -> {
				if (state == State.PLAYING) paused = !paused;
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** A swipe sideways changes lane, a swipe upwards jumps: one action per swipe. */
	@Override
	public void drag(int x, int y, int dx, int dy) {
		long now = phone.host.nowMillis();
		if (now - swipeAt > 350) {
			swipeX = 0;
			swipeY = 0;
			swiped = false;
		}
		swipeAt = now;
		swipeX += dx;
		swipeY += dy;
		if (swiped) return;
		if (Math.abs(swipeX) > 14 && Math.abs(swipeX) >= Math.abs(swipeY)) {
			move(swipeX < 0 ? -1 : 1);
			swiped = true;
		} else if (swipeY < -14) {
			hop();
			swiped = true;
		}
	}

	@Override
	public void closed() {
		super.closed();
		if (state != State.PLAYING) paused = false;
	}
}

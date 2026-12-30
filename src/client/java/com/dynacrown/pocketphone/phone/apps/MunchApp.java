package com.dynacrown.pocketphone.phone.apps;

import java.util.Random;

import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Munch: a maze game. Eat every crumb while four mobs hunt you; a golden apple turns the tables
 * for a few seconds. The arrow keys (or W, A and D, or a swipe) steer; S is the key for the large picture.
 */
public final class MunchApp extends GameApp {
	public static final String SCORE_KEY = "munch";

	/** '#' wall, '.' crumb, 'o' golden apple, '-' door of the den, 'G' den, 'P' start, ' ' empty. */
	private static final String[] MAZE = {
		"###############",
		"#o.....#.....o#",
		"#.##.#.#.#.##.#",
		"#....#...#....#",
		"#.##.#.#.#.##.#",
		"#.............#",
		"#.##.##-##.##.#",
		"#.##.#GGG#.##.#",
		"#.##.#####.##.#",
		"#.............#",
		"###.##.#.##.###",
		"#...#.....#...#",
		"#.#.#.###.#.#.#",
		"#.#.........#.#",
		"#.###.###.###.#",
		"#......P......#",
		"#.##.#.#.#.##.#",
		"#o.#.#...#.#.o#",
		"##.#.#####.#.##",
		"#.............#",
		"###############",
	};
	public static final int COLS = 15;
	public static final int ROWS = 21;
	private static final int T = 8;
	private static final int FX = (Phone.W - COLS * T) / 2;
	private static final int FY = Phone.TOP + 13;
	private static final int EXIT_X = 7;
	private static final int EXIT_Y = 5;
	private static final int DEN_X = 7;
	private static final int DEN_Y = 7;

	/** Directions: 0 up, 1 left, 2 down, 3 right. */
	private static final int[] DX = {0, -1, 0, 1};
	private static final int[] DY = {-1, 0, 1, 0};

	private static final int[] WALL_COLORS = {0xFF2F5BD8, 0xFF1F9C7A, 0xFF8A4FD6, 0xFFC8662E, 0xFFB83A6E};
	private static final int[] MOB_COLORS = {0xFF4CC43C, 0xFFFF7A3D, 0xFF35C8E8, 0xFFF06AB0};
	private static final int[][] CORNERS = {{13, 1}, {1, 1}, {13, 19}, {1, 19}};
	private static final int[] WALL_RECTS = wallRects();
	/** Chomper pictures: [mouth 0..2][direction] as seven rows of bits. */
	private static final int[][][] CHOMP = chomp();

	private enum State { READY, PLAYING, HIT, GETSET, CLEAR, OVER }

	private static class Mover {
		int cx, cy;
		int dir = -1;
		/** Progress from (cx,cy) towards the next tile, 0..1. */
		double p;

		double x() {
			return cx + (dir < 0 ? 0 : DX[dir] * p);
		}

		double y() {
			return cy + (dir < 0 ? 0 : DY[dir] * p);
		}

		void place(int x, int y) {
			cx = x;
			cy = y;
			dir = -1;
			p = 0;
		}

		/** Turns around on the spot, wherever between two tiles it is. */
		void reverse() {
			if (dir < 0) return;
			cx += DX[dir];
			cy += DY[dir];
			p = 1 - p;
			dir = (dir + 2) % 4;
		}
	}

	private static final class Mob extends Mover {
		static final int HOME = 0, LEAVING = 1, ROAM = 2;
		final int id;
		int state;
		double wait;
		boolean scared;

		Mob(int id) {
			this.id = id;
		}
	}

	private final Random rng;
	private final byte[] food = new byte[COLS * ROWS];
	private final Mover player = new Mover();
	private final Mob[] mobs = {new Mob(0), new Mob(1), new Mob(2), new Mob(3)};
	private State state = State.READY;
	private int want = -1;
	private int facing = 1;
	private int crumbs;
	private int score;
	private int lives = 3;
	private int level = 1;
	private int combo;
	private double scaredFor;
	private double modeTime;
	private double freeze;
	private double anim;
	private boolean newBest;
	private int swipeX;
	private int swipeY;

	public MunchApp() {
		this(System.nanoTime());
	}

	/** With a fixed seed the mobs always behave the same, which the tests rely on. */
	public MunchApp(long seed) {
		rng = new Random(seed);
		fillFood();
		resetMovers();
	}

	@Override
	public String title() {
		return "Munch";
	}

	public static String[] maze() {
		return MAZE.clone();
	}

	public int score() {
		return score;
	}

	public int lives() {
		return lives;
	}

	public int level() {
		return level;
	}

	public int crumbsLeft() {
		return crumbs;
	}

	public int playerX() {
		return player.cx;
	}

	public int playerY() {
		return player.cy;
	}

	public boolean playing() {
		return state == State.PLAYING;
	}

	public boolean gameOver() {
		return state == State.OVER;
	}

	@Override
	double stepSeconds() {
		return 1 / 60.0;
	}

	// ---------------------------------------------------------------- rules

	private static char at(int x, int y) {
		if (x < 0 || y < 0 || x >= COLS || y >= ROWS) return '#';
		return MAZE[y].charAt(x);
	}

	private static boolean open(int x, int y, boolean door) {
		char c = at(x, y);
		if (c == '#') return false;
		return door || (c != '-' && c != 'G');
	}

	private void fillFood() {
		crumbs = 0;
		for (int y = 0; y < ROWS; y++) {
			for (int x = 0; x < COLS; x++) {
				char c = at(x, y);
				food[y * COLS + x] = (byte) (c == '.' ? 1 : c == 'o' ? 2 : 0);
				if (c == '.' || c == 'o') crumbs++;
			}
		}
	}

	private void resetMovers() {
		for (int y = 0; y < ROWS; y++) {
			int x = MAZE[y].indexOf('P');
			if (x >= 0) player.place(x, y);
		}
		want = -1;
		facing = 1;
		scaredFor = 0;
		modeTime = 0;
		combo = 0;
		double gap = Math.max(1.5, 4.0 - 0.5 * (level - 1));
		for (Mob m : mobs) {
			m.scared = false;
			if (m.id == 0) {
				m.place(EXIT_X, EXIT_Y);
				m.state = Mob.ROAM;
				m.dir = 1;
			} else {
				m.place(DEN_X - 2 + m.id, DEN_Y);
				m.state = Mob.HOME;
				m.wait = gap * m.id - gap / 2;
			}
		}
	}

	private void restart() {
		score = 0;
		lives = 3;
		level = 1;
		newBest = false;
		fillFood();
		resetMovers();
		state = State.READY;
		paused = false;
	}

	private double playerSpeed() {
		return Math.min(6.6, 5.2 + 0.15 * (level - 1));
	}

	private double mobSpeed() {
		return Math.min(6.4, 4.5 + 0.25 * (level - 1));
	}

	private double scareSeconds() {
		return Math.max(2.5, 6.5 - 0.5 * (level - 1));
	}

	private boolean scatter() {
		double scatterFor = level >= 3 ? 3 : 5;
		return modeTime % (scatterFor + 18) < scatterFor;
	}

	@Override
	void step() {
		double h = stepSeconds();
		anim += h;
		switch (state) {
			case HIT -> {
				if ((freeze -= h) <= 0) {
					resetMovers();
					state = State.GETSET;
					freeze = 1.0;
				}
			}
			case GETSET -> {
				if ((freeze -= h) <= 0) state = State.PLAYING;
			}
			case CLEAR -> {
				if ((freeze -= h) <= 0) {
					level++;
					fillFood();
					resetMovers();
					state = State.GETSET;
					freeze = 1.2;
				}
			}
			case PLAYING -> play(h);
			default -> {
				// READY and OVER wait for the player.
			}
		}
	}

	private void play(double h) {
		if (scaredFor > 0) {
			scaredFor -= h;
			if (scaredFor <= 0) {
				for (Mob m : mobs) m.scared = false;
				combo = 0;
			}
		} else {
			modeTime += h;
		}
		movePlayer(h);
		if (crumbs == 0) {
			score += 100;
			state = State.CLEAR;
			freeze = 1.2;
			phone.sound(Host.Sound.NOTIFY);
			return;
		}
		for (Mob m : mobs) moveMob(m, h);
		for (Mob m : mobs) {
			if (m.state == Mob.HOME) continue;
			double dx = m.x() - player.x(), dy = m.y() - player.y();
			if (dx * dx + dy * dy > 0.36) continue;
			if (m.scared) {
				score += 200 << Math.min(3, combo++);
				m.place(DEN_X, DEN_Y);
				m.state = Mob.HOME;
				m.wait = 3;
				m.scared = false;
				phone.click();
			} else {
				lives--;
				phone.sound(Host.Sound.ERROR);
				if (lives <= 0) {
					state = State.OVER;
					newBest = phone.store.submitScore(SCORE_KEY, score);
					if (newBest) phone.save();
				} else {
					state = State.HIT;
					freeze = 1.0;
				}
				return;
			}
		}
	}

	private void movePlayer(double h) {
		Mover m = player;
		if (m.dir >= 0 && want == (m.dir + 2) % 4) m.reverse();
		if (m.dir < 0) {
			if (want < 0 || !open(m.cx + DX[want], m.cy + DY[want], false)) return;
			m.dir = want;
		}
		facing = m.dir;
		m.p += playerSpeed() * h;
		if (m.p < 1) return;
		m.p -= 1;
		m.cx += DX[m.dir];
		m.cy += DY[m.dir];
		eat(m.cx, m.cy);
		if (want >= 0 && open(m.cx + DX[want], m.cy + DY[want], false)) {
			m.dir = want;
		} else if (!open(m.cx + DX[m.dir], m.cy + DY[m.dir], false)) {
			m.dir = -1;
			m.p = 0;
		}
	}

	private void eat(int x, int y) {
		byte f = food[y * COLS + x];
		if (f == 0) return;
		food[y * COLS + x] = 0;
		crumbs--;
		if (f == 1) {
			score += 10;
			return;
		}
		score += 50;
		scaredFor = scareSeconds();
		combo = 0;
		for (Mob m : mobs) {
			if (m.state != Mob.ROAM) continue;
			if (!m.scared) m.reverse();
			m.scared = true;
		}
		phone.click();
	}

	private void moveMob(Mob m, double h) {
		if (m.state == Mob.HOME) {
			if ((m.wait -= h) <= 0) m.state = Mob.LEAVING;
			return;
		}
		if (m.dir < 0) {
			m.dir = choose(m);
			if (m.dir < 0) return;
		}
		m.p += (m.scared ? 2.8 : mobSpeed()) * h;
		if (m.p < 1) return;
		m.p -= 1;
		m.cx += DX[m.dir];
		m.cy += DY[m.dir];
		if (m.state == Mob.LEAVING && m.cx == EXIT_X && m.cy == EXIT_Y) m.state = Mob.ROAM;
		int d = choose(m);
		if (d < 0) {
			m.dir = -1;
			m.p = 0;
		} else {
			m.dir = d;
		}
	}

	/** Picks the next direction at a tile: never straight back unless there is no other way. */
	private int choose(Mob m) {
		boolean door = m.state == Mob.LEAVING;
		int back = m.dir < 0 ? -1 : (m.dir + 2) % 4;
		int[] opts = new int[4];
		int n = 0;
		for (int d = 0; d < 4; d++) {
			if (d != back && open(m.cx + DX[d], m.cy + DY[d], door)) opts[n++] = d;
		}
		if (n == 0) return back >= 0 && open(m.cx + DX[back], m.cy + DY[back], door) ? back : -1;
		if (n == 1) return opts[0];

		int tx, ty;
		if (door) {
			tx = EXIT_X;
			ty = EXIT_Y;
		} else if (m.scared || (m.id == 3 && !scatter())) {
			return opts[rng.nextInt(n)];
		} else if (scatter()) {
			tx = CORNERS[m.id][0];
			ty = CORNERS[m.id][1];
		} else {
			tx = player.cx;
			ty = player.cy;
			if (m.id == 1 && player.dir >= 0) {
				// Tries to get in front of the player.
				tx += DX[player.dir] * 3;
				ty += DY[player.dir] * 3;
			} else if (m.id == 2) {
				// Loses its nerve when it gets close.
				int ddx = m.cx - tx, ddy = m.cy - ty;
				if (ddx * ddx + ddy * ddy < 25) {
					tx = CORNERS[m.id][0];
					ty = CORNERS[m.id][1];
				}
			}
		}
		int best = opts[0];
		int bestD = Integer.MAX_VALUE;
		for (int i = 0; i < n; i++) {
			int ax = m.cx + DX[opts[i]] - tx, ay = m.cy + DY[opts[i]] - ty;
			int d = ax * ax + ay * ay;
			if (d < bestD) {
				bestD = d;
				best = opts[i];
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- picture

	/** Walls as rectangles (x, y, w, h in field pixels), neighbours merged so there are few of them. */
	private static int[] wallRects() {
		int[] out = new int[4 * COLS * ROWS * 2];
		int n = 0;
		for (int y = 0; y < ROWS; y++) {
			for (int pass = 0; pass < 2; pass++) {
				if (pass == 1 && y == ROWS - 1) break;
				int x = 0;
				while (x < COLS) {
					boolean on = pass == 0 ? at(x, y) == '#' : at(x, y) == '#' && at(x, y + 1) == '#';
					if (!on) {
						x++;
						continue;
					}
					int x0 = x;
					while (x < COLS && (pass == 0 ? at(x, y) == '#' : at(x, y) == '#' && at(x, y + 1) == '#')) x++;
					out[n++] = x0 * T + 1;
					out[n++] = pass == 0 ? y * T + 1 : y * T + T - 1;
					out[n++] = (x - x0) * T - 2;
					out[n++] = pass == 0 ? T - 2 : 2;
				}
			}
		}
		return java.util.Arrays.copyOf(out, n);
	}

	private static int[][][] chomp() {
		int[] start = {2, 1, 0, 0, 0, 1, 2};
		int[][][] out = new int[3][4][7];
		for (int mouth = 0; mouth < 3; mouth++) {
			for (int d = 0; d < 4; d++) {
				for (int j = 0; j < 7; j++) {
					int bits = 0;
					for (int i = start[j]; i < 7 - start[j]; i++) {
						// u points out of the mouth, v across it.
						int u = DX[d] * (i - 3) + DY[d] * (j - 3);
						int v = DX[d] != 0 ? j - 3 : i - 3;
						boolean gap = mouth == 1 ? u > 0 && Math.abs(v) * 2 <= u : mouth == 2 && u >= 0 && Math.abs(v) <= u;
						if (!gap) bits |= 1 << i;
					}
					out[mouth][d][j] = bits;
				}
			}
		}
		return out;
	}

	private static int px(double tiles) {
		return (int) Math.round(tiles * T);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		hud(g, score, level, lives);

		int fw = COLS * T, fh = ROWS * T;
		g.fill(FX, FY, fw, fh, 0xFF07080D);
		boolean flash = state == State.CLEAR && (int) (anim * 6) % 2 == 0;
		int wall = flash ? Theme.WHITE : WALL_COLORS[(level - 1) % WALL_COLORS.length];
		for (int i = 0; i < WALL_RECTS.length; i += 4) {
			g.fill(FX + WALL_RECTS[i], FY + WALL_RECTS[i + 1], WALL_RECTS[i + 2], WALL_RECTS[i + 3], wall);
		}
		boolean blink = (int) (anim * 4) % 2 == 0;
		for (int y = 0; y < ROWS; y++) {
			for (int x = 0; x < COLS; x++) {
				if (at(x, y) == '-') g.fill(FX + x * T, FY + y * T + 3, T, 2, 0xFFE9A0C8);
				byte f = food[y * COLS + x];
				if (f == 1) {
					g.fill(FX + x * T + 3, FY + y * T + 3, 2, 2, 0xFFFFD9A0);
				} else if (f == 2 && (blink || paused || state != State.PLAYING)) {
					g.fill(FX + x * T + 2, FY + y * T + 1, 4, 6, 0xFFFFC83D);
					g.fill(FX + x * T + 1, FY + y * T + 2, 6, 4, 0xFFFFC83D);
					g.fill(FX + x * T + 2, FY + y * T + 2, 2, 2, 0xFFFFF0B0);
				}
			}
		}
		for (Mob m : mobs) mob(g, m);
		if (state != State.HIT || (int) (anim * 8) % 2 == 0) chomper(g);

		// Registered before the button below, so the button wins where they overlap.
		hit(FX, FY, fw, fh, () -> {
			if (state == State.OVER) return;
			if (paused) paused = false;
			else if (state == State.PLAYING) paused = true;
		});
		int cy = FY + fh / 2 + 28;
		if (state == State.OVER) {
			overlay(g, cy - 8, "Game over", "Score " + score + (newBest ? " - new best!" : ""), "Best " + phone.store.score(SCORE_KEY));
			button(g, mx, my, 30, cy + 16, Phone.W - 60, 16, "Play again", accent(), Theme.WHITE, this::restart);
		} else if (paused) {
			overlay(g, cy, "Paused", "Tap or press P", null);
		} else if (state == State.READY) {
			overlay(g, cy, "Munch", "Arrow keys: move", "P: pause");
		} else if (state == State.GETSET) {
			overlay(g, cy, level > 1 && lives == 3 ? "Level " + level : "Ready!", null, null);
		}
	}

	private void chomper(Gfx g) {
		int x = FX + px(player.x()), y = FY + px(player.y());
		int mouth = player.dir < 0 ? 1 : new int[] {0, 1, 2, 1}[(int) (anim * 12) % 4];
		int[] rows = CHOMP[mouth][facing];
		for (int j = 0; j < 7; j++) {
			int bits = rows[j];
			int i = 0;
			while (i < 7) {
				if ((bits >> i & 1) == 0) {
					i++;
					continue;
				}
				int i0 = i;
				while (i < 7 && (bits >> i & 1) != 0) i++;
				g.fill(x + i0, y + j, i - i0, 1, 0xFFFFD21F);
			}
		}
	}

	private void mob(Gfx g, Mob m) {
		int x = FX + px(m.x()), y = FY + px(m.y());
		boolean ending = m.scared && scaredFor < 1.5 && (int) (anim * 8) % 2 == 0;
		int body = m.scared ? (ending ? 0xFFE8ECF5 : 0xFF2B3FB0) : MOB_COLORS[m.id];
		g.fill(x + 1, y, 5, 1, body);
		g.fill(x, y + 1, 7, 5, body);
		boolean step = (int) (anim * 6) % 2 == 0;
		for (int i = step ? 0 : 1; i < 7; i += 2) g.fill(x + i, y + 6, 1, 1, body);
		if (m.scared) {
			int face = ending ? 0xFFD63A2F : 0xFFFFD9C0;
			g.fill(x + 2, y + 2, 1, 1, face);
			g.fill(x + 4, y + 2, 1, 1, face);
			g.fill(x + 1, y + 4, 5, 1, face);
			return;
		}
		g.fill(x + 1, y + 2, 2, 2, Theme.WHITE);
		g.fill(x + 4, y + 2, 2, 2, Theme.WHITE);
		// The pupils look where the mob is going.
		int d = m.dir < 0 ? 2 : m.dir;
		int ex = DX[d] > 0 ? 1 : 0, ey = DY[d] < 0 ? 0 : 1;
		g.fill(x + 1 + ex, y + 2 + ey, 1, 1, 0xFF10131A);
		g.fill(x + 4 + ex, y + 2 + ey, 1, 1, 0xFF10131A);
	}

	// ---------------------------------------------------------------- input

	private void steer(int d) {
		if (state == State.OVER) return;
		want = d;
		if (paused) paused = false;
		if (state == State.READY) state = State.PLAYING;
	}

	@Override
	public boolean key(Key k) {
		switch (k) {
			case W, UP -> steer(0);
			case A, LEFT -> steer(1);
			case DOWN -> steer(2);
			case D, RIGHT -> steer(3);
			case P -> {
				if (state == State.PLAYING) paused = !paused;
			}
			case SPACE, ENTER -> {
				if (state == State.OVER) restart();
				else if (paused) paused = false;
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** A swipe steers too, for playing without a keyboard. */
	@Override
	public void drag(int x, int y, int dx, int dy) {
		swipeX += dx;
		swipeY += dy;
		if (Math.abs(swipeX) < 5 && Math.abs(swipeY) < 5) return;
		if (Math.abs(swipeX) > Math.abs(swipeY)) steer(swipeX < 0 ? 1 : 3);
		else steer(swipeY < 0 ? 0 : 2);
		swipeX = 0;
		swipeY = 0;
	}

	@Override
	public void closed() {
		super.closed();
		if (state != State.PLAYING) paused = false;
	}
}

package com.dynacrown.dynalaptop.core;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;

/**
 * The games of a router, for two to four players of whom any may be a bot. The server plays them
 * (this class); the screens only show them and say what their player does.
 *
 * <ul>
 * <li><b>Trails</b>: each light leaves a wall behind it; whoever runs into a wall, a trail or the
 * edge is out.</li>
 * <li><b>Tank Battle</b>: tanks between walls and bricks; a shot takes one of three lives and
 * breaks a brick.</li>
 * <li><b>Ping Pong</b>: a bat on each of the four sides; who lets the ball past loses one of
 * three lives, and a side without a player is a wall.</li>
 * <li><b>Snakes</b>: apples make a snake longer; whoever runs into a snake or the edge is out.</li>
 * <li><b>Painters</b>: every square walked on takes the walker's colour; after 45 seconds the
 * most squares win.</li>
 * </ul>
 */
public final class Arena {
	public static final int COLS = 36, ROWS = 24, SEATS = 4;
	/** Server ticks between two steps, before the first step of a round, and that a finished round is shown. */
	public static final int STEP_TICKS = 3, READY_TICKS = 40, OVER_TICKS = 60;
	public static final String LOBBY = "lobby", RUN = "run", OVER = "over";
	public static final String TRAILS = "trails", TANKS = "tanks", PONG = "pong", SNAKES = "snakes", PAINT = "paint";
	public static final String[] GAMES = {TRAILS, TANKS, PONG, SNAKES, PAINT};
	public static final String[] NAMES = {"Trails", "Tank Battle", "Ping Pong", "Snakes", "Painters"};
	/** The board of Tank Battle and Painters: fewer and larger squares. */
	public static final int WIDE_COLS = 18, WIDE_ROWS = 12;
	/** The table of Ping Pong in dots, the length of a bat on a side and at an end, and the ball. */
	public static final int FIELD_W = 144, FIELD_H = 96, PAD_SIDE = 24, PAD_END = 32, BALL = 3;
	/** What a screen sends with its player's turn besides a way to go (0 to 3): let go, shoot, and the bat to that dot (AIM + dot). */
	public static final int STOP = -1, FIRE = 4, AIM = 10;
	public static final int LIVES = 3, TANK_TICKS = 4, SHOT_TICKS = 2, PAINT_SECONDS = 45, SNAKE_SECONDS = 120;
	private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
	private static final int[][] WIDE_START = {{1, 1, 1}, {WIDE_COLS - 2, WIDE_ROWS - 2, 3}, {WIDE_COLS - 2, 1, 2}, {1, WIDE_ROWS - 2, 0}};
	/** The ground of Tank Battle: '#' a wall, '+' a brick that a shot breaks. */
	static final String[] TANK_MAP = {
			"..................",
			"....+........+....",
			"..#.+..####..+.#..",
			"..#....+..+....#..",
			"......++..++......",
			".++..#......#..++.",
			".++..#......#..++.",
			"......++..++......",
			"..#....+..+....#..",
			"..#.+..####..+.#..",
			"....+........+....",
			".................."};
	/** Where each seat begins, and which way it looks. */
	private static final int[][] START = {{6, 6, 1}, {COLS - 7, ROWS - 7, 3}, {COLS - 7, 6, 2}, {6, ROWS - 7, 0}};

	public static final class Seat {
		/** Null for a bot. */
		public UUID id;
		public String name = "";
		public boolean taken, bot, alive;
		public int score, x, y, dir, next;
		/** Lives in Tank Battle and Ping Pong, the length of a snake, the squares of a painter. */
		public int hp;
		/** The way the player holds down (or STOP), and a way that was pressed and let go before the next step. */
		public int want = STOP, tap = STOP;
		/** Ping Pong: the middle of the bat along its side, in dots, and where the mouse wants it (or -1). */
		public int pad, aim = -1;
		/** Tank Battle: the player wants to shoot; a shot is under way, where, and which way. */
		public boolean fire, shot;
		public int sx, sy, sdir;
		int grow;
		final ArrayDeque<int[]> body = new ArrayDeque<>();
	}

	public final Seat[] seats = new Seat[SEATS];
	private final char[] grid = new char[COLS * ROWS];
	private final Random random = new Random(11);
	private String state = LOBBY, winner = "", game = TRAILS;
	private int wait, ticks, left, serve;
	private double bx, by, vx, vy;

	public Arena() {
		for (int i = 0; i < SEATS; i++) seats[i] = new Seat();
		Arrays.fill(grid, '.');
	}

	public String state() {
		return state;
	}

	public String winner() {
		return winner;
	}

	public String game() {
		return game;
	}

	public String gameName() {
		return NAMES[Arrays.asList(GAMES).indexOf(game)];
	}

	private boolean wide() {
		return TANKS.equals(game) || PAINT.equals(game);
	}

	public int cols() {
		return wide() ? WIDE_COLS : COLS;
	}

	public int rows() {
		return wide() ? WIDE_ROWS : ROWS;
	}

	/** Another game for the next round. Null when it is chosen, else why not. */
	public String pick(String name) {
		if (!LOBBY.equals(state)) return "A round is on.";
		for (String g : GAMES) {
			if (g.equals(name)) {
				game = g;
				Arrays.fill(grid, '.');
				return null;
			}
		}
		return "There is no such game.";
	}

	/** True for a game whose board changes in ways a screen cannot work out from where the players are. */
	public boolean boardMoves() {
		return !TRAILS.equals(game);
	}

	public int seated() {
		int n = 0;
		for (Seat s : seats) if (s.taken) n++;
		return n;
	}

	public int seatOf(UUID id) {
		for (int i = 0; i < SEATS; i++) if (seats[i].taken && !seats[i].bot && id.equals(seats[i].id)) return i;
		return -1;
	}

	private int free() {
		for (int i = 0; i < SEATS; i++) if (!seats[i].taken) return i;
		return -1;
	}

	private void clear(Seat s) {
		s.id = null;
		s.name = "";
		s.taken = s.bot = s.alive = false;
		s.score = 0;
		s.shot = s.fire = false;
		for (int[] c : s.body) grid[c[1] * COLS + c[0]] = '.';
		s.body.clear();
	}

	/** Null when the player sits now, else why not. */
	public String sit(UUID id, String name) {
		if (seatOf(id) >= 0) return null;
		if (!LOBBY.equals(state)) return "A round is on. Wait for it to end.";
		int i = free();
		if (i < 0) return "All four seats are taken.";
		Seat s = seats[i];
		clear(s);
		s.id = id;
		s.name = name;
		s.taken = true;
		return null;
	}

	/** The player gets up; in a round their light goes out and its trail stays. True when they had a seat. */
	public boolean stand(UUID id) {
		int i = seatOf(id);
		if (i < 0) return false;
		boolean running = RUN.equals(state) && seats[i].alive;
		clear(seats[i]);
		if (running) settle();
		if (!OVER.equals(state) && humans() == 0) {
			// Nobody is left to watch the bots: the table is empty again.
			for (Seat s : seats) clear(s);
			state = LOBBY;
		}
		return true;
	}

	private int humans() {
		int n = 0;
		for (Seat s : seats) if (s.taken && !s.bot) n++;
		return n;
	}

	public String addBot() {
		if (!LOBBY.equals(state)) return "A round is on.";
		int i = free();
		if (i < 0) return "All four seats are taken.";
		Seat s = seats[i];
		clear(s);
		s.taken = s.bot = true;
		int n = 1;
		for (Seat other : seats) if (other.bot && other != s) n++;
		s.name = "Bot " + n;
		return null;
	}

	public boolean removeBot() {
		if (!LOBBY.equals(state)) return false;
		for (int i = SEATS - 1; i >= 0; i--) {
			if (seats[i].bot) {
				clear(seats[i]);
				return true;
			}
		}
		return false;
	}

	public String start() {
		if (!LOBBY.equals(state)) return "A round is on already.";
		if (seated() < 2) return gameName() + " needs two players. Ask somebody to join, or add a bot.";
		Arrays.fill(grid, '.');
		if (TANKS.equals(game)) for (int r = 0; r < WIDE_ROWS; r++) TANK_MAP[r].getChars(0, WIDE_COLS, grid, r * WIDE_COLS);
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			s.alive = s.taken;
			s.want = s.tap = STOP;
			s.aim = -1;
			s.fire = s.shot = false;
			s.body.clear();
			s.grow = s.hp = 0;
			if (!s.taken) continue;
			int[] from = wide() ? WIDE_START[i] : START[i];
			s.x = from[0];
			s.y = from[1];
			s.dir = s.next = from[2];
			switch (game) {
				case TANKS -> s.hp = LIVES;
				case PONG -> {
					s.hp = LIVES;
					s.pad = (i < 2 ? FIELD_H : FIELD_W) / 2;
					s.x = s.y = 0;
				}
				case SNAKES -> {
					s.body.add(new int[] {s.x, s.y});
					s.grow = 3;
					s.hp = 1;
					grid[s.y * COLS + s.x] = (char) ('0' + i);
				}
				default -> {
					s.hp = 1;
					grid[s.y * cols() + s.x] = (char) ('0' + i);
				}
			}
		}
		if (SNAKES.equals(game)) for (int i = 0; i < 3; i++) apple();
		state = RUN;
		winner = "";
		wait = READY_TICKS;
		ticks = 0;
		left = PAINT.equals(game) ? PAINT_SECONDS * 20 : SNAKES.equals(game) ? SNAKE_SECONDS * 20 : 0;
		if (PONG.equals(game)) serve();
		return null;
	}

	/**
	 * What the player does: a way to go (0 up, 1 right, 2 down, 3 left), STOP when the key is let
	 * go, FIRE, or AIM and a dot for the bat. A light and a snake go that way at the next step and
	 * never straight back; a tank and a painter go that way for as long as it is held.
	 */
	public void turn(UUID id, int dir) {
		int i = seatOf(id);
		if (i < 0 || !RUN.equals(state)) return;
		Seat s = seats[i];
		if (TRAILS.equals(game) || SNAKES.equals(game)) {
			if (dir >= 0 && dir <= 3 && dir != (s.dir + 2) % 4) s.next = dir;
		} else if (dir >= AIM) {
			if (PONG.equals(game)) s.aim = Math.min(dir - AIM, Math.max(FIELD_W, FIELD_H));
		} else if (dir == FIRE) {
			s.fire = true;
		} else if (dir >= STOP && dir <= 3) {
			s.want = dir;
			if (dir != STOP) {
				s.tap = dir;
				s.aim = -1;
			}
		}
	}

	private boolean open(int x, int y) {
		return x >= 0 && y >= 0 && x < COLS && y < ROWS && grid[y * COLS + x] == '.';
	}

	/** How many free squares lie straight ahead from there, up to twelve. */
	private int room(int x, int y, int dir) {
		int n = 0;
		while (n < 12 && open(x + DX[dir] * (n + 1), y + DY[dir] * (n + 1))) n++;
		return n;
	}

	private void think(Seat s) {
		int ahead = room(s.x, s.y, s.dir), left = room(s.x, s.y, (s.dir + 3) % 4), right = room(s.x, s.y, (s.dir + 1) % 4);
		if (ahead >= 2 && random.nextInt(14) != 0) return;
		if (ahead > left && ahead > right) return;
		if (left == right && left > 0) s.next = (s.dir + (random.nextBoolean() ? 1 : 3)) % 4;
		else if (left > right) s.next = (s.dir + 3) % 4;
		else if (right > 0) s.next = (s.dir + 1) % 4;
	}

	private void step() {
		int[] nx = new int[SEATS], ny = new int[SEATS];
		boolean[] out = new boolean[SEATS];
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!s.alive) continue;
			if (s.bot) think(s);
			s.dir = s.next;
			nx[i] = s.x + DX[s.dir];
			ny[i] = s.y + DY[s.dir];
			out[i] = !open(nx[i], ny[i]);
		}
		// Two lights that want the same square both go out.
		for (int i = 0; i < SEATS; i++) {
			for (int k = i + 1; k < SEATS; k++) {
				if (seats[i].alive && seats[k].alive && nx[i] == nx[k] && ny[i] == ny[k]) out[i] = out[k] = true;
			}
		}
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!s.alive) continue;
			if (out[i]) {
				s.alive = false;
			} else {
				s.x = nx[i];
				s.y = ny[i];
				grid[s.y * COLS + s.x] = (char) ('0' + i);
			}
		}
		settle();
	}

	/** Ends the round when one light or none is left. */
	private void settle() {
		if (!RUN.equals(state)) return;
		int alive = 0;
		Seat last = null;
		for (Seat s : seats) {
			if (s.taken && s.alive) {
				alive++;
				last = s;
			}
		}
		if (alive > 1) return;
		state = OVER;
		wait = OVER_TICKS;
		winner = alive == 1 ? last.name : "";
		if (alive == 1) last.score++;
	}

	// ------------------------------------------------------------------ Snakes

	private boolean free(int x, int y) {
		if (x < 0 || y < 0 || x >= COLS || y >= ROWS) return false;
		char c = grid[y * COLS + x];
		return c == '.' || c == '*';
	}

	private void apple() {
		for (int tries = 0; tries < 300; tries++) {
			int at = random.nextInt(COLS * ROWS);
			if (grid[at] == '.') {
				grid[at] = '*';
				return;
			}
		}
	}

	private void thinkSnake(Seat s) {
		int ax = -1, ay = -1, near = Integer.MAX_VALUE;
		for (int i = 0; i < COLS * ROWS; i++) {
			if (grid[i] != '*') continue;
			int d = Math.abs(i % COLS - s.x) + Math.abs(i / COLS - s.y);
			if (d < near) {
				near = d;
				ax = i % COLS;
				ay = i / COLS;
			}
		}
		int best = -1, least = Integer.MAX_VALUE;
		for (int turn : new int[] {0, 3, 1}) {
			int d = (s.dir + turn) % 4, x = s.x + DX[d], y = s.y + DY[d];
			if (!free(x, y)) continue;
			int ways = 0, room = 0;
			for (int k = 0; k < 4; k++) if (free(x + DX[k], y + DY[k])) ways++;
			while (room < 3 && free(x + DX[d] * (room + 1), y + DY[d] * (room + 1))) room++;
			int cost = (ax < 0 ? 0 : (Math.abs(ax - x) + Math.abs(ay - y)) * 2) - room * 3 + (turn == 0 ? 0 : 1) + (ways == 0 ? 60 : 0);
			if (cost < least) {
				least = cost;
				best = d;
			}
		}
		if (best >= 0) s.next = best;
	}

	private void snakes() {
		int[] nx = new int[SEATS], ny = new int[SEATS];
		boolean[] out = new boolean[SEATS];
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!s.alive) continue;
			if (s.bot) thinkSnake(s);
			s.dir = s.next;
			nx[i] = s.x + DX[s.dir];
			ny[i] = s.y + DY[s.dir];
			out[i] = !free(nx[i], ny[i]);
		}
		for (int i = 0; i < SEATS; i++) {
			for (int k = i + 1; k < SEATS; k++) {
				if (seats[i].alive && seats[k].alive && nx[i] == nx[k] && ny[i] == ny[k]) out[i] = out[k] = true;
			}
		}
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!s.alive) continue;
			if (out[i]) {
				// A snake that is out leaves the board: its room is the others' again.
				s.alive = false;
				for (int[] c : s.body) grid[c[1] * COLS + c[0]] = '.';
				s.body.clear();
				continue;
			}
			boolean ate = grid[ny[i] * COLS + nx[i]] == '*';
			s.x = nx[i];
			s.y = ny[i];
			grid[s.y * COLS + s.x] = (char) ('0' + i);
			s.body.addFirst(new int[] {s.x, s.y});
			if (ate) {
				s.grow += 3;
				apple();
			}
			if (s.grow > 0) {
				s.grow--;
			} else {
				int[] tail = s.body.removeLast();
				grid[tail[1] * COLS + tail[0]] = '.';
			}
			s.hp = s.body.size();
		}
		settle();
	}

	// ------------------------------------------------------------------ Tank Battle

	private boolean onWide(int x, int y) {
		return x >= 0 && y >= 0 && x < WIDE_COLS && y < WIDE_ROWS;
	}

	private Seat tankAt(int x, int y, Seat but) {
		for (Seat t : seats) if (t != but && t.taken && t.alive && t.x == x && t.y == y) return t;
		return null;
	}

	private boolean hit(Seat s, int x, int y) {
		Seat t = tankAt(x, y, s);
		if (t == null) return false;
		if (--t.hp <= 0) t.alive = false;
		s.shot = false;
		return true;
	}

	private void fly(Seat s) {
		if (hit(s, s.sx, s.sy)) return;
		int x = s.sx + DX[s.sdir], y = s.sy + DY[s.sdir];
		if (!onWide(x, y) || grid[y * WIDE_COLS + x] == '#') {
			s.shot = false;
			return;
		}
		if (grid[y * WIDE_COLS + x] == '+') {
			grid[y * WIDE_COLS + x] = '.';
			s.shot = false;
			return;
		}
		if (hit(s, x, y)) return;
		s.sx = x;
		s.sy = y;
	}

	/** The way to the first step of the shortest way there over ground and bricks, or -1. */
	private int way(int fx, int fy, int tx, int ty) {
		int[] first = new int[WIDE_COLS * WIDE_ROWS];
		Arrays.fill(first, -1);
		ArrayDeque<Integer> open = new ArrayDeque<>();
		first[fy * WIDE_COLS + fx] = 9;
		open.add(fy * WIDE_COLS + fx);
		while (!open.isEmpty()) {
			int at = open.poll(), x = at % WIDE_COLS, y = at / WIDE_COLS;
			if (x == tx && y == ty) return first[at] == 9 ? -1 : first[at];
			for (int d = 0; d < 4; d++) {
				int nx = x + DX[d], ny = y + DY[d];
				if (!onWide(nx, ny) || first[ny * WIDE_COLS + nx] >= 0 || grid[ny * WIDE_COLS + nx] == '#') continue;
				first[ny * WIDE_COLS + nx] = first[at] == 9 ? d : first[at];
				open.add(ny * WIDE_COLS + nx);
			}
		}
		return -1;
	}

	/** The way to look to have the other tank straight ahead, no further than eight squares and with nothing between, or -1. */
	private int sight(Seat s, Seat t) {
		if (s.x != t.x && s.y != t.y || Math.abs(s.x - t.x) + Math.abs(s.y - t.y) > 8) return -1;
		int d = s.x == t.x ? (t.y < s.y ? 0 : 2) : (t.x > s.x ? 1 : 3);
		for (int x = s.x + DX[d], y = s.y + DY[d]; x != t.x || y != t.y; x += DX[d], y += DY[d]) if (grid[y * WIDE_COLS + x] != '.') return -1;
		return d;
	}

	private void thinkTank(Seat s) {
		s.want = STOP;
		Seat foe = null;
		for (Seat t : seats) {
			if (t == s || !t.taken || !t.alive) continue;
			if (foe == null || Math.abs(t.x - s.x) + Math.abs(t.y - s.y) < Math.abs(foe.x - s.x) + Math.abs(foe.y - s.y)) foe = t;
		}
		if (foe == null) return;
		int see = sight(s, foe);
		if (see >= 0) {
			// It takes a bot a moment to aim: time to drive out of the way.
			s.dir = see;
			if (random.nextInt(5) == 0) s.fire = true;
			return;
		}
		// A bot is in no hurry: one step in three it stands and looks.
		if (random.nextInt(3) == 0) return;
		int d = random.nextInt(9) == 0 ? random.nextInt(4) : way(s.x, s.y, foe.x, foe.y);
		if (d < 0) return;
		int x = s.x + DX[d], y = s.y + DY[d];
		if (onWide(x, y) && grid[y * WIDE_COLS + x] == '+') {
			s.dir = d;
			s.fire = true;
		} else {
			s.want = d;
		}
	}

	private boolean tanks() {
		boolean changed = false;
		for (Seat s : seats) {
			if (!s.taken || !s.alive || !s.fire) continue;
			s.fire = false;
			if (s.shot) continue;
			s.shot = true;
			s.sx = s.x;
			s.sy = s.y;
			s.sdir = s.dir;
			changed = true;
		}
		if (ticks % SHOT_TICKS == 0) {
			for (Seat s : seats) {
				if (!s.shot) continue;
				fly(s);
				changed = true;
			}
		}
		if (ticks % TANK_TICKS == 0) {
			for (Seat s : seats) {
				if (!s.taken || !s.alive) continue;
				if (s.bot) thinkTank(s);
				int d = s.want >= 0 ? s.want : s.tap;
				s.tap = STOP;
				if (d < 0) continue;
				s.dir = d;
				int x = s.x + DX[d], y = s.y + DY[d];
				if (onWide(x, y) && grid[y * WIDE_COLS + x] == '.' && tankAt(x, y, s) == null) {
					s.x = x;
					s.y = y;
				}
				changed = true;
			}
		}
		settle();
		return changed || !RUN.equals(state);
	}

	// ------------------------------------------------------------------ Painters

	private void thinkPaint(Seat s, int seat) {
		s.want = STOP;
		if (random.nextInt(10) == 0) {
			s.want = random.nextInt(4);
			return;
		}
		int[] first = new int[WIDE_COLS * WIDE_ROWS];
		Arrays.fill(first, -1);
		ArrayDeque<Integer> open = new ArrayDeque<>();
		first[s.y * WIDE_COLS + s.x] = 9;
		open.add(s.y * WIDE_COLS + s.x);
		int turn = random.nextInt(4);
		while (!open.isEmpty()) {
			int at = open.poll(), x = at % WIDE_COLS, y = at / WIDE_COLS;
			if (grid[at] != (char) ('0' + seat)) {
				s.want = first[at] == 9 ? STOP : first[at];
				return;
			}
			for (int k = 0; k < 4; k++) {
				int d = (k + turn) % 4, nx = x + DX[d], ny = y + DY[d];
				if (!onWide(nx, ny) || first[ny * WIDE_COLS + nx] >= 0 || tankAt(nx, ny, s) != null) continue;
				first[ny * WIDE_COLS + nx] = first[at] == 9 ? d : first[at];
				open.add(ny * WIDE_COLS + nx);
			}
		}
	}

	private void paint() {
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!s.taken || !s.alive) continue;
			if (s.bot) thinkPaint(s, i);
			int d = s.want >= 0 ? s.want : s.tap;
			s.tap = STOP;
			if (d < 0) continue;
			s.dir = d;
			int x = s.x + DX[d], y = s.y + DY[d];
			if (!onWide(x, y) || tankAt(x, y, s) != null) continue;
			s.x = x;
			s.y = y;
			grid[y * WIDE_COLS + x] = (char) ('0' + i);
		}
		for (Seat s : seats) s.hp = 0;
		for (int i = 0; i < WIDE_COLS * WIDE_ROWS; i++) if (grid[i] >= '0' && grid[i] <= '3' && seats[grid[i] - '0'].taken) seats[grid[i] - '0'].hp++;
	}

	/** The time of a round is up: the most squares win, or the longest snake. Two with the same win nothing. */
	private void timeUp() {
		Seat best = null;
		boolean shared = false;
		for (Seat s : seats) {
			if (!s.taken || !s.alive) continue;
			if (best == null || s.hp > best.hp) {
				best = s;
				shared = false;
			} else if (s.hp == best.hp) {
				shared = true;
			}
		}
		state = OVER;
		wait = OVER_TICKS;
		winner = best == null || shared ? "" : best.name;
		if (best != null && !shared) best.score++;
	}

	// ------------------------------------------------------------------ Ping Pong

	private boolean bat(int seat) {
		return seats[seat].taken && seats[seat].alive;
	}

	/** The ball begins in the middle and goes to one of the players. */
	private void serve() {
		bx = FIELD_W / 2.0;
		by = FIELD_H / 2.0;
		int[] who = new int[SEATS];
		int n = 0;
		for (int i = 0; i < SEATS; i++) {
			if (bat(i)) who[n++] = i;
			// How far beside the ball a bot holds its bat, this time.
			seats[i].next = random.nextInt(17) - 8;
		}
		int to = n == 0 ? 0 : who[random.nextInt(n)];
		double along = 1.9, across = random.nextDouble() * 2.0 - 1.0;
		vx = to == 0 ? -along : to == 1 ? along : across;
		vy = to == 2 ? -along : to == 3 ? along : across;
		speed(2.0);
		serve = 25;
	}

	/** Gives the ball that speed, and enough of it towards every side that has a bat. */
	private void speed(double to) {
		double now = Math.hypot(vx, vy);
		if (now < 0.01) {
			vx = to;
			now = to;
		}
		vx *= to / now;
		vy *= to / now;
		double leastX = bat(0) || bat(1) ? 0.9 : 0.35, leastY = bat(2) || bat(3) ? 0.9 : 0.35;
		if (Math.abs(vx) < leastX) vx = vx < 0 ? -leastX : leastX;
		if (Math.abs(vy) < leastY) vy = vy < 0 ? -leastY : leastY;
	}

	private void pong() {
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			if (!bat(i)) continue;
			int length = i < 2 ? FIELD_H : FIELD_W, half = (i < 2 ? PAD_SIDE : PAD_END) / 2;
			// The table is longer than it is high: the bats at its ends have further to go, and go faster.
			int goal = -1, fast = i < 2 ? 4 : 6;
			if (s.bot) {
				// A bot looks at the ball only when it comes its way and is near.
				double away = i == 0 ? bx : i == 1 ? FIELD_W - bx : i == 2 ? by : FIELD_H - by;
				boolean coming = serve == 0 && (i == 0 ? vx < 0 : i == 1 ? vx > 0 : i == 2 ? vy < 0 : vy > 0) && away < 60;
				goal = coming ? (int) Math.round(i < 2 ? by : bx) + s.next : length / 2;
				fast = coming ? (i < 2 ? 2 : 3) : 1;
			} else if (s.aim >= 0) {
				goal = s.aim;
			} else if (s.want >= 0) {
				goal = s.want == 0 || s.want == 3 ? 0 : length;
				fast = i < 2 ? 3 : 4;
			}
			if (goal >= 0) s.pad = Math.abs(goal - s.pad) <= fast ? goal : s.pad + (goal > s.pad ? fast : -fast);
			s.pad = Math.max(half, Math.min(length - half, s.pad));
		}
		if (serve > 0) {
			serve--;
			return;
		}
		bx += vx;
		by += vy;
		for (int i = 0; i < SEATS; i++) {
			double far = i == 0 ? bx : i == 1 ? FIELD_W - bx : i == 2 ? by : FIELD_H - by;
			double going = i == 0 ? -vx : i == 1 ? vx : i == 2 ? -vy : vy;
			if (going <= 0) continue;
			Seat s = seats[i];
			double along = i < 2 ? by : bx;
			int half = (i < 2 ? PAD_SIDE : PAD_END) / 2;
			double spin = 0;
			if (!bat(i)) {
				if (far > 1.5) continue;
			} else if (far <= 3.5 && far + going >= 0 && Math.abs(along - s.pad) <= half + 1.5) {
				spin = (along - s.pad) / half;
			} else {
				if (far < -4) {
					if (--s.hp <= 0) s.alive = false;
					settle();
					if (RUN.equals(state)) serve();
					return;
				}
				continue;
			}
			double was = Math.hypot(vx, vy);
			if (i < 2) {
				vx = -vx;
				vy += spin * 0.9;
			} else {
				vy = -vy;
				vx += spin * 0.9;
			}
			speed(Math.min(4.5, bat(i) ? was * 1.07 : was));
		}
	}

	/** Where the ball is, in dots from the top left of the table. */
	public int ballX() {
		return (int) Math.round(bx);
	}

	public int ballY() {
		return (int) Math.round(by);
	}

	/** One tick of the server. True when the screens are to be told the state again. */
	public boolean tick() {
		if (RUN.equals(state)) {
			if (wait > 0) {
				wait--;
				return wait % 20 == 0;
			}
			if (TANKS.equals(game)) {
				ticks++;
				return tanks();
			}
			if (PONG.equals(game)) {
				ticks++;
				pong();
				return true;
			}
			if (left > 0 && --left == 0) {
				timeUp();
				return true;
			}
			if (++ticks % STEP_TICKS != 0) return false;
			if (TRAILS.equals(game)) step();
			else if (SNAKES.equals(game)) snakes();
			else paint();
			return true;
		}
		if (OVER.equals(state) && --wait <= 0) {
			state = LOBBY;
			for (Seat s : seats) {
				s.alive = false;
				s.shot = false;
				if (humans() == 0) clear(s);
			}
			return true;
		}
		return false;
	}

	/** The board as text: a dot for a free square, the number of the seat for a trail, a snake or paint, '#' a wall, '+' a brick, '*' an apple. */
	public String grid() {
		return new String(grid, 0, cols() * rows());
	}

	/**
	 * Everything a screen needs but the board: the state, who won, the seconds until the start, and
	 * the four seats; then the game, the seconds it still lasts (or -1), the shots or the ball
	 * ("x,y;x,y"), and for each seat which way it looks (in Ping Pong: where its bat is) and its lives.
	 */
	public String line() {
		String[] p = new String[4 + SEATS * 6 + 3 + SEATS * 2];
		p[0] = Wire.ARENA;
		p[1] = state;
		p[2] = winner;
		p[3] = "" + (RUN.equals(state) ? (wait + 19) / 20 : 0);
		StringBuilder shots = new StringBuilder();
		if (PONG.equals(game)) shots.append(ballX()).append(',').append(ballY());
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			int at = 4 + i * 6;
			p[at] = s.name;
			p[at + 1] = !s.taken ? "-" : s.bot ? "b" : "p";
			p[at + 2] = "" + s.score;
			p[at + 3] = s.alive ? "1" : "0";
			p[at + 4] = "" + s.x;
			p[at + 5] = "" + s.y;
			int more = 4 + SEATS * 6 + 3 + i * 2;
			p[more] = "" + (PONG.equals(game) ? s.pad : s.dir);
			p[more + 1] = "" + s.hp;
			if (TANKS.equals(game) && s.shot) shots.append(shots.length() > 0 ? ";" : "").append(s.sx).append(',').append(s.sy);
		}
		p[4 + SEATS * 6] = game;
		p[4 + SEATS * 6 + 1] = "" + (left > 0 && RUN.equals(state) ? (left + 19) / 20 : -1);
		p[4 + SEATS * 6 + 2] = shots.toString();
		return Wire.join(p);
	}
}

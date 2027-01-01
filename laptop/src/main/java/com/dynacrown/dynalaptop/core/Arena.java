package com.dynacrown.dynalaptop.core;

import java.util.Arrays;
import java.util.Random;
import java.util.UUID;

/**
 * Trails, the game of a router: up to four players steer a light over one board, and each light
 * leaves a wall behind it. Whoever runs into a wall, a trail or the edge is out; the last one
 * moving wins the round. The server plays it (this class); the screens only show it and say
 * which way their player turns.
 */
public final class Arena {
	public static final int COLS = 36, ROWS = 24, SEATS = 4;
	/** Server ticks between two steps, before the first step of a round, and that a finished round is shown. */
	public static final int STEP_TICKS = 3, READY_TICKS = 40, OVER_TICKS = 60;
	public static final String LOBBY = "lobby", RUN = "run", OVER = "over";
	private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
	/** Where each seat begins, and which way it looks. */
	private static final int[][] START = {{6, 6, 1}, {COLS - 7, ROWS - 7, 3}, {COLS - 7, 6, 2}, {6, ROWS - 7, 0}};

	public static final class Seat {
		/** Null for a bot. */
		public UUID id;
		public String name = "";
		public boolean taken, bot, alive;
		public int score, x, y, dir, next;
	}

	public final Seat[] seats = new Seat[SEATS];
	private final char[] grid = new char[COLS * ROWS];
	private final Random random = new Random(11);
	private String state = LOBBY, winner = "";
	private int wait, ticks;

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
		if (seated() < 2) return "Trails needs two players. Ask somebody to join, or add a bot.";
		Arrays.fill(grid, '.');
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			s.alive = s.taken;
			if (!s.taken) continue;
			s.x = START[i][0];
			s.y = START[i][1];
			s.dir = s.next = START[i][2];
			grid[s.y * COLS + s.x] = (char) ('0' + i);
		}
		state = RUN;
		winner = "";
		wait = READY_TICKS;
		ticks = 0;
		return null;
	}

	/** The player wants to go that way (0 up, 1 right, 2 down, 3 left) at the next step; never straight back. */
	public void turn(UUID id, int dir) {
		int i = seatOf(id);
		if (i < 0 || dir < 0 || dir > 3 || !RUN.equals(state)) return;
		if (dir != (seats[i].dir + 2) % 4) seats[i].next = dir;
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

	/** One tick of the server. True when the screens are to be told the state again. */
	public boolean tick() {
		if (RUN.equals(state)) {
			if (wait > 0) {
				wait--;
				return wait % 20 == 0;
			}
			if (++ticks % STEP_TICKS != 0) return false;
			step();
			return true;
		}
		if (OVER.equals(state) && --wait <= 0) {
			state = LOBBY;
			for (Seat s : seats) {
				s.alive = false;
				if (humans() == 0) clear(s);
			}
			return true;
		}
		return false;
	}

	/** The board as text: a dot for a free square, the number of the seat for a trail. */
	public String grid() {
		return new String(grid);
	}

	/** Everything a screen needs but the board: the state, who won, the seconds until the start, and the four seats. */
	public String line() {
		String[] p = new String[4 + SEATS * 6];
		p[0] = Wire.ARENA;
		p[1] = state;
		p[2] = winner;
		p[3] = "" + (RUN.equals(state) ? (wait + 19) / 20 : 0);
		for (int i = 0; i < SEATS; i++) {
			Seat s = seats[i];
			int at = 4 + i * 6;
			p[at] = s.name;
			p[at + 1] = !s.taken ? "-" : s.bot ? "b" : "p";
			p[at + 2] = "" + s.score;
			p[at + 3] = s.alive ? "1" : "0";
			p[at + 4] = "" + s.x;
			p[at + 5] = "" + s.y;
		}
		return Wire.join(p);
	}
}

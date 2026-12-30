package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Snake: steer with the arrow keys (S is the key for the large picture), eat apples, do not hit the wall or yourself. */
public final class SnakeApp extends GameApp {
	public static final String SCORE_KEY = "snake";
	public static final int COLS = 20;
	public static final int ROWS = 28;
	private static final int CELL = 6;
	private static final int FX = (Phone.W - COLS * CELL) / 2;
	private static final int FY = Phone.TOP + 13;

	private enum State { READY, PLAYING, OVER }

	private final Random rnd;
	/** Cells of the snake, head first; a cell is y * COLS + x. */
	private final Deque<Integer> body = new ArrayDeque<>();
	private final boolean[] taken = new boolean[COLS * ROWS];
	private final Deque<int[]> turns = new ArrayDeque<>();
	private State state = State.READY;
	private int dx = 1;
	private int dy;
	private int food;
	private int score;
	private boolean newBest;
	private int swipeX;
	private int swipeY;
	private long swipeAt;

	public SnakeApp() {
		this(System.nanoTime());
	}

	public SnakeApp(long seed) {
		rnd = new Random(seed);
		restart();
	}

	@Override
	public String title() {
		return "Snake";
	}

	public int score() {
		return score;
	}

	public int length() {
		return body.size();
	}

	public boolean gameOver() {
		return state == State.OVER;
	}

	public boolean playing() {
		return state == State.PLAYING;
	}

	public int headX() {
		return body.peekFirst() % COLS;
	}

	public int headY() {
		return body.peekFirst() / COLS;
	}

	public int foodX() {
		return food % COLS;
	}

	public int foodY() {
		return food / COLS;
	}

	/** True when the snake would die by moving its head to this cell. */
	public boolean blocked(int x, int y) {
		if (x < 0 || y < 0 || x >= COLS || y >= ROWS) return true;
		// The tail cell is free by the time the head gets there.
		return taken[y * COLS + x] && y * COLS + x != body.peekLast();
	}

	/** Faster as the snake grows. */
	@Override
	double stepSeconds() {
		return Math.max(0.07, 0.15 - (body.size() - 4) * 0.002);
	}

	private void restart() {
		body.clear();
		java.util.Arrays.fill(taken, false);
		turns.clear();
		for (int i = 0; i < 4; i++) {
			int c = (ROWS / 2) * COLS + COLS / 2 - 2 - i;
			body.addLast(c);
			taken[c] = true;
		}
		dx = 1;
		dy = 0;
		score = 0;
		newBest = false;
		state = State.READY;
		paused = false;
		placeFood();
	}

	private void placeFood() {
		int free = COLS * ROWS - body.size();
		if (free <= 0) {
			food = -1;
			return;
		}
		int n = rnd.nextInt(free);
		for (int c = 0; c < taken.length; c++) {
			if (!taken[c] && n-- == 0) {
				food = c;
				return;
			}
		}
	}

	@Override
	void step() {
		if (state != State.PLAYING) return;
		int[] t = turns.poll();
		if (t != null) {
			dx = t[0];
			dy = t[1];
		}
		int x = headX() + dx, y = headY() + dy;
		if (blocked(x, y)) {
			state = State.OVER;
			phone.sound(Host.Sound.ERROR);
			newBest = phone.store.submitScore(SCORE_KEY, score);
			if (newBest) phone.save();
			return;
		}
		int c = y * COLS + x;
		if (c == food) {
			score += 10;
			phone.click();
		} else {
			taken[body.pollLast()] = false;
		}
		body.addFirst(c);
		taken[c] = true;
		if (c == food) placeFood();
	}

	/** Asks for a turn; turns are carried out one per step, and never straight back. */
	private void steer(int nx, int ny) {
		if (state == State.OVER) return;
		int[] last = turns.peekLast();
		int cx = last != null ? last[0] : dx, cy = last != null ? last[1] : dy;
		if (nx == -cx && ny == -cy) return;
		if (state == State.READY) state = State.PLAYING;
		paused = false;
		if (nx == cx && ny == cy) return;
		if (turns.size() < 2) turns.add(new int[] {nx, ny});
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		int y0 = Phone.TOP + 3;
		g.text("Score " + score, 5, y0, Theme.TEXT);
		String best = "Best " + Math.max(score, phone.store.score(SCORE_KEY));
		g.text(best, Phone.W - 5 - g.textWidth(best), y0, Theme.SUB);

		int fw = COLS * CELL, fh = ROWS * CELL;
		g.fill(FX - 1, FY - 1, fw + 2, fh + 2, Theme.LINE);
		g.fill(FX, FY, fw, fh, 0xFF0B140D);
		if (food >= 0) {
			int ax = FX + foodX() * CELL, ay = FY + foodY() * CELL;
			g.fill(ax + 1, ay + 1, 4, 4, Theme.RED);
			g.fill(ax, ay + 2, 6, 2, Theme.RED);
			g.fill(ax + 3, ay, 2, 1, 0xFF6BE08A);
		}
		int i = 0;
		for (int c : body) {
			int x = FX + c % COLS * CELL, y = FY + c / COLS * CELL;
			if (i == 0) {
				g.fill(x, y, CELL, CELL, 0xFFB6F27A);
				// Eyes on the side the snake is heading.
				int ex = dx > 0 ? 4 : dx < 0 ? 1 : 1, ey = dy > 0 ? 4 : dy < 0 ? 1 : 1;
				g.fill(x + ex, y + ey, 1, 1, 0xFF0B140D);
				g.fill(x + (dx != 0 ? ex : 4), y + (dy != 0 ? ey : 4), 1, 1, 0xFF0B140D);
			} else {
				g.fill(x, y, CELL - 1, CELL - 1, i % 2 == 0 ? 0xFF6FCB4A : 0xFF5BB53C);
			}
			i++;
		}

		hit(FX, FY, fw, fh, () -> {
			if (state == State.READY) state = State.PLAYING;
			paused = false;
		});
		int cy = FY + fh / 2 - 30;
		if (state == State.OVER) {
			overlay(g, cy, "Game over", "Score " + score + (newBest ? " - new best!" : ""), "Length " + body.size());
			button(g, mx, my, 30, cy + 26, Phone.W - 60, 16, "Play again", accent(), Theme.WHITE, this::restart);
		} else if (paused) {
			overlay(g, cy, "Paused", "Tap or press P", null);
		} else if (state == State.READY) {
			overlay(g, cy, "Ready", "Arrow keys", "to steer");
		}
	}

	@Override
	public boolean key(Key k) {
		switch (k) {
			case LEFT, A -> steer(-1, 0);
			case RIGHT, D -> steer(1, 0);
			case UP, W -> steer(0, -1);
			case DOWN -> steer(0, 1);
			case SPACE, ENTER -> {
				if (state == State.OVER) restart();
				else if (state == State.READY) state = State.PLAYING;
				else paused = !paused;
			}
			case P -> {
				if (state == State.PLAYING) paused = !paused;
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** Swiping steers: the snake turns the way the finger moves. */
	@Override
	public void drag(int x, int y, int ddx, int ddy) {
		long now = phone.host.nowMillis();
		if (now - swipeAt > 350) {
			swipeX = 0;
			swipeY = 0;
		}
		swipeAt = now;
		swipeX += ddx;
		swipeY += ddy;
		if (Math.abs(swipeX) < 10 && Math.abs(swipeY) < 10) return;
		if (Math.abs(swipeX) >= Math.abs(swipeY)) steer(swipeX < 0 ? -1 : 1, 0);
		else steer(0, swipeY < 0 ? -1 : 1);
		swipeX = 0;
		swipeY = 0;
	}

	@Override
	public void closed() {
		super.closed();
		if (state != State.PLAYING) paused = false;
	}
}

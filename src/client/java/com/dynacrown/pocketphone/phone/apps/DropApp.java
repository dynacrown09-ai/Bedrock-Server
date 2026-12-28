package com.dynacrown.pocketphone.phone.apps;

import java.util.Random;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Block Drop: falling shapes of four blocks; a full row disappears. */
public final class DropApp extends GameApp {
	public static final String SCORE_KEY = "drop";
	public static final int COLS = 10;
	public static final int ROWS = 18;
	/** Index of the square shape in {@link #SHAPES}. */
	public static final int SQUARE = 1;
	private static final int CELL = 8;
	private static final int X0 = 5;
	private static final int Y0 = Phone.TOP + 14;
	/** Each shape: the size of the box it turns in, then four blocks as x, y. */
	private static final int[][] SHAPES = {
		{4, 0, 1, 1, 1, 2, 1, 3, 1},
		{2, 0, 0, 1, 0, 0, 1, 1, 1},
		{3, 1, 0, 0, 1, 1, 1, 2, 1},
		{3, 1, 0, 2, 0, 0, 1, 1, 1},
		{3, 0, 0, 1, 0, 1, 1, 2, 1},
		{3, 0, 0, 0, 1, 1, 1, 2, 1},
		{3, 2, 0, 0, 1, 1, 1, 2, 1},
	};
	/** Diamond, gold, amethyst, emerald, redstone, lapis, copper. */
	private static final int[] COLORS = {0xFF5ED4F5, 0xFFFFC83D, 0xFFB48CFF, 0xFF3CCB7F, 0xFFE5484D, 0xFF3D6BFF, 0xFFE0834A};
	private static final int[] POINTS = {0, 40, 100, 300, 1200};

	public enum State { READY, PLAYING, OVER }

	private final Random random;
	private final int[] board = new int[COLS * ROWS];
	private State state = State.READY;
	private int kind, next;
	private int[] blocks = new int[8];
	private int px, py;
	private int score, lines;
	private int wait;
	private boolean newBest;

	public DropApp() {
		this(new Random());
	}

	public DropApp(Random random) {
		this.random = random;
		next = random.nextInt(SHAPES.length);
	}

	@Override
	public String title() {
		return "Block Drop";
	}

	public State state() {
		return state;
	}

	public int score() {
		return score;
	}

	public int lines() {
		return lines;
	}

	public int level() {
		return 1 + lines / 10;
	}

	/** True when a block has come to rest there. */
	/** The row of the falling shape's box; grows as it falls. */
	public int fallen() {
		return py;
	}

	public boolean filled(int col, int row) {
		return board[row * COLS + col] != 0;
	}

	public void start() {
		java.util.Arrays.fill(board, 0);
		score = 0;
		lines = 0;
		newBest = false;
		state = State.PLAYING;
		paused = false;
		spawn();
	}

	private void spawn() {
		kind = next;
		next = random.nextInt(SHAPES.length);
		System.arraycopy(SHAPES[kind], 1, blocks, 0, 8);
		px = (COLS - SHAPES[kind][0]) / 2;
		py = 0;
		wait = 0;
		if (!fits(blocks, px, py)) {
			state = State.OVER;
			newBest = phone.store.submitScore(SCORE_KEY, score);
			if (newBest) phone.save();
			phone.sound(Host.Sound.ERROR);
		}
	}

	private boolean fits(int[] b, int x, int y) {
		for (int i = 0; i < 8; i += 2) {
			int cx = x + b[i], cy = y + b[i + 1];
			if (cx < 0 || cx >= COLS || cy < 0 || cy >= ROWS || board[cy * COLS + cx] != 0) return false;
		}
		return true;
	}

	public boolean move(int dx) {
		if (state != State.PLAYING || !fits(blocks, px + dx, py)) return false;
		px += dx;
		return true;
	}

	/** A quarter turn to the right; next to a wall the shape may shift a little to make room. */
	public boolean rotate() {
		if (state != State.PLAYING) return false;
		int size = SHAPES[kind][0];
		int[] turned = new int[8];
		for (int i = 0; i < 8; i += 2) {
			turned[i] = size - 1 - blocks[i + 1];
			turned[i + 1] = blocks[i];
		}
		for (int shift : new int[] {0, -1, 1, -2, 2}) {
			if (fits(turned, px + shift, py)) {
				blocks = turned;
				px += shift;
				return true;
			}
		}
		return false;
	}

	/** One row down; when it cannot fall further it comes to rest. Returns false when it rested. */
	public boolean down() {
		if (state != State.PLAYING) return false;
		if (fits(blocks, px, py + 1)) {
			py++;
			return true;
		}
		rest();
		return false;
	}

	public void drop() {
		if (state != State.PLAYING) return;
		while (fits(blocks, px, py + 1)) py++;
		rest();
	}

	private void rest() {
		for (int i = 0; i < 8; i += 2) board[(py + blocks[i + 1]) * COLS + px + blocks[i]] = kind + 1;
		int cleared = 0;
		for (int row = ROWS - 1; row >= 0; row--) {
			boolean full = true;
			for (int c = 0; c < COLS; c++) full &= board[row * COLS + c] != 0;
			if (!full) continue;
			System.arraycopy(board, 0, board, COLS, row * COLS);
			java.util.Arrays.fill(board, 0, COLS, 0);
			cleared++;
			row++;
		}
		if (cleared > 0) {
			score += POINTS[cleared] * level();
			lines += cleared;
			phone.click();
		}
		spawn();
	}

	@Override
	double stepSeconds() {
		return 1 / 60.0;
	}

	@Override
	void step() {
		if (state != State.PLAYING) return;
		// Level 1 falls a row in 0.8 s; each level is a little quicker, down to a twelfth of a second.
		int every = Math.max(5, 48 - (level() - 1) * 4);
		if (++wait >= every) {
			wait = 0;
			down();
		}
	}

	private void go() {
		if (state != State.PLAYING) start();
		else paused = false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		g.text("Score " + score, 5, Phone.TOP + 3, Theme.TEXT);

		g.fill(X0 - 1, Y0 - 1, COLS * CELL + 2, ROWS * CELL + 2, Theme.LINE);
		g.fill(X0, Y0, COLS * CELL, ROWS * CELL, 0xFF0B0D11);
		for (int i = 0; i < board.length; i++) {
			if (board[i] != 0) block(g, X0 + i % COLS * CELL, Y0 + i / COLS * CELL, COLORS[board[i] - 1]);
		}
		if (state == State.PLAYING) {
			int ghost = py;
			while (fits(blocks, px, ghost + 1)) ghost++;
			for (int i = 0; i < 8; i += 2) {
				g.fill(X0 + (px + blocks[i]) * CELL + 1, Y0 + (ghost + blocks[i + 1]) * CELL + 1, CELL - 2, CELL - 2, 0xFF20242C);
			}
			for (int i = 0; i < 8; i += 2) block(g, X0 + (px + blocks[i]) * CELL, Y0 + (py + blocks[i + 1]) * CELL, COLORS[kind]);
		}

		int sx = X0 + COLS * CELL + 5;
		g.text("NEXT", sx, Y0, Theme.DIM);
		Draw.round(g, sx, Y0 + 10, 31, 22, 4, Theme.CARD);
		int[] n = SHAPES[next];
		for (int i = 1; i < 9; i += 2) block(g, sx + 4 + n[i] * 6, Y0 + 14 + n[i + 1] * 6, 6, COLORS[next]);
		g.text("LINES", sx, Y0 + 40, Theme.DIM);
		g.text(String.valueOf(lines), sx, Y0 + 50, Theme.TEXT);
		g.text("LEVEL", sx, Y0 + 66, Theme.DIM);
		g.text(String.valueOf(level()), sx, Y0 + 76, Theme.TEXT);
		g.text("BEST", sx, Y0 + 92, Theme.DIM);
		g.text(String.valueOf(Math.max(score, phone.store.score(SCORE_KEY))), sx, Y0 + 102, Theme.TEXT);

		// Buttons for fingers; the keys do the same.
		int by = Y0 + ROWS * CELL + 4, bh = Phone.BOTTOM - by - 2;
		String[] labels = {"<", "Turn", ">", "Drop"};
		int[] xs = {5, 28, 63, 86}, ws = {21, 33, 21, 35};
		Runnable[] acts = {() -> move(-1), this::rotate, () -> move(1), this::drop};
		for (int i = 0; i < 4; i++) {
			Runnable act = acts[i];
			button(g, mx, my, xs[i], by, ws[i], bh, labels[i], Theme.CARD_HI, Theme.TEXT, () -> {
				if (state == State.PLAYING && !paused) act.run();
				else go();
			});
		}

		int cy = Y0 + ROWS * CELL / 2;
		if (state == State.READY) overlay(g, cy, "Block Drop", "Tap or Space to start", null);
		else if (state == State.OVER) overlay(g, cy, newBest ? "New best: " + score : "Game over: " + score, "Tap to play again", null);
		else if (paused) overlay(g, cy, "Paused", "Tap to go on", null);
		if (state != State.PLAYING || paused) hit(X0, Y0, COLS * CELL, ROWS * CELL, this::go);
	}

	private static void block(Gfx g, int x, int y, int color) {
		block(g, x, y, CELL, color);
	}

	private static void block(Gfx g, int x, int y, int size, int color) {
		g.fill(x, y, size - 1, size - 1, color);
		g.fill(x, y, size - 1, 1, Draw.lighten(color, 0.35f));
		g.fill(x, y + size - 2, size - 1, 1, Draw.darken(color, 0.35f));
	}

	@Override
	public boolean key(Key k) {
		if (state != State.PLAYING || paused) {
			if (k == Key.SPACE || k == Key.ENTER || k == Key.P) {
				go();
				return true;
			}
			return false;
		}
		switch (k) {
			case LEFT, A -> move(-1);
			case RIGHT, D -> move(1);
			case UP, W -> rotate();
			case DOWN, S -> down();
			case SPACE, ENTER -> drop();
			case P -> paused = true;
			default -> {
				return false;
			}
		}
		return true;
	}
}

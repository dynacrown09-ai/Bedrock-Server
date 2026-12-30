package com.dynacrown.pocketphone.phone.apps;

import java.util.Random;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Ore Merge: slide all the ores one way; two of a kind fuse into the next ore. The aim is
 * netherite. Played with the arrow keys or swipes (S is the key for the large picture); there is no clock.
 */
public final class MergeApp extends App {
	@Override
	public boolean game() {
		return true;
	}

	public static final String SCORE_KEY = "merge";
	public static final int LEFT = 0;
	public static final int RIGHT = 1;
	public static final int UP = 2;
	public static final int DOWN = 3;
	private static final int N = 4;
	private static final int TILE = 26;
	private static final int GAP = 3;
	private static final int BOARD = N * TILE + (N + 1) * GAP;
	private static final int BX = (Phone.W - BOARD) / 2;
	private static final int BY = Phone.TOP + 17;
	/** Rank 1 is coal; rank 10 (netherite) is the goal. */
	private static final String[] ORES = {"", "Coal", "Copper", "Iron", "Gold", "Redstone", "Lapis", "Emerald", "Diamond", "Obsidian", "Netherite", "Nether Star", "Beacon"};
	private static final int[] COLORS = {0xFF242934, 0xFF3A3F4B, 0xFFC9753D, 0xFFD8C2A8, 0xFFF2C230, 0xFFD62B2B, 0xFF2B55C8, 0xFF22B560, 0xFF3FD9D2, 0xFF3B2A5E, 0xFF5A4A4A, 0xFFF4F0C8, 0xFF8AF0FF};
	public static final int GOAL = 10;

	private final Random rnd;
	private final int[] cells = new int[N * N];
	private int score;
	private boolean over;
	private boolean reached;
	private boolean newBest;
	private int swipeX;
	private int swipeY;
	private long swipeAt;
	private boolean swiped;

	public MergeApp() {
		this(System.nanoTime());
	}

	public MergeApp(long seed) {
		rnd = new Random(seed);
		restart();
	}

	@Override
	public String title() {
		return "Ore Merge";
	}

	public int score() {
		return score;
	}

	public boolean gameOver() {
		return over;
	}

	/** Rank of the ore in a cell (0 = empty); row 0 is the top. */
	public int cell(int col, int row) {
		return cells[row * N + col];
	}

	/** Puts a board in place, row by row; for the tests. */
	public void set(int... ranks) {
		System.arraycopy(ranks, 0, cells, 0, Math.min(ranks.length, cells.length));
		over = !canMove();
	}

	public int best() {
		int b = 0;
		for (int c : cells) b = Math.max(b, c);
		return b;
	}

	public static String oreName(int rank) {
		return ORES[Math.max(0, Math.min(ORES.length - 1, rank))];
	}

	private void restart() {
		java.util.Arrays.fill(cells, 0);
		score = 0;
		over = false;
		reached = false;
		newBest = false;
		spawn();
		spawn();
	}

	private void spawn() {
		int free = 0;
		for (int c : cells) {
			if (c == 0) free++;
		}
		if (free == 0) return;
		int n = rnd.nextInt(free);
		for (int i = 0; i < cells.length; i++) {
			if (cells[i] == 0 && n-- == 0) {
				cells[i] = rnd.nextInt(10) == 0 ? 2 : 1;
				return;
			}
		}
	}

	private boolean canMove() {
		for (int r = 0; r < N; r++) {
			for (int c = 0; c < N; c++) {
				int v = cells[r * N + c];
				if (v == 0) return true;
				if (c + 1 < N && cells[r * N + c + 1] == v) return true;
				if (r + 1 < N && cells[(r + 1) * N + c] == v) return true;
			}
		}
		return false;
	}

	/** Slides everything one way. Returns false when nothing could move. */
	public boolean move(int dir) {
		if (over) return false;
		boolean moved = false;
		int[] line = new int[N];
		for (int k = 0; k < N; k++) {
			// Read one row or column, starting from the side the ores slide towards.
			for (int i = 0; i < N; i++) line[i] = cells[index(dir, k, i)];
			int[] out = new int[N];
			int n = 0;
			boolean fused = false;
			for (int i = 0; i < N; i++) {
				if (line[i] == 0) continue;
				if (n > 0 && !fused && out[n - 1] == line[i] && line[i] < ORES.length - 1) {
					out[n - 1]++;
					score += 1 << out[n - 1];
					fused = true;
				} else {
					out[n++] = line[i];
					fused = false;
				}
			}
			for (int i = 0; i < N; i++) {
				if (out[i] != line[i]) moved = true;
				cells[index(dir, k, i)] = out[i];
			}
		}
		if (!moved) return false;
		spawn();
		if (best() >= GOAL && !reached) {
			reached = true;
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.NOTIFY);
			phone.toast("Netherite! Keep going?");
		}
		if (!canMove()) {
			over = true;
			newBest = phone.store.submitScore(SCORE_KEY, score);
			if (newBest) phone.save();
		}
		return true;
	}

	/** Cell number of position i (0 = where the ores pile up) in line k for a direction. */
	private static int index(int dir, int k, int i) {
		return switch (dir) {
			case LEFT -> k * N + i;
			case RIGHT -> k * N + (N - 1 - i);
			case UP -> i * N + k;
			default -> (N - 1 - i) * N + k;
		};
	}

	private void slide(int dir) {
		if (move(dir)) phone.click();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y0 = Phone.TOP + 4;
		g.text("Score " + score, 5, y0, Theme.TEXT);
		String best = "Best " + Math.max(score, phone.store.score(SCORE_KEY));
		g.text(best, Phone.W - 5 - g.textWidth(best), y0, Theme.SUB);

		Draw.round(g, BX, BY, BOARD, BOARD, 5, Theme.CARD);
		for (int r = 0; r < N; r++) {
			for (int c = 0; c < N; c++) {
				int v = cells[r * N + c];
				int x = BX + GAP + c * (TILE + GAP), y = BY + GAP + r * (TILE + GAP);
				int col = COLORS[Math.min(v, COLORS.length - 1)];
				Draw.round(g, x, y, TILE, TILE, 4, col);
				if (v == 0) continue;
				// A lighter top edge and a few specks make it read as a block of ore.
				g.fill(x + 3, y + 1, TILE - 6, 1, Draw.lighten(col, 0.25f));
				int speck = Draw.lighten(col, 0.4f);
				g.fill(x + 4, y + 5, 2, 2, speck);
				g.fill(x + TILE - 7, y + 4, 2, 2, speck);
				g.fill(x + 5, y + TILE - 7, 2, 2, speck);
				g.fill(x + TILE - 8, y + TILE - 8, 2, 2, speck);
				int value = 1 << v;
				String s = value >= 1024 ? value / 1024 + "K" : String.valueOf(value);
				boolean dark = v == 3 || v == 4 || v == 8 || v >= 11;
				Draw.textC(g, s, x + TILE / 2 + 1, y + TILE / 2 - 3, dark ? 0xFF1B1F27 : Theme.WHITE);
			}
		}

		int y = BY + BOARD + 6;
		int top = best();
		Draw.round(g, 5, y, 8, 8, 2, COLORS[Math.min(top, COLORS.length - 1)]);
		g.text("Best ore: " + oreName(top), 17, y, Theme.TEXT);
		y += 11;
		String next = over ? (newBest ? "No moves - new best!" : "No moves left")
				: top >= GOAL ? "You reached netherite!" : "Next: " + oreName(top + 1);
		g.text(Draw.fit(g, next, Phone.W - 22), 17, y, over ? Theme.ORANGE : top >= GOAL ? Theme.GREEN : Theme.SUB);
		button(g, mx, my, 30, Phone.BOTTOM - 20, Phone.W - 60, 15, "New game", over ? accent() : Theme.CARD_HI, Theme.TEXT, this::restart);
	}

	@Override
	public boolean key(Key k) {
		switch (k) {
			case LEFT, A -> slide(LEFT);
			case RIGHT, D -> slide(RIGHT);
			case UP, W -> slide(UP);
			case DOWN -> slide(DOWN);
			default -> {
				return false;
			}
		}
		return true;
	}

	/** One move per swipe. */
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
		if (swiped || Math.abs(swipeX) < 12 && Math.abs(swipeY) < 12) return;
		swiped = true;
		if (Math.abs(swipeX) >= Math.abs(swipeY)) slide(swipeX < 0 ? LEFT : RIGHT);
		else slide(swipeY < 0 ? UP : DOWN);
	}

	/** Leaving mid-game still counts the score. */
	@Override
	public void closed() {
		if (phone.store.submitScore(SCORE_KEY, score)) phone.save();
	}
}

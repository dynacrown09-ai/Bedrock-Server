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

/** TNT Sweeper: uncover every block that hides no TNT. The numbers say how many TNT touch a block. */
public final class SweeperApp extends App {
	@Override
	public boolean game() {
		return true;
	}

	public static final String WINS_KEY = "sweeper";
	public static final String TIME_KEY = "sweeper.time";
	public static final int COLS = 9;
	public static final int ROWS = 11;
	public static final int TNT = 15;
	private static final int CELL = 13;
	private static final int[] NUMBER = {0, 0xFF5ED4F5, 0xFF3CCB7F, 0xFFFF8B3D, 0xFFB48CFF, 0xFFE5484D, 0xFF35D6C2, 0xFFF1F3F7, 0xFF9BA4B5};

	public enum State { READY, PLAYING, WON, LOST }

	private final Random random;
	private final boolean[] tnt = new boolean[COLS * ROWS];
	private final boolean[] open = new boolean[COLS * ROWS];
	private final boolean[] flag = new boolean[COLS * ROWS];
	private final int[] near = new int[COLS * ROWS];
	private State state = State.READY;
	private boolean flagging;
	private int opened;
	private long startedAt;
	private long endedAt;
	private boolean newBest;

	public SweeperApp() {
		this(new Random());
	}

	public SweeperApp(Random random) {
		this.random = random;
	}

	@Override
	public String title() {
		return "TNT Sweeper";
	}

	public State state() {
		return state;
	}

	public boolean isOpen(int col, int row) {
		return open[row * COLS + col];
	}

	public boolean hasTnt(int col, int row) {
		return tnt[row * COLS + col];
	}

	public boolean flagged(int col, int row) {
		return flag[row * COLS + col];
	}

	public int near(int col, int row) {
		return near[row * COLS + col];
	}

	public int flagsLeft() {
		int n = TNT;
		for (boolean f : flag) {
			if (f) n--;
		}
		return n;
	}

	public void restart() {
		java.util.Arrays.fill(tnt, false);
		java.util.Arrays.fill(open, false);
		java.util.Arrays.fill(flag, false);
		java.util.Arrays.fill(near, 0);
		state = State.READY;
		opened = 0;
		newBest = false;
	}

	private List<Integer> around(int i) {
		List<Integer> out = new ArrayList<>(8);
		int c = i % COLS, r = i / COLS;
		for (int dr = -1; dr <= 1; dr++) {
			for (int dc = -1; dc <= 1; dc++) {
				int nc = c + dc, nr = r + dr;
				if ((dc != 0 || dr != 0) && nc >= 0 && nr >= 0 && nc < COLS && nr < ROWS) out.add(nr * COLS + nc);
			}
		}
		return out;
	}

	/** The TNT is hidden only after the first dig, so that the first dig is never one, nor next to one. */
	private void hide(int safe) {
		List<Integer> keepClear = around(safe);
		keepClear.add(safe);
		int placed = 0;
		while (placed < TNT) {
			int i = random.nextInt(tnt.length);
			if (tnt[i] || keepClear.contains(i)) continue;
			tnt[i] = true;
			placed++;
		}
		for (int i = 0; i < tnt.length; i++) {
			int n = 0;
			for (int j : around(i)) {
				if (tnt[j]) n++;
			}
			near[i] = n;
		}
	}

	public void flag(int col, int row) {
		int i = row * COLS + col;
		if (state == State.WON || state == State.LOST || open[i]) return;
		if (!flag[i] && flagsLeft() == 0) return;
		flag[i] = !flag[i];
	}

	public void dig(int col, int row) {
		int i = row * COLS + col;
		if (state == State.WON || state == State.LOST || open[i] || flag[i]) return;
		if (state == State.READY) {
			hide(i);
			state = State.PLAYING;
			startedAt = phone.host.nowMillis();
		}
		if (tnt[i]) {
			state = State.LOST;
			endedAt = phone.host.nowMillis();
			open[i] = true;
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.ERROR);
			return;
		}
		// Open this block; an empty one opens its neighbours too, and so on.
		List<Integer> todo = new ArrayList<>();
		todo.add(i);
		while (!todo.isEmpty()) {
			int at = todo.remove(todo.size() - 1);
			if (open[at] || flag[at]) continue;
			open[at] = true;
			opened++;
			if (near[at] == 0) todo.addAll(around(at));
		}
		if (opened == tnt.length - TNT) {
			state = State.WON;
			endedAt = phone.host.nowMillis();
			int seconds = (int) Math.max(1, (endedAt - startedAt) / 1000);
			phone.store.scores.merge(WINS_KEY, 1, Integer::sum);
			int best = phone.store.score(TIME_KEY);
			newBest = best == 0 || seconds < best;
			if (newBest) phone.store.scores.put(TIME_KEY, seconds);
			phone.save();
		}
	}

	private void tap(int col, int row) {
		if (state == State.WON || state == State.LOST) {
			restart();
		} else if (flagging) {
			flag(col, row);
		} else {
			dig(col, row);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 3;
		long now = phone.host.nowMillis();
		long ms = state == State.READY ? 0 : (state == State.PLAYING ? now : endedAt) - startedAt;
		g.fill(6, y + 1, 7, 7, Theme.RED);
		g.fill(8, y + 3, 3, 3, Theme.WHITE);
		g.text(String.valueOf(flagsLeft()), 16, y + 1, Theme.TEXT);
		g.text(TimersApp.clock(ms / 1000 * 1000), 36, y + 1, Theme.SUB);
		button(g, mx, my, 70, y - 1, 51, 13, flagging ? "Flag: on" : "Flag: off", flagging ? Theme.RED : Theme.CARD_HI, Theme.TEXT, () -> flagging = !flagging);
		y += 15;

		int x0 = (Phone.W - COLS * CELL) / 2;
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				int i = r * COLS + c, px = x0 + c * CELL, py = y + r * CELL;
				boolean shown = open[i] || (state == State.LOST && tnt[i]);
				if (!shown) {
					boolean hot = over(mx, my, px, py, CELL, CELL) && state != State.WON;
					g.fill(px, py, CELL - 1, CELL - 1, hot ? 0xFF8A93A6 : 0xFF6B7385);
					g.fill(px, py, CELL - 1, 1, 0xFF9AA3B2);
					g.fill(px, py + CELL - 2, CELL - 1, 1, 0xFF4A5160);
					if (flag[i]) {
						g.fill(px + 5, py + 2, 1, 8, Theme.WHITE);
						g.fill(px + 6, py + 2, 4, 4, Theme.RED);
					}
				} else if (tnt[i]) {
					g.fill(px, py, CELL - 1, CELL - 1, open[i] ? Theme.RED : 0xFF7A2A30);
					g.fill(px + 2, py + 4, 8, 4, Theme.WHITE);
					g.fill(px + 4, py + 5, 4, 2, 0xFF14161B);
				} else {
					g.fill(px, py, CELL - 1, CELL - 1, Theme.CARD);
					if (near[i] > 0) Draw.textC(g, String.valueOf(near[i]), px + 7, py + 3, NUMBER[near[i]]);
				}
				int col = c, row = r;
				hit(px, py, CELL, CELL, () -> tap(col, row));
			}
		}
		y += ROWS * CELL + 3;

		if (state == State.WON) {
			int best = phone.store.score(TIME_KEY);
			Draw.textC(g, newBest ? "Cleared! New best time" : "Cleared! Best " + TimersApp.clock(best * 1000L), Phone.W / 2, y, Theme.GREEN);
			Draw.textC(g, "Tap the field to play again", Phone.W / 2, y + 11, Theme.SUB);
		} else if (state == State.LOST) {
			Draw.textC(g, "Boom. That was TNT.", Phone.W / 2, y, Theme.RED);
			Draw.textC(g, "Tap the field to play again", Phone.W / 2, y + 11, Theme.SUB);
		} else {
			int wins = phone.store.score(WINS_KEY), best = phone.store.score(TIME_KEY);
			Draw.textC(g, flagging ? "Tap to mark where TNT is" : "Tap a block to dig", Phone.W / 2, y, Theme.SUB);
			Draw.textC(g, wins == 0 ? "No wins yet" : "Wins " + wins + "   Best " + TimersApp.clock(best * 1000L), Phone.W / 2, y + 11, Theme.DIM);
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE) {
			flagging = !flagging;
			return true;
		}
		return false;
	}
}

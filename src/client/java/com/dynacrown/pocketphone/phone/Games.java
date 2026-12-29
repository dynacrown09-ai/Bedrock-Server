package com.dynacrown.pocketphone.phone;

import java.util.Random;

/** The rules of the games two paired phones can play over Bluetooth. No state: boards go in, answers come out. */
public final class Games {
	public static final String TTT = "ttt", FOUR = "four", SEA = "sea", PONG = "pong";
	/** In the order they are offered. */
	public static final String[] ALL = {TTT, FOUR, SEA, PONG};
	/** Four in a Row: columns and rows. A cell is row * 7 + column, the top row first. */
	public static final int FOUR_W = 7, FOUR_H = 6;
	/** Sea Battle: the side of the square sea, and the lengths of the ships in it. */
	public static final int SEA_N = 6;
	private static final int[] FLEET = {3, 2, 2, 1};
	/** Cells of a whole fleet. */
	public static final int FLEET_CELLS = 8;

	private Games() {
	}

	public static boolean known(String kind) {
		return TTT.equals(kind) || FOUR.equals(kind) || SEA.equals(kind) || PONG.equals(kind);
	}

	public static String name(String kind) {
		return FOUR.equals(kind) ? "Four in a Row" : SEA.equals(kind) ? "Sea Battle" : PONG.equals(kind) ? "Phone Pong" : "Three in a Row";
	}

	public static String about(String kind) {
		return FOUR.equals(kind) ? "Line up four discs" : SEA.equals(kind) ? "Sink the hidden fleet" : PONG.equals(kind) ? "First to 7 points" : "Line up three marks";
	}

	/** How many cells the board of a game has. */
	public static int cells(String kind) {
		return FOUR.equals(kind) ? FOUR_W * FOUR_H : SEA.equals(kind) ? SEA_N * SEA_N : PONG.equals(kind) ? 0 : 9;
	}

	/** Four in a Row: the cell a disc dropped into this column comes to rest in, or -1 when the column is full or is none. */
	public static int fourDrop(int[] cells, int col) {
		if (col < 0 || col >= FOUR_W) return -1;
		for (int row = FOUR_H - 1; row >= 0; row--) {
			if (cells[row * FOUR_W + col] == 0) return row * FOUR_W + col;
		}
		return -1;
	}

	/** Four in a Row: four cells in a line that all hold {@code who}, or null. */
	public static int[] fourLine(int[] cells, int who) {
		int[][] ways = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
		for (int row = 0; row < FOUR_H; row++) {
			for (int col = 0; col < FOUR_W; col++) {
				for (int[] way : ways) {
					int endCol = col + way[0] * 3, endRow = row + way[1] * 3;
					if (endCol < 0 || endCol >= FOUR_W || endRow < 0 || endRow >= FOUR_H) continue;
					int[] line = new int[4];
					boolean all = true;
					for (int k = 0; k < 4 && all; k++) {
						line[k] = (row + way[1] * k) * FOUR_W + col + way[0] * k;
						all = cells[line[k]] == who;
					}
					if (all) return line;
				}
			}
		}
		return null;
	}

	/** Sea Battle: a fleet laid out by chance. True where a ship is; no two ships touch, not even at a corner. */
	public static boolean[] seaFleet(Random r) {
		while (true) {
			boolean[] sea = new boolean[SEA_N * SEA_N];
			boolean ok = true;
			for (int len : FLEET) {
				boolean placed = false;
				for (int tries = 0; tries < 60 && !placed; tries++) {
					boolean across = r.nextBoolean();
					int col = r.nextInt(SEA_N - (across ? len - 1 : 0)), row = r.nextInt(SEA_N - (across ? 0 : len - 1));
					boolean free = true;
					for (int k = 0; k < len && free; k++) free = clear(sea, col + (across ? k : 0), row + (across ? 0 : k));
					if (!free) continue;
					for (int k = 0; k < len; k++) sea[(row + (across ? 0 : k)) * SEA_N + col + (across ? k : 0)] = true;
					placed = true;
				}
				ok &= placed;
			}
			if (ok) return sea;
		}
	}

	/** No ship on this cell or on any next to it. */
	private static boolean clear(boolean[] sea, int col, int row) {
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				int c = col + dx, w = row + dy;
				if (c >= 0 && c < SEA_N && w >= 0 && w < SEA_N && sea[w * SEA_N + c]) return false;
			}
		}
		return true;
	}
}

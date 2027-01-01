package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.List;

/** What a printer makes of a file: the pages of a book from a note, the colours of a map from a picture. */
public final class Print {
	/** The sixteen colours of Paint, as 0xRRGGBB. */
	public static final int[] COLOURS = {0xFFFFFF, 0xC6C6C6, 0x7F7F7F, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D, 0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};
	/** What a page of a book takes, and how many pages one print has at most. */
	public static final int PAGE = 230, PAGE_LINES = 12, PAGES = 40;
	/** The side of a map in dots. */
	public static final int MAP = 128;
	/**
	 * The base colours of the game's maps, by their number: each has four shades. They are the
	 * game's own table, written down here so that a picture can be matched without the game.
	 */
	private static final int[][] BASE = {{1, 127, 178, 56}, {2, 247, 233, 163}, {3, 199, 199, 199}, {4, 255, 0, 0}, {5, 160, 160, 255}, {6, 167, 167, 167}, {7, 0, 124, 0}, {8, 255, 255, 255}, {9, 164, 168, 184},
			{10, 151, 109, 77}, {11, 112, 112, 112}, {12, 64, 64, 255}, {13, 143, 119, 72}, {14, 255, 252, 245}, {15, 216, 127, 51}, {16, 178, 76, 216}, {17, 102, 153, 216}, {18, 229, 229, 51}, {19, 127, 204, 25},
			{20, 242, 127, 165}, {21, 76, 76, 76}, {22, 153, 153, 153}, {23, 76, 127, 153}, {24, 127, 63, 178}, {25, 51, 76, 178}, {26, 102, 76, 51}, {27, 102, 127, 51}, {28, 153, 51, 51}, {29, 25, 25, 25},
			{30, 250, 238, 77}, {31, 92, 219, 213}, {32, 74, 128, 255}, {33, 0, 217, 58}, {34, 129, 86, 49}, {35, 112, 2, 0}};
	private static final int[] SHADE = {180, 220, 255, 135};
	private static final byte[] INK = new byte[16];

	static {
		for (int i = 0; i < 16; i++) INK[i] = nearest(COLOURS[i]);
	}

	private Print() {
	}

	/** The map colour (base number times four, plus the shade) that looks most like that colour. */
	public static byte nearest(int rgb) {
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, best = 0;
		long bestD = Long.MAX_VALUE;
		for (int[] base : BASE) {
			for (int s = 0; s < 4; s++) {
				int mr = base[1] * SHADE[s] / 255, mg = base[2] * SHADE[s] / 255, mb = base[3] * SHADE[s] / 255;
				long d = (long) (r - mr) * (r - mr) * 3 + (long) (g - mg) * (g - mg) * 6 + (long) (b - mb) * (b - mb);
				if (d < bestD) {
					bestD = d;
					best = base[0] * 4 + s;
				}
			}
		}
		return (byte) best;
	}

	/** The colour a map shows for that number, as 0xRRGGBB; black for a number no map has. */
	public static int shown(byte ink) {
		int id = (ink & 255) / 4, s = (ink & 255) % 4;
		for (int[] base : BASE) if (base[0] == id) return (base[1] * SHADE[s] / 255) << 16 | (base[2] * SHADE[s] / 255) << 8 | base[3] * SHADE[s] / 255;
		return 0;
	}

	/** The colours of a whole map for a picture of 16 or 32 dots a side, row by row; null when the text is no picture. */
	public static byte[] map(String picture) {
		int side = Desk.pictureSize(picture);
		if (side == 0) return null;
		int from = picture.indexOf(':') + 1, cell = MAP / side;
		byte[] out = new byte[MAP * MAP];
		for (int y = 0; y < MAP; y++) for (int x = 0; x < MAP; x++) out[y * MAP + x] = INK[Character.digit(picture.charAt(from + (y / cell) * side + x / cell), 16)];
		return out;
	}

	/** The text in pages a book can show: cut at the ends of words, a new line kept. Empty for a text of nothing. */
	public static List<String> pages(String text) {
		List<String> out = new ArrayList<>();
		StringBuilder page = new StringBuilder();
		int lines = 1;
		String t = text == null ? "" : text.strip();
		for (String para : t.split("\n", -1)) {
			for (String word : para.split(" ", -1)) {
				while (word.length() > 19) {
					// A word longer than a line of a book goes over several.
					if (page.length() + 20 > PAGE || lines >= PAGE_LINES) {
						out.add(page.toString());
						page.setLength(0);
						lines = 1;
					}
					page.append(word, 0, 19).append('\n');
					lines++;
					word = word.substring(19);
				}
				int lineLength = page.length() - (page.lastIndexOf("\n") + 1);
				if (lineLength > 0 && lineLength + 1 + word.length() > 19) lines++;
				if (page.length() + word.length() + 1 > PAGE || lines > PAGE_LINES) {
					out.add(page.toString().stripTrailing());
					page.setLength(0);
					lines = 1;
					lineLength = 0;
				}
				if (lineLength > 0 && lineLength + 1 + word.length() > 19) page.append('\n');
				else if (lineLength > 0) page.append(' ');
				page.append(word);
			}
			page.append('\n');
			lines++;
		}
		if (!page.toString().isBlank()) out.add(page.toString().stripTrailing());
		while (out.size() > PAGES) out.remove(out.size() - 1);
		return out;
	}
}

package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Pixel Paint: four 16x16 drawings in sixteen colours, kept on the phone. */
public final class PaintApp extends App {
	public static final int SIZE = 16;
	public static final int SLOTS = 4;
	private static final int CELL = 7;
	/** The sixteen dye colours. */
	public static final int[] COLORS = {
		0xFFF9FFFE, 0xFF9D9D97, 0xFF474F52, 0xFF1D1D21, 0xFF835432, 0xFFB02E26, 0xFFF9801D, 0xFFFED83D,
		0xFF80C71F, 0xFF5E7C16, 0xFF169C9C, 0xFF3AB3DA, 0xFF3C44AA, 0xFF8932B8, 0xFFC74EBD, 0xFFF38BAA,
	};
	/** A cell without paint. */
	public static final int EMPTY = -1;

	private final int[] cells = new int[SIZE * SIZE];
	private int slot;
	private int color = 5;
	private boolean loaded;
	private boolean dirty;
	private boolean sure;
	private int canvasX, canvasY;

	public PaintApp() {
		java.util.Arrays.fill(cells, EMPTY);
	}

	@Override
	public String title() {
		return "Pixel Paint";
	}

	private static String key(int slot) {
		return "paint" + (slot + 1);
	}

	/** One letter per cell: '.' for empty, 'a' to 'p' for the sixteen colours. */
	public static String encode(int[] cells) {
		StringBuilder sb = new StringBuilder(cells.length);
		for (int c : cells) sb.append(c < 0 || c >= COLORS.length ? '.' : (char) ('a' + c));
		return sb.toString();
	}

	public static int[] decode(String text) {
		int[] out = new int[SIZE * SIZE];
		for (int i = 0; i < out.length; i++) {
			char c = text != null && i < text.length() ? text.charAt(i) : '.';
			out[i] = c >= 'a' && c < 'a' + COLORS.length ? c - 'a' : EMPTY;
		}
		return out;
	}

	private void load() {
		System.arraycopy(decode(phone.store.data(key(slot))), 0, cells, 0, cells.length);
		loaded = true;
		dirty = false;
	}

	private void keep() {
		if (!dirty) return;
		String text = encode(cells);
		phone.store.data(key(slot), text.replace(".", "").isEmpty() ? "" : text);
		phone.save();
		dirty = false;
	}

	public void pick(int colorIndex) {
		color = colorIndex < 0 ? EMPTY : Math.min(COLORS.length - 1, colorIndex);
	}

	public void paint(int cx, int cy) {
		if (cx < 0 || cy < 0 || cx >= SIZE || cy >= SIZE) return;
		if (!loaded) load();
		if (cells[cy * SIZE + cx] == color) return;
		cells[cy * SIZE + cx] = color;
		dirty = true;
	}

	public int at(int cx, int cy) {
		if (!loaded) load();
		return cells[cy * SIZE + cx];
	}

	public void openSlot(int s) {
		keep();
		slot = Math.max(0, Math.min(SLOTS - 1, s));
		sure = false;
		load();
	}

	@Override
	public void closed() {
		keep();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!loaded) load();
		int y = Phone.TOP + 4;
		for (int i = 0; i < SLOTS; i++) {
			int x = 5 + i * 19;
			boolean on = slot == i;
			Draw.round(g, x, y, 16, 14, 5, on ? accent() : over(mx, my, x, y, 16, 14) ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, String.valueOf(i + 1), x + 9, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, 16, 14, () -> {
				phone.click();
				openSlot(idx);
			});
		}
		button(g, mx, my, 83, y, 38, 14, sure ? "Sure?" : "Clear", sure ? Theme.RED : Theme.CARD_HI, Theme.TEXT, () -> {
			if (sure) {
				java.util.Arrays.fill(cells, EMPTY);
				dirty = true;
				keep();
			}
			sure = !sure;
		});
		y += 18;

		int x0 = (Phone.W - SIZE * CELL) / 2;
		canvasX = x0;
		canvasY = y;
		Draw.round(g, x0 - 2, y - 2, SIZE * CELL + 4, SIZE * CELL + 4, 3, Theme.CARD);
		for (int cy = 0; cy < SIZE; cy++) {
			for (int cx = 0; cx < SIZE; cx++) {
				int c = cells[cy * SIZE + cx];
				int px = x0 + cx * CELL, py = y + cy * CELL;
				g.fill(px, py, CELL, CELL, c == EMPTY ? ((cx + cy) % 2 == 0 ? 0xFF2A2F3A : 0xFF232730) : COLORS[c]);
				int fx = cx, fy = cy;
				hit(px, py, CELL, CELL, () -> {
					sure = false;
					paint(fx, fy);
				});
			}
		}
		y += SIZE * CELL + 5;

		// Sixteen colours and the eraser.
		for (int i = 0; i <= COLORS.length; i++) {
			int px = 5 + (i % 9) * 13, py = y + (i / 9) * 13;
			boolean eraser = i == COLORS.length;
			int value = eraser ? EMPTY : i;
			if (eraser) {
				g.fill(px, py, 11, 11, 0xFF2A2F3A);
				Draw.line(g, px + 2, py + 2, px + 8, py + 8, Theme.RED);
				Draw.line(g, px + 8, py + 2, px + 2, py + 8, Theme.RED);
			} else {
				g.fill(px, py, 11, 11, COLORS[i]);
			}
			if (color == value) Draw.roundOutline(g, px - 1, py - 1, 13, 13, 2, Theme.WHITE);
			hit(px, py, 12, 12, () -> {
				phone.click();
				pick(value);
			});
		}
	}

	/** Dragging a finger over the picture paints every cell it passes. */
	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (x < canvasX || y < canvasY) return;
		paint((x - canvasX) / CELL, (y - canvasY) / CELL);
	}
}

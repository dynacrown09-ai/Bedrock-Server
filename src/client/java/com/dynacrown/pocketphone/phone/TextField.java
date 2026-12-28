package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;

/** A small text editor: single-line (with horizontal scrolling) or multi-line (with wrapping). */
public final class TextField {
	private final StringBuilder sb = new StringBuilder();
	private final int maxLen;
	private final boolean multiline;
	private int cursor;
	public String placeholder = "";
	/** When set, only these characters can be typed (e.g. "-0123456789"). */
	public String allowed;

	// Wrapped layout cache for multi-line fields: [start, end) per line.
	private final List<int[]> lines = new ArrayList<>();
	private int layoutW = -1;
	private boolean layoutDirty = true;
	private int scrollX;

	public TextField(int maxLen, boolean multiline) {
		this.maxLen = maxLen;
		this.multiline = multiline;
	}

	public String text() {
		return sb.toString();
	}

	public boolean isEmpty() {
		return sb.length() == 0;
	}

	public void set(String s) {
		sb.setLength(0);
		if (s != null) sb.append(s, 0, Math.min(s.length(), maxLen));
		cursor = sb.length();
		layoutDirty = true;
		scrollX = 0;
	}

	public void clear() {
		set("");
	}

	/** Inserts typed or pasted text at the cursor. Returns true when anything was inserted. */
	public boolean typed(String s) {
		boolean any = false;
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == '\r') continue;
			if (cp == '\n' && !multiline) cp = ' ';
			if (cp == '\t') cp = ' ';
			if (cp != '\n' && (cp < 0x20 || cp == 0x7F || cp == 0xA7)) continue;
			if (allowed != null && allowed.indexOf(cp) < 0) continue;
			String ch = new String(Character.toChars(cp));
			if (sb.length() + ch.length() > maxLen) break;
			sb.insert(cursor, ch);
			cursor += ch.length();
			any = true;
		}
		if (any) layoutDirty = true;
		return any;
	}

	/** Handles an editing key. Returns false for keys the field does not use (e.g. ENTER on one line). */
	public boolean key(Key k, String clipboard) {
		switch (k) {
			case BACKSPACE -> {
				if (cursor > 0) {
					int n = Character.isLowSurrogate(sb.charAt(cursor - 1)) && cursor > 1 ? 2 : 1;
					sb.delete(cursor - n, cursor);
					cursor -= n;
					layoutDirty = true;
				}
				return true;
			}
			case DELETE -> {
				if (cursor < sb.length()) {
					int n = Character.isHighSurrogate(sb.charAt(cursor)) && cursor + 1 < sb.length() ? 2 : 1;
					sb.delete(cursor, cursor + n);
					layoutDirty = true;
				}
				return true;
			}
			case LEFT -> {
				if (cursor > 0) cursor--;
				return true;
			}
			case RIGHT -> {
				if (cursor < sb.length()) cursor++;
				return true;
			}
			case HOME -> {
				cursor = multiline ? lineOf(cursor)[0] : 0;
				return true;
			}
			case END -> {
				cursor = multiline ? lineEndCursor(lineIndex(cursor)) : sb.length();
				return true;
			}
			case PASTE -> {
				if (clipboard != null) typed(clipboard);
				return true;
			}
			case ENTER -> {
				if (!multiline) return false;
				typed("\n");
				return true;
			}
			case UP, DOWN -> {
				if (!multiline || lines.isEmpty()) return false;
				int li = lineIndex(cursor);
				int target = li + (k == Key.UP ? -1 : 1);
				if (target < 0 || target >= lines.size()) return true;
				int col = cursor - lines.get(li)[0];
				cursor = Math.min(lines.get(target)[0] + col, lineEndCursor(target));
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	// ---------------------------------------------------------------- single line

	/** Draws a one-line field inside (x, y, w); text scrolls so the cursor stays visible. */
	public void render(Gfx g, int x, int y, int w, boolean focused, long ticks, int color) {
		String s = sb.toString();
		if (s.isEmpty() && !focused) {
			g.text(Draw.fit(g, placeholder, w), x, y, Theme.DIM);
			return;
		}
		int cx = g.textWidth(s.substring(0, cursor));
		if (cx - scrollX > w - 2) scrollX = cx - (w - 2);
		if (cx - scrollX < 0) scrollX = cx;
		if (g.textWidth(s) <= w - 2) scrollX = 0;
		g.pushClip(x, y - 1, w, Gfx.FONT_H + 3);
		if (s.isEmpty()) {
			g.text(Draw.fit(g, placeholder, w), x, y, Theme.DIM);
		} else {
			g.text(s, x - scrollX, y, color);
		}
		if (focused && (ticks / 6) % 2 == 0) {
			g.fill(x + cx - scrollX, y - 1, 1, Gfx.FONT_H + 1, color);
		}
		g.popClip();
	}

	// ---------------------------------------------------------------- multi line

	private void layout(Gfx g, int w) {
		if (!layoutDirty && layoutW == w) return;
		lines.clear();
		String s = sb.toString();
		int start = 0;
		int lastSpace = -1;
		int i = 0;
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == '\n') {
				lines.add(new int[] {start, i});
				start = i + 1;
				lastSpace = -1;
				i++;
				continue;
			}
			if (c == ' ') lastSpace = i;
			if (g.textWidth(s.substring(start, i + 1)) > w && i > start) {
				if (lastSpace > start) {
					lines.add(new int[] {start, lastSpace + 1});
					start = lastSpace + 1;
				} else {
					lines.add(new int[] {start, i});
					start = i;
				}
				lastSpace = -1;
				continue;
			}
			i++;
		}
		lines.add(new int[] {start, s.length()});
		layoutW = w;
		layoutDirty = false;
	}

	private int lineIndex(int pos) {
		for (int i = lines.size() - 1; i >= 0; i--) {
			if (pos >= lines.get(i)[0]) return i;
		}
		return 0;
	}

	private int[] lineOf(int pos) {
		return lines.isEmpty() ? new int[] {0, sb.length()} : lines.get(lineIndex(pos));
	}

	/** Last cursor position that still belongs to the given line. */
	private int lineEndCursor(int li) {
		if (lines.isEmpty()) return sb.length();
		int[] l = lines.get(li);
		boolean last = li == lines.size() - 1;
		// A wrapped line ends where the next begins; keep the cursor before that boundary.
		if (!last && l[1] == lines.get(li + 1)[0] && l[1] > l[0]) return l[1] - 1;
		return l[1];
	}

	public static final int LINE_H = Gfx.FONT_H + 3;

	/** Draws wrapped text and the cursor. Returns the height used. */
	public int renderArea(Gfx g, int x, int y, int w, boolean focused, long ticks, int color) {
		layout(g, w);
		String s = sb.toString();
		if (s.isEmpty() && !focused) {
			g.text(Draw.fit(g, placeholder, w), x, y, Theme.DIM);
		}
		int cl = lineIndex(cursor);
		for (int i = 0; i < lines.size(); i++) {
			int[] l = lines.get(i);
			int ly = y + i * LINE_H;
			String line = s.substring(l[0], l[1]);
			if (!line.isEmpty()) g.text(line, x, ly, color);
			if (focused && i == cl && (ticks / 6) % 2 == 0) {
				int cx = g.textWidth(s.substring(l[0], Math.min(cursor, l[1])));
				g.fill(x + cx, ly - 1, 1, Gfx.FONT_H + 1, color);
			}
		}
		return lines.size() * LINE_H;
	}

	/** Y offset (from the top of the area) of the line holding the cursor. */
	public int cursorY() {
		return lines.isEmpty() ? 0 : lineIndex(cursor) * LINE_H;
	}

	/** Moves the cursor to the character nearest a click at (px, py) relative to the area origin. */
	public void clickArea(Gfx g, int px, int py) {
		if (g == null || lines.isEmpty()) {
			cursor = sb.length();
			return;
		}
		int li = Math.max(0, Math.min(lines.size() - 1, py / LINE_H));
		int[] l = lines.get(li);
		String s = sb.toString();
		int best = l[0];
		int bestD = Integer.MAX_VALUE;
		int end = lineEndCursor(li);
		for (int i = l[0]; i <= end; i++) {
			int d = Math.abs(g.textWidth(s.substring(l[0], i)) - px);
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		cursor = best;
	}

	public void cursorToEnd() {
		cursor = sb.length();
	}
}

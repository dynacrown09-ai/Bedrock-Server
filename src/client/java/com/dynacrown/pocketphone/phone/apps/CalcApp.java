package com.dynacrown.pocketphone.phone.apps;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

public final class CalcApp extends App {
	private static final String[] KEYS = {
		"C", "+/-", "%", "/",
		"7", "8", "9", "x",
		"4", "5", "6", "-",
		"1", "2", "3", "+",
		"0", ".", "<", "=",
	};
	private static final MathContext MC = new MathContext(12, RoundingMode.HALF_UP);

	private String entry = "0";
	private BigDecimal acc;
	private char op;
	private boolean fresh = true;
	private boolean error;
	private String history = "";

	@Override
	public String title() {
		return "Calculator";
	}

	/** What the display shows. */
	public String display() {
		return entry;
	}

	public static String format(BigDecimal v) {
		v = v.round(MC);
		if (v.signum() == 0) return "0";
		String s = v.stripTrailingZeros().toPlainString();
		if (s.length() > 13) s = v.round(new MathContext(8)).stripTrailingZeros().toString();
		return s;
	}

	private BigDecimal value() {
		try {
			return new BigDecimal(entry);
		} catch (NumberFormatException e) {
			return BigDecimal.ZERO;
		}
	}

	/** Applies the pending operation. Returns false on division by zero. */
	private boolean apply() {
		if (acc == null || op == 0) {
			acc = value();
			return true;
		}
		BigDecimal b = value();
		try {
			acc = switch (op) {
				case '+' -> acc.add(b, MC);
				case '-' -> acc.subtract(b, MC);
				case 'x' -> acc.multiply(b, MC);
				default -> acc.divide(b, MC);
			};
			if (acc.abs().compareTo(new BigDecimal("1e100")) > 0) throw new ArithmeticException("too large");
			return true;
		} catch (ArithmeticException e) {
			error = true;
			acc = null;
			op = 0;
			entry = "Error";
			history = "";
			fresh = true;
			return false;
		}
	}

	public void press(String k) {
		if (error && !k.equals("C")) {
			error = false;
			entry = "0";
		}
		switch (k) {
			case "C" -> {
				entry = "0";
				acc = null;
				op = 0;
				fresh = true;
				error = false;
				history = "";
			}
			case "+/-" -> {
				if (!entry.equals("0")) entry = entry.startsWith("-") ? entry.substring(1) : "-" + entry;
			}
			case "%" -> {
				entry = format(value().divide(BigDecimal.valueOf(100), MC));
				fresh = true;
			}
			case "<" -> {
				if (fresh) return;
				entry = entry.length() > 1 ? entry.substring(0, entry.length() - 1) : "0";
				if (entry.equals("-")) entry = "0";
			}
			case "." -> {
				if (fresh) {
					entry = "0";
					fresh = false;
				}
				if (!entry.contains(".") && entry.length() < 12) entry += ".";
			}
			case "+", "-", "x", "/" -> {
				// Pressing two operators in a row just changes the operator.
				if (!(fresh && acc != null && op != 0)) {
					if (!apply()) return;
				}
				op = k.charAt(0);
				history = format(acc) + " " + k;
				entry = format(acc);
				fresh = true;
			}
			case "=" -> {
				if (op == 0) return;
				String left = history;
				String right = entry;
				if (!apply()) return;
				history = left + " " + right + " =";
				entry = format(acc);
				acc = null;
				op = 0;
				fresh = true;
			}
			default -> {
				if (fresh) {
					entry = k;
					fresh = false;
				} else if (entry.equals("0")) {
					entry = k;
				} else if (entry.replace("-", "").replace(".", "").length() < 12) {
					entry += k;
				}
			}
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		Draw.textR(g, Draw.fit(g, history, Phone.W - 14), Phone.W - 8, top + 10, Theme.DIM);
		int scale = g.textWidth(entry) * 2 <= Phone.W - 16 ? 2 : 1;
		int tw = g.textWidth(entry) * scale;
		g.textScaled(entry, Phone.W - 8 - tw, top + (scale == 2 ? 24 : 31), scale, error ? Theme.RED : Theme.TEXT);

		int gridY = top + 48;
		int gap = 3;
		int bw = (Phone.W - 10 - 3 * gap) / 4;
		int bh = (Phone.BOTTOM - 4 - gridY - 4 * gap) / 5;
		for (int i = 0; i < KEYS.length; i++) {
			String k = KEYS[i];
			int x = 5 + (i % 4) * (bw + gap);
			int y = gridY + (i / 4) * (bh + gap);
			boolean isOp = i % 4 == 3;
			boolean isFn = i < 3;
			int bg = isOp ? accent() : isFn ? Theme.CARD_HI : Theme.CARD;
			if (isOp && op != 0 && fresh && k.charAt(0) == op) bg = Draw.lighten(bg, 0.35f);
			button(g, mx, my, x, y, bw, bh, k, bg, Theme.WHITE, () -> press(k));
		}
	}

	@Override
	public boolean typed(String s) {
		boolean any = false;
		for (char c : s.toCharArray()) {
			String k = switch (c) {
				case '*', 'x', 'X' -> "x";
				case '/', '+', '-', '.', '%', '=' -> String.valueOf(c);
				case ',' -> ".";
				case 'c', 'C' -> "C";
				default -> c >= '0' && c <= '9' ? String.valueOf(c) : null;
			};
			if (k != null) {
				press(k);
				any = true;
			}
		}
		return any;
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			press("=");
			return true;
		}
		if (k == Key.BACKSPACE) {
			press("<");
			return true;
		}
		if (k == Key.DELETE) {
			press("C");
			return true;
		}
		return false;
	}
}

package com.dynacrown.realmlogin.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.dynacrown.realmlogin.core.Settings;
import com.dynacrown.realmlogin.core.Wire;

/**
 * The sign-in screen itself: what it shows, and what a click or a key does to it. It knows
 * nothing of the game, so the game and the browser preview show the very same screen.
 *
 * <p>Somebody new is asked for a password twice; somebody known for theirs once. What is typed
 * goes to the server, which alone decides; this screen only says what the server said.
 */
public final class LoginForm {
	public enum Key {
		ENTER, TAB, BACKSPACE, ESCAPE
	}

	private static final String CROWN = "\uD83D\uDC51";
	private static final int PANEL_W = 172, PAD = 10, FIELD_H = 16, BUTTON_H = 18;
	private static final int GOLD = 0xFFFFD257, GOLD_DEEP = 0xFFE0A91E, WHITE = 0xFFFFFFFF, SOFT = 0xFFD2D2DC, DIM = 0xFF9A9AAC, RED = 0xFFFF7070, GREEN = 0xFF7CE38B;
	/** How long the server may take to answer before the screen stops waiting. */
	private static final long ANSWER_MS = 8000;

	private final Consumer<String> send;
	private boolean register;
	private String serverName = Settings.REALM, playerName = "";
	private int shortest = 6, longest = 32, triesLeft = 5;
	private long deadline = Long.MAX_VALUE;

	private final StringBuilder password = new StringBuilder(), again = new StringBuilder();
	/** The box that is typed into: 0 the password, 1 the same again. */
	private int focus;
	private boolean shown, busy, done, left;
	private long busySince;
	private String message = "";
	private boolean messageIsError;
	private long began = System.currentTimeMillis(), typedAt;

	// Where things were drawn last, for the clicks: x, y, w, h.
	private final int[] boxPassword = new int[4], boxAgain = new int[4], boxShow = new int[4], boxGo = new int[4], boxLeave = new int[4];

	public LoginForm(Consumer<String> send) {
		this.send = send;
	}

	// ------------------------------------------------------------------ what the server says

	/** A text from the server (see {@link Wire}). False when it was not one for this screen. */
	public boolean receive(String text, long now) {
		String[] p = Wire.split(text);
		switch (p[0]) {
			case Wire.NEED -> {
				if (p.length < 8) return false;
				boolean wasRegister = register, first = playerName.isEmpty();
				register = Wire.REGISTER.equals(p[1]);
				serverName = p[2].isEmpty() ? Settings.REALM : p[2];
				playerName = p[3];
				deadline = now + Wire.number(p, 4, 120) * 1000L;
				triesLeft = Wire.number(p, 5, 5);
				shortest = Wire.number(p, 6, 6);
				longest = Wire.number(p, 7, 32);
				// The server says this again every few seconds; what is being typed stays, unless the question changed.
				if (first || wasRegister != register || done) {
					password.setLength(0);
					again.setLength(0);
					focus = 0;
					message = "";
					messageIsError = false;
					busy = false;
				}
				done = false;
				left = false;
				return true;
			}
			case Wire.ERROR -> {
				busy = false;
				message = p.length > 1 ? p[1] : "That did not work.";
				messageIsError = true;
				triesLeft = Wire.number(p, 2, triesLeft);
				if (!register) password.setLength(0);
				return true;
			}
			case Wire.OK -> {
				busy = false;
				done = true;
				password.setLength(0);
				again.setLength(0);
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	/** True once the server has let the player in: the screen may go. */
	public boolean done() {
		return done;
	}

	public boolean register() {
		return register;
	}

	public boolean busy() {
		return busy;
	}

	/** What the screen says under the boxes just now; "" for nothing. */
	public String message() {
		return message;
	}

	public boolean messageIsError() {
		return messageIsError;
	}

	public int triesLeft() {
		return triesLeft;
	}

	public int secondsLeft(long now) {
		return deadline == Long.MAX_VALUE ? -1 : (int) Math.max(0, (deadline - now + 999) / 1000);
	}

	public int typed() {
		return password.length();
	}

	public int typedAgain() {
		return again.length();
	}

	public int focus() {
		return focus;
	}

	/** Where a part of the screen was drawn last (x, y, w, h): "password", "again", "show", "go" or "leave". Null before the first drawing. */
	public int[] place(String part) {
		int[] box = switch (part) {
			case "password" -> boxPassword;
			case "again" -> boxAgain;
			case "show" -> boxShow;
			case "go" -> boxGo;
			case "leave" -> boxLeave;
			default -> null;
		};
		return box == null || box[2] <= 0 ? null : box.clone();
	}

	public boolean shown() {
		return shown;
	}

	// ------------------------------------------------------------------ what the player does

	private StringBuilder box() {
		return register && focus == 1 ? again : password;
	}

	private void say(String text, boolean error) {
		message = text;
		messageIsError = error;
	}

	/** Letters from the keyboard, or a pasted text. A password has no spaces, so none are taken. */
	public void typed(String text) {
		if (text == null || busy || done) return;
		StringBuilder b = box();
		for (int i = 0; i < text.length(); ) {
			int cp = text.codePointAt(i);
			i += Character.charCount(cp);
			if (cp <= ' ' || cp == 0x7F || !Character.isValidCodePoint(cp)) continue;
			if (b.length() >= longest) {
				say("At most " + longest + " characters.", true);
				break;
			}
			b.appendCodePoint(cp);
			if (messageIsError) say("", false);
		}
		typedAt = System.currentTimeMillis();
	}

	public void key(Key key) {
		if (done) return;
		switch (key) {
			case TAB -> {
				if (register) focus = 1 - focus;
			}
			case BACKSPACE -> {
				StringBuilder b = box();
				if (!busy && b.length() > 0) b.setLength(b.offsetByCodePoints(b.length(), -1));
				typedAt = System.currentTimeMillis();
			}
			case ENTER -> {
				if (register && focus == 0 && again.length() == 0 && password.length() > 0) focus = 1;
				else submit();
			}
			case ESCAPE -> say("Sign in to play, or press Leave.", false);
		}
	}

	private static boolean in(int[] box, int x, int y) {
		return box[2] > 0 && x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3];
	}

	public void click(int x, int y) {
		if (done) return;
		if (in(boxPassword, x, y)) focus = 0;
		else if (register && in(boxAgain, x, y)) focus = 1;
		else if (in(boxShow, x, y)) shown = !shown;
		else if (in(boxGo, x, y)) submit();
		else if (in(boxLeave, x, y)) leave();
	}

	/** The player would rather go: the server is told, and sends them out. */
	public void leave() {
		if (left) return;
		left = true;
		busy = false;
		say("Leaving...", false);
		send.accept(Wire.QUIT);
	}

	/** Sends what is typed, if it can be right at all. The server looks at it again. */
	public void submit() {
		if (busy || done || left) return;
		String pw = password.toString();
		if (pw.isEmpty()) {
			focus = 0;
			say("Type " + (register ? "a" : "your") + " password.", true);
			return;
		}
		if (register) {
			if (pw.length() < shortest) {
				focus = 0;
				say("Too short: at least " + shortest + " characters.", true);
				return;
			}
			if (again.length() == 0) {
				focus = 1;
				say("Type it once more, to be sure.", false);
				return;
			}
			if (!pw.contentEquals(again)) {
				again.setLength(0);
				focus = 1;
				say("The two are not the same. Type it again.", true);
				return;
			}
		}
		busy = true;
		busySince = System.currentTimeMillis();
		say("", false);
		send.accept(Wire.join(register ? Wire.REGISTER : Wire.LOGIN, pw));
	}

	// ------------------------------------------------------------------ what it looks like

	private static List<String> wrap(Surface s, String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String tried = line.length() == 0 ? word : line + " " + word;
			if (line.length() > 0 && s.textWidth(tried) > width) {
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			} else {
				line.setLength(0);
				line.append(tried);
			}
		}
		if (line.length() > 0) lines.add(line.toString());
		return lines;
	}

	/** A crown of eleven by seven squares, each {@code unit} pixels: the one in the server's name. */
	public static void crown(Surface s, int x, int y, int unit) {
		String[] rows = {"X....X....X", "X....X....X", "XX..XXX..XX", "XXX.XXX.XXX", "XXXXXXXXXXX", "XRXXXBXXXRX", "DDDDDDDDDDD"};
		for (int r = 0; r < rows.length; r++) {
			for (int c = 0; c < 11; c++) {
				char ch = rows[r].charAt(c);
				if (ch == '.') continue;
				int colour = ch == 'R' ? 0xFFE23B32 : ch == 'B' ? 0xFF3FA7F5 : ch == 'D' ? 0xFFC98F12 : r < 2 ? 0xFFFFE38A : 0xFFFFC83D;
				s.fill(x + c * unit, y + r * unit, unit, unit, colour);
			}
		}
	}

	/** The width of a name that may have the crown in it. */
	private static int nameWidth(Surface s, String name, boolean big) {
		int k = big ? 2 : 1, at = name.indexOf(CROWN);
		if (at < 0) return s.textWidth(name) * k;
		return (s.textWidth(name.substring(0, at)) + s.textWidth(name.substring(at + CROWN.length()))) * k + 11 * k + 2 * k;
	}

	/** Draws a name; where it has the crown, the crown is drawn, since not every font has one. */
	private static void name(Surface s, String name, int x, int y, boolean big, int argb) {
		int k = big ? 2 : 1, at = name.indexOf(CROWN);
		if (at < 0) {
			if (big) s.bigText(name, x, y, argb);
			else s.text(name, x, y, argb);
			return;
		}
		String before = name.substring(0, at), after = name.substring(at + CROWN.length());
		if (big) s.bigText(before, x, y, argb);
		else s.text(before, x, y, argb);
		x += s.textWidth(before) * k + k;
		crown(s, x, y, k);
		x += 11 * k + k;
		if (big) s.bigText(after, x, y, argb);
		else s.text(after, x, y, argb);
	}

	private static void frame(Surface s, int x, int y, int w, int h, int argb) {
		s.fill(x, y, w, 1, argb);
		s.fill(x, y + h - 1, w, 1, argb);
		s.fill(x, y + 1, 1, h - 2, argb);
		s.fill(x + w - 1, y + 1, 1, h - 2, argb);
	}

	private void field(Surface s, int[] box, String label, StringBuilder value, boolean focused, int x, int y, int w, long now) {
		s.text(label, x, y, focused ? GOLD : DIM);
		y += Surface.LINE + 1;
		box[0] = x;
		box[1] = y;
		box[2] = w;
		box[3] = FIELD_H;
		s.fill(x, y, w, FIELD_H, 0xE0090A12);
		frame(s, x, y, w, FIELD_H, focused ? GOLD : 0xFF4C4C60);
		String text;
		if (shown) text = value.toString();
		else {
			StringBuilder stars = new StringBuilder();
			for (int i = value.codePointCount(0, value.length()); i > 0; i--) stars.append('*');
			text = stars.toString();
		}
		// A long password shows its end, where the typing is.
		while (text.length() > 0 && s.textWidth(text) > w - 10) text = text.substring(Character.charCount(text.codePointAt(0)));
		int ty = y + (FIELD_H - 8) / 2;
		s.text(text, x + 4, ty, WHITE);
		boolean blink = (now - Math.max(began, typedAt)) / 500 % 2 == 0;
		if (focused && !busy && blink) s.fill(x + 4 + s.textWidth(text) + (text.isEmpty() ? 0 : 1), ty - 1, 1, 10, GOLD);
	}

	/** How high the card is for this screen: it depends on what is asked. */
	private int cardHeight(Surface s, int inner) {
		int h = 16 + 8 + Surface.LINE + 3;
		h += wrap(s, intro(), inner).size() * Surface.LINE + 6;
		h += (Surface.LINE + 1 + FIELD_H + 5) * (register ? 2 : 1);
		h += 11 + 3 + 2 * Surface.LINE + 3 + BUTTON_H + 6 + Surface.LINE;
		return h;
	}

	private String intro() {
		return register ? "You are new here. Choose a password: it guards your place in the realm." : "Type your password to enter the realm.";
	}

	/** Draws the whole screen, w by h, with the mouse at (mx, my). */
	public void render(Surface s, int w, int h, int mx, int my, long now) {
		if (busy && now - busySince > ANSWER_MS) {
			busy = false;
			say("No answer from the server. Try again.", true);
		}
		s.art(w, h);

		int inner = PANEL_W - 2 * PAD;
		int cardH = cardHeight(s, inner) + 2 * PAD;
		// On a wide screen the card stands on the dark left of the picture; on a narrow one in the middle.
		boolean wide = w >= 300;
		int cardX = wide ? Math.max(8, Math.min(w / 14, 40)) : (w - PANEL_W) / 2;
		int cardY = Math.max(4, (h - cardH - 12) / 2);

		// The picture is darkened where the card stands, fading out towards the hero.
		int shade = wide ? Math.min(w, cardX + PANEL_W + 90) : w;
		int steps = 30;
		for (int i = 0; i < steps; i++) {
			int x0 = shade * i / steps, x1 = shade * (i + 1) / steps;
			int alpha = wide ? (int) (150 * (1 - i / (float) steps)) : 110;
			s.fill(x0, 0, x1 - x0, h, alpha << 24);
		}

		s.fill(cardX + 2, cardY + 3, PANEL_W, cardH, 0x50000000);
		s.fill(cardX, cardY, PANEL_W, cardH, 0xD2101320);
		frame(s, cardX, cardY, PANEL_W, cardH, 0xFF3A3D52);
		s.fill(cardX, cardY, PANEL_W, 2, GOLD_DEEP);

		int x = cardX + PAD, y = cardY + PAD;
		int titleW = nameWidth(s, serverName, true);
		if (titleW <= inner) name(s, serverName, x + (inner - titleW) / 2, y, true, GOLD);
		else name(s, serverName, x + Math.max(0, (inner - nameWidth(s, serverName, false)) / 2), y + 4, false, GOLD);
		y += 16 + 4;
		s.fill(x, y, inner, 1, 0xFF3A3D52);
		y += 4;

		String hello = (register ? "Welcome, " : "Welcome back, ") + playerName + "!";
		while (hello.length() > 4 && s.textWidth(hello) > inner) hello = hello.substring(0, hello.length() - 2) + "!";
		s.text(hello, x, y, WHITE);
		y += Surface.LINE + 3;
		for (String line : wrap(s, intro(), inner)) {
			s.text(line, x, y, SOFT);
			y += Surface.LINE;
		}
		y += 6;

		field(s, boxPassword, "Password", password, focus == 0 || !register, x, y, inner, now);
		y += Surface.LINE + 1 + FIELD_H + 5;
		if (register) {
			field(s, boxAgain, "The same again", again, focus == 1, x, y, inner, now);
			y += Surface.LINE + 1 + FIELD_H + 5;
		} else boxAgain[2] = 0;

		// A little box to see what is typed.
		boxShow[0] = x;
		boxShow[1] = y;
		boxShow[2] = 11 + 4 + s.textWidth("Show what I type");
		boxShow[3] = 11;
		boolean overShow = in(boxShow, mx, my);
		s.fill(x, y + 1, 9, 9, 0xE0090A12);
		frame(s, x, y + 1, 9, 9, overShow ? GOLD : 0xFF6A6A80);
		if (shown) s.fill(x + 2, y + 3, 5, 5, GOLD);
		s.text("Show what I type", x + 13, y + 2, overShow ? WHITE : DIM);
		y += 11 + 3;

		// Two lines for what the server, or this screen, has to say.
		String told = message;
		int colour = messageIsError ? RED : SOFT;
		if (told.isEmpty()) {
			colour = DIM;
			if (busy) told = register ? "Keeping your password..." : "Checking...";
			else if (register) told = shortest + " to " + longest + " characters, no spaces.";
			else if (triesLeft <= 3) told = triesLeft + (triesLeft == 1 ? " try left." : " tries left.");
		}
		List<String> lines = told.isEmpty() ? List.of() : wrap(s, told, inner);
		for (int i = 0; i < Math.min(2, lines.size()); i++) s.text(lines.get(i), x, y + i * Surface.LINE, colour);
		y += 2 * Surface.LINE + 3;

		boxGo[0] = x;
		boxGo[1] = y;
		boxGo[2] = inner;
		boxGo[3] = BUTTON_H;
		boolean overGo = in(boxGo, mx, my) && !busy;
		int top = busy ? 0xFF6B6658 : overGo ? 0xFFFFE28A : GOLD, bottom = busy ? 0xFF57534A : overGo ? GOLD : GOLD_DEEP;
		s.fill(x, y, inner, BUTTON_H / 2, top);
		s.fill(x, y + BUTTON_H / 2, inner, BUTTON_H - BUTTON_H / 2, bottom);
		frame(s, x, y, inner, BUTTON_H, 0xFF2A2210);
		String go = busy ? "One moment..." : register ? "Create my password" : "Enter the realm";
		int gx = x + (inner - s.textWidth(go)) / 2, gy = y + (BUTTON_H - 8) / 2;
		if (busy) s.text(go, gx, gy, 0xFFD8D4C8);
		else s.plainText(go, gx, gy, 0xFF2A1E05);
		y += BUTTON_H + 6;

		String leave = "Leave";
		boxLeave[0] = x - 2;
		boxLeave[1] = y - 2;
		boxLeave[2] = s.textWidth(leave) + 4;
		boxLeave[3] = Surface.LINE + 3;
		boolean overLeave = in(boxLeave, mx, my);
		s.text(leave, x, y, overLeave ? WHITE : DIM);
		if (overLeave) s.fill(x, y + Surface.LINE, s.textWidth(leave), 1, WHITE);
		int seconds = secondsLeft(now);
		if (seconds >= 0) {
			String time = "Time left " + seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
			s.text(time, x + inner - s.textWidth(time), y, seconds <= 20 ? RED : DIM);
		}

		String by = "by Dynacrown" + CROWN;
		int byW = nameWidth(s, by, false);
		name(s, by, cardX + (PANEL_W - byW) / 2, Math.min(h - Surface.LINE - 1, cardY + cardH + 5), false, 0xFFB8B8C4);
	}
}

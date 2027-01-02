package com.dynacrown.dynalaptop.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import com.dynacrown.dynalaptop.core.Arena;
import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Web;
import com.dynacrown.dynalaptop.core.Wire;

/** The networks in reach of this laptop: join one, leave it; the owner of a router names it and sets its password here. */
final class NetApp extends App {
	private final Field pass = field("f:pass", Wire.PASS, false), name = field("f:name", Wire.NAME, false), newPass = field("f:newpass", Wire.PASS, false);
	private String selected = "";
	private int came = -1;

	NetApp(Os os) {
		super(os, "net", 258, 142);
		pass.secret = true;
		os.send(Wire.NET);
	}

	private Os.Net net() {
		for (Os.Net n : os.nets) if (n.key().equals(selected)) return n;
		return null;
	}

	private void select(String key) {
		selected = key;
		Os.Net n = net();
		pass.set("");
		newPass.set("");
		name.set(n == null ? "" : n.name());
		focus = n != null && n.mine() ? name : pass;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (came != os.netsCame) {
			came = os.netsCame;
			// The list is new: keep what was picked if it is still there, else the one this laptop is on, else the nearest.
			if (net() == null) select(os.online() ? os.linkKey : os.nets.isEmpty() ? "" : os.nets.get(0).key());
		}
		u.text("In reach", x + 4, y + 6, Os.SOFT);
		u.button("scan", "Look again", x + 64, y + 3, 60);
		for (int i = 0; i < os.nets.size() && i < 6; i++) {
			Os.Net n = os.nets.get(i);
			int ry = y + 19 + i * 20;
			boolean on = n.key().equals(os.linkKey), picked = n.key().equals(selected);
			u.box(x + 4, ry, 120, 19, picked ? os.accent() : Os.RULE, u.over(x + 4, ry, 120, 19) || picked ? Os.WHITE : 0xFFE9EAF0);
			for (int b = 0; b < 3; b++) u.fill(x + 7 + b * 4, ry + 11 - b * 3, 3, 3 + b * 3, b < n.bars() ? (on ? 0xFF2F8F47 : Os.INK) : Os.RULE);
			u.text(u.fit(n.name(), n.locked() ? 86 : 98), x + 21, ry + 2, Os.INK);
			u.text(u.fit(on ? "You are on it" : "of " + n.owner(), 98), x + 21, ry + 10, on ? 0xFF2F8F47 : Os.SOFT);
			if (n.locked()) u.icon("lock", x + 110, ry + 3, 1);
			u.hot("n:" + n.key(), x + 4, ry, 120, 19);
		}
		int px = x + 130, pw = w - 134;
		u.fill(x + 127, y + 3, 1, h - 6, Os.RULE);
		Os.Net n = net();
		if (n == null) {
			List<String> lines = u.wrap(os.nets.isEmpty() ? "No router reaches this laptop. Craft a router and put it down within 24 blocks of it." : "Pick a network on the left.", pw);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), px, y + 6 + i * Surface.LINE, Os.SOFT);
			return;
		}
		boolean on = n.key().equals(os.linkKey);
		u.text(u.fit(n.name(), pw), px, y + 5, Os.INK);
		u.text(u.fit((n.mine() ? "Your router" : "Router of " + n.owner()) + ", " + (n.locked() ? "password" : "open"), pw), px, y + 15, Os.SOFT);
		u.text(n.count() == 1 ? "1 laptop on it" : n.count() + " laptops on it", px, y + 25, Os.SOFT);
		if (on) {
			u.button("leave", "Leave", px, y + 37, 50);
		} else if (n.locked() && !n.mine()) {
			u.field("f:pass", pass, px, y + 37, pw - 40, 13);
			u.button("join", "Join", px + pw - 37, y + 37, 37, true);
		} else {
			u.button("join", "Join", px, y + 37, 50, true);
		}
		if (!n.mine()) return;
		u.fill(px, y + 54, pw, 1, Os.RULE);
		u.text("Name", px, y + 61, Os.SOFT);
		u.field("f:name", name, px + 28, y + 58, pw - 58, 13);
		u.button("rname", "Set", px + pw - 27, y + 58, 27);
		u.text("Pass", px, y + 77, Os.SOFT);
		u.field("f:newpass", newPass, px + 28, y + 74, pw - 58, 13);
		u.button("rpass", "Set", px + pw - 27, y + 74, 27);
		u.text(u.fit("Empty: open to all.", pw), px, y + 90, Os.SOFT);
		if (!on) return;
		int row = 0;
		for (String member : os.linkMembers) {
			if (member.equals(os.owner) || row >= 3) continue;
			int ry = y + 101 + row++ * 13;
			u.text(u.fit(member, pw - 44), px, ry + 3, Os.INK);
			u.button("kick:" + member, "Remove", px + pw - 42, ry, 42);
		}
		if (row == 0) u.text("Nobody else is on it.", px, y + 104, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("scan")) os.send(Wire.NET);
		else if (what.startsWith("n:")) select(what.substring(2));
		else if (what.equals("join")) {
			os.send(Wire.JOIN, selected, pass.text());
			pass.set("");
		} else if (what.equals("leave")) os.send(Wire.LEAVE);
		else if (what.equals("rname")) os.send(Wire.RNAME, selected, name.text());
		else if (what.equals("rpass")) {
			os.send(Wire.RPASS, selected, newPass.text());
			newPass.set("");
		} else if (what.startsWith("kick:")) os.send(Wire.KICK, selected, what.substring(5));
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER && net() != null) act(focus == name ? "rname" : focus == newPass ? "rpass" : "join", 0, 0);
		else super.key(k);
	}

	@Override
	String state() {
		return "on=" + os.linkName + " nets=" + os.nets.size() + " picked=" + (net() == null ? "" : net().name());
	}
}

/**
 * The games of a router, for two to four players of whom any may be a bot: Trails, Tank Battle,
 * Ping Pong, Snakes and Painters. The server plays; this window shows the board and sends what
 * its player does.
 */
final class TrailsApp extends App {
	private static final int CELL = 4, BW = Arena.COLS * CELL, BH = Arena.ROWS * CELL;
	private static final String[] HOW = {"Arrows or WASD steer. Enter starts.", "Arrows or WASD drive, Space shoots.", "The mouse or the arrows move your bat.", "Arrows or WASD steer. Eat the apples.", "Arrows or WASD: walk and paint squares."};
	private static final String[] RULE = {"Keep off walls and trails.", "Space shoots. Number: lives.", "Do not let it past. Number: lives.", "Keep off snakes and the edge.", "The most squares win."};
	private int sent = -1, aimed = -1, mouseWas = -1;
	/** The way the server believes is held, in this round. */
	private int told = Arena.STOP;
	private long aimedAt;
	/** The ways that are held down, the newest last. */
	private final List<Integer> held = new ArrayList<>();

	TrailsApp(Os os) {
		super(os, "trails", 246, 138);
	}

	private int me() {
		for (int i = 0; i < 4; i++) if (os.seatKind[i].equals("p") && os.seatName[i].equals(os.owner)) return i;
		return -1;
	}

	private int seated() {
		int n = 0;
		for (String kind : os.seatKind) if (!kind.equals("-")) n++;
		return n;
	}

	private int game() {
		return Math.max(0, java.util.Arrays.asList(Arena.GAMES).indexOf(os.arenaGame));
	}

	private boolean steered() {
		return os.arenaGame.equals(Arena.TRAILS) || os.arenaGame.equals(Arena.SNAKES);
	}

	@Override
	String heading() {
		return Arena.NAMES[game()];
	}

	/** The squares of a board, run by run of one colour. */
	private void squares(Os.Ui u, int x, int y, int cols, int rows, int cell) {
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols;) {
				char ink = os.grid[r * cols + c];
				int end = c + 1;
				while (end < cols && os.grid[r * cols + end] == ink) end++;
				int colour = ink >= '0' && ink <= '3' ? Os.SEAT[ink - '0'] : ink == '#' ? 0xFF7C8196 : ink == '+' ? 0xFFB5652B : 0;
				if (colour != 0) u.fill(x + c * cell, y + r * cell, (end - c) * cell, cell, colour);
				if (ink == '*') for (int k = c; k < end; k++) u.fill(x + k * cell + 1, y + r * cell + 1, cell - 2, cell - 2, 0xFFFF5A4F);
				if (ink == '+') u.fill(x + c * cell, y + r * cell + cell / 2, (end - c) * cell, 1, 0xFF7A3F16);
				c = end;
			}
		}
	}

	private void board(Os.Ui u, int x, int y) {
		switch (os.arenaGame) {
			case Arena.TANKS, Arena.PAINT -> {
				int cell = CELL * 2;
				boolean tanks = os.arenaGame.equals(Arena.TANKS);
				squares(u, x, y, Arena.WIDE_COLS, Arena.WIDE_ROWS, cell);
				for (int i = 0; i < 4; i++) {
					if (!os.seatAlive[i]) continue;
					int tx = x + Math.min(Arena.WIDE_COLS - 1, os.seatX[i]) * cell, ty = y + Math.min(Arena.WIDE_ROWS - 1, os.seatY[i]) * cell;
					if (!tanks) {
						u.fill(tx + 1, ty + 1, cell - 2, cell - 2, Os.WHITE);
						u.fill(tx + 2, ty + 2, cell - 4, cell - 4, Os.SEAT[i]);
						continue;
					}
					u.fill(tx + 1, ty + 1, cell - 2, cell - 2, Os.SEAT[i]);
					int d = os.seatDir[i] & 3;
					// The gun: from the middle to the edge it looks at.
					if (d == 0) u.fill(tx + 3, ty, 2, 5, Os.WHITE);
					else if (d == 1) u.fill(tx + 3, ty + 3, 5, 2, Os.WHITE);
					else if (d == 2) u.fill(tx + 3, ty + 3, 2, 5, Os.WHITE);
					else u.fill(tx, ty + 3, 5, 2, Os.WHITE);
				}
				for (int[] shot : os.shots) u.fill(x + shot[0] * cell + 3, y + shot[1] * cell + 3, 2, 2, 0xFFFFE27A);
			}
			case Arena.PONG -> {
				for (int i = 0; i < 4; i++) {
					boolean bat = os.seatAlive[i];
					int half = (i < 2 ? Arena.PAD_SIDE : Arena.PAD_END) / 2, pad = os.seatDir[i];
					if (i == 0 && bat) u.fill(x, y + pad - half, 2, half * 2, Os.SEAT[i]);
					else if (i == 1 && bat) u.fill(x + BW - 2, y + pad - half, 2, half * 2, Os.SEAT[i]);
					else if (i == 2 && bat) u.fill(x + pad - half, y, half * 2, 2, Os.SEAT[i]);
					else if (bat) u.fill(x + pad - half, y + BH - 2, half * 2, 2, Os.SEAT[i]);
				}
				for (int k = 0; k < BH; k += 8) u.fill(x + BW / 2, y + k + 2, 1, 4, 0xFF2B3050);
				for (int[] ball : os.shots) u.fill(x + Math.max(0, Math.min(BW - Arena.BALL, ball[0] - 1)), y + Math.max(0, Math.min(BH - Arena.BALL, ball[1] - 1)), Arena.BALL, Arena.BALL, Os.WHITE);
			}
			default -> {
				squares(u, x, y, Arena.COLS, Arena.ROWS, CELL);
				for (int i = 0; i < 4; i++) if (os.seatAlive[i]) u.fill(x + os.seatX[i] * CELL, y + os.seatY[i] * CELL, CELL, CELL, Os.WHITE);
			}
		}
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		int bw = BW, bh = BH;
		u.box(x + 3, y + 3, bw + 2, bh + 2, 0xFF2B3050, 0xFF0B0D18);
		if (!os.online()) {
			List<String> lines = u.wrap("The games are played over a router, with the players on it: Trails, Tank Battle, Ping Pong, Snakes and Painters. This laptop is on no network.", bw - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 10, y + 12 + i * Surface.LINE, 0xFFB9BCC8);
			u.button("net", "Open Network", x + 10, y + 74, 80, true);
			return;
		}
		boolean lobby = Arena.LOBBY.equals(os.arenaState), run = Arena.RUN.equals(os.arenaState);
		int me = me(), game = game();
		if (!lobby) board(u, x + 4, y + 4);
		// The bat follows the mouse while it is over the table.
		if (run && os.arenaGame.equals(Arena.PONG)) u.hot("table", x + 4, y + 4, bw, bh);
		if (run && me >= 0 && os.seatAlive[me] && os.arenaGame.equals(Arena.PONG) && os.arenaCount == 0 && u.over(x + 4, y + 4, bw, bh)) {
			int at = me < 2 ? os.my - (y + 4) : os.mx - (x + 4);
			long now = System.currentTimeMillis();
			if (at != mouseWas && at != aimed && now - aimedAt >= 40) {
				aimed = at;
				aimedAt = now;
				os.send(Wire.TURN, "" + (Arena.AIM + at));
			}
			mouseWas = at;
		}
		String big = lobby ? (seated() < 2 ? "Waiting for players" : "Ready when you are") : Arena.OVER.equals(os.arenaState) ? (os.arenaWinner.isEmpty() ? "Nobody wins" : os.arenaWinner + " wins!")
				: os.arenaCount > 0 ? "Get ready: " + os.arenaCount : "";
		if (!big.isEmpty()) {
			int tw = u.s.textWidth(big);
			u.fill(x + 4 + (bw - tw) / 2 - 4, y + 4 + bh / 2 - 7, tw + 8, 14, 0xD0000000);
			u.text(big, x + 4 + (bw - tw) / 2, y + 4 + bh / 2 - 4, Os.WHITE);
		}
		String hint = me < 0 ? (lobby ? "Sit down to play." : "You are watching.") : lobby ? HOW[game] : os.seatAlive[me] ? RULE[game] : "You are out.";
		u.text(u.fit("On " + os.linkName, bw), x + 4, y + bh + 9, Os.SOFT);
		u.text(u.fit(hint, w - 8), x + 4, y + h - 11, Os.SOFT);

		int px = x + bw + 12, pw = w - bw - 16;
		u.text("Players", px, y + 4, Os.SOFT);
		if (!lobby && os.arenaTime >= 0) {
			String time = os.arenaTime / 60 + ":" + (os.arenaTime % 60 < 10 ? "0" : "") + os.arenaTime % 60;
			u.text(time, px + pw - u.s.textWidth(time), y + 4, Os.INK);
		}
		for (int i = 0; i < 4; i++) {
			int ry = y + 15 + i * 12;
			boolean taken = !os.seatKind[i].equals("-");
			u.fill(px, ry + 1, 7, 7, taken ? Os.SEAT[i] : Os.RULE);
			// In a round of a game with lives, lengths or squares that number is shown; else the rounds won.
			String score = !taken ? "" : lobby || game == 0 ? "" + os.seatScore[i] : "" + os.seatHp[i];
			String who = taken ? os.seatName[i] : "free";
			boolean out = taken && !lobby && !os.seatAlive[i];
			u.text(u.fit(who, pw - 14 - u.s.textWidth(score)), px + 10, ry + 1, !taken || out ? Os.SOFT : Os.INK);
			u.text(score, px + pw - u.s.textWidth(score), ry + 1, Os.INK);
			if (i == me) u.fill(px + 10, ry + 10, Math.min(pw - 12, u.s.textWidth(who)), 1, Os.SEAT[i]);
		}
		if (lobby) {
			u.button("game-", "<", px, y + 64, 12);
			String name = u.fit(Arena.NAMES[game], pw - 28);
			u.text(name, px + (pw - u.s.textWidth(name)) / 2, y + 67, Os.INK);
			u.button("game+", ">", px + pw - 12, y + 64, 12);
			u.button(me < 0 ? "sit" : "stand", me < 0 ? "Sit down" : "Get up", px, y + 79, pw);
			u.button("bot+", "+ Bot", px, y + 94, pw / 2 - 1);
			u.button("bot-", "- Bot", px + pw / 2 + 1, y + 94, pw / 2 - 1);
			u.button("go", "Start", px, y + 109, pw, true);
		}
	}

	private boolean playing() {
		int me = me();
		return me >= 0 && Arena.RUN.equals(os.arenaState) && os.seatAlive[me];
	}

	private void turn(int dir) {
		if (!playing()) return;
		sent = dir;
		os.send(Wire.TURN, "" + dir);
	}

	/** A way was pressed. A light and a snake are told each time; a tank, a bat and a painter only when what is held changes. */
	private void press(int dir) {
		if (steered()) {
			turn(dir);
			return;
		}
		fresh();
		held.remove((Integer) dir);
		held.add(dir);
		if (told != dir) tell(dir);
	}

	/** Between two rounds the server forgets what was held; so must this, or the first key of the next round is not sent. */
	private void fresh() {
		if (!playing() || steered() || os.arenaCount > 0) told = Arena.STOP;
	}

	private void tell(int dir) {
		if (!playing()) return;
		turn(dir);
		told = dir;
	}

	private void release(int dir) {
		fresh();
		if (!held.remove((Integer) dir) || steered()) return;
		int now = held.isEmpty() ? Arena.STOP : held.get(held.size() - 1);
		if (now != told) tell(now);
	}

	private void pick(int step) {
		os.send(Wire.GAME, Arena.GAMES[(game() + step + Arena.GAMES.length) % Arena.GAMES.length]);
	}

	@Override
	void act(String what, int px, int py) {
		switch (what) {
			case "net" -> os.open("net");
			case "sit" -> os.send(Wire.SEAT);
			case "stand" -> os.send(Wire.STAND);
			case "bot+" -> os.send(Wire.BOT, "+");
			case "bot-" -> os.send(Wire.BOT, "-");
			case "go" -> os.send(Wire.GO);
			case "game-" -> pick(-1);
			case "game+" -> pick(1);
			default -> {
			}
		}
	}

	private static int way(String key) {
		return switch (key) {
			case "UP", "w", "W" -> 0;
			case "RIGHT", "d", "D" -> 1;
			case "DOWN", "s", "S" -> 2;
			case "LEFT", "a", "A" -> 3;
			default -> -1;
		};
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) {
			if (Arena.LOBBY.equals(os.arenaState) && me() >= 0) os.send(Wire.GO);
			return;
		}
		int dir = way(k.name());
		if (dir >= 0) press(dir);
	}

	@Override
	void typed(String t) {
		for (char c : t.toCharArray()) {
			int dir = way("" + c);
			if (dir >= 0) press(dir);
			else if (c == ' ' && os.arenaGame.equals(Arena.TANKS) && playing()) os.send(Wire.TURN, "" + Arena.FIRE);
		}
	}

	@Override
	void let(String key) {
		int dir = way(key);
		if (dir >= 0) release(dir);
	}

	@Override
	String state() {
		int me = me();
		return "state=" + os.arenaState + " seated=" + seated() + " me=" + me + " alive=" + (me >= 0 && os.seatAlive[me]) + " winner=" + os.arenaWinner + " sent=" + sent + " game=" + os.arenaGame
				+ " hp=" + os.seatHp[0] + "," + os.seatHp[1] + "," + os.seatHp[2] + "," + os.seatHp[3] + " shots=" + os.shots.size() + " time=" + os.arenaTime + " at=" + (me < 0 ? "-" : os.seatX[me] + "," + os.seatY[me]);
	}
}

/** A small browser for the web a router carries. The sites are the server's; dynatok.com is DynaTok itself. */
final class BrowserApp extends App {
	private final Field address = field("f:address", Wire.URL, false);
	private final List<String> history = new ArrayList<>();
	private String asked = "", title = "", body = "";
	private boolean waiting;
	private int came, scroll, pageX, pageY, pageW, pageH, total;
	private Guest guest;
	/** The lines of the page as they were drawn last: what a link's number means. */
	private final List<String> targets = new ArrayList<>();

	BrowserApp(Os os) {
		super(os, "browser", 264, 150);
		stretch = true;
		go(Web.HOME, true);
	}

	private void go(String where, boolean remember) {
		asked = Web.address(where);
		address.set(asked);
		waiting = true;
		came = os.pagesCame;
		if (remember && (history.isEmpty() || !history.get(history.size() - 1).equals(asked))) history.add(asked);
		os.send(Wire.WEB, asked);
	}

	private void leaveGuest() {
		if (guest != null) guest.shown(false);
		guest = null;
	}

	@Override
	void closed() {
		leaveGuest();
	}

	@Override
	String heading() {
		return title.isEmpty() ? "Browser" : title + " - Browser";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (waiting && os.pagesCame != came && os.pageAddress.equals(asked)) {
			waiting = false;
			leaveGuest();
			title = os.pageTitle;
			body = os.pageBody;
			scroll = 0;
			if (body.startsWith("@")) {
				guest = os.guest(body.substring(1));
				if (guest != null) {
					guest.shown(true);
					focus = null;
				}
			}
		}
		u.button("back", "<", x + 3, y + 3, 15);
		u.button("home", "Home", x + 20, y + 3, 30);
		u.field("f:address", address, x + 52, y + 3, w - 82, 13);
		u.button("go", "Go", x + w - 28, y + 3, 25, true);
		pageX = x + 3;
		pageY = y + 19;
		pageW = w - 6;
		pageH = h - 21;
		targets.clear();
		if (guest != null) {
			u.fill(pageX, pageY, pageW, pageH, 0xFF08080C);
			guest.draw(u.s, pageX, pageY, pageW, pageH, os.mx, os.my);
			u.hot("guest", pageX, pageY, pageW, pageH);
			return;
		}
		u.box(pageX, pageY, pageW, pageH, Os.RULE, Os.WHITE);
		String text = waiting && body.isEmpty() ? "Loading " + asked + " ..." : body.startsWith("@")
				? body.equals(Web.PHOTOS_PAGE) ? "# Your photos cannot be shown here\nThey are the photos and videos of your Pocket Phone. With Pocket Phone 0.11 or newer in your game, this address shows them: a list, and the one you choose large beside it.\n---\n[Home](home.dyna)"
				: "# DynaTok cannot be shown here\nDynaTok comes with the Pocket Phone mod. With Pocket Phone in your game and on this server, this address opens DynaTok itself: the videos, the hearts and the comments.\n---\n[Home](home.dyna)"
				: body;
		int ly = pageY + 4 - scroll, bottom = pageY + pageH - 2, wide = pageW - 12;
		for (String line : text.split("\n")) {
			if (line.equals("---")) {
				if (ly >= pageY + 2 && ly + 3 < bottom) u.fill(pageX + 5, ly + 2, wide, 1, Os.RULE);
				ly += 6;
				continue;
			}
			boolean head = line.startsWith("# ");
			int close = line.indexOf("]("), link = line.startsWith("[") && line.endsWith(")") && close > 0 ? targets.size() : -1;
			String words = head ? line.substring(2) : link >= 0 ? line.substring(1, close) : line;
			if (link >= 0) targets.add(line.substring(close + 2, line.length() - 1));
			List<String> wrapped = u.wrap(words, wide);
			for (String part : wrapped) {
				if (ly >= pageY + 2 && ly + 8 <= bottom) {
					if (head) {
						u.text(part, pageX + 6, ly, os.accent() == Os.ACCENT[0] ? 0xFF9A6A00 : os.accent());
						u.text(part, pageX + 7, ly, os.accent() == Os.ACCENT[0] ? 0xFF9A6A00 : os.accent());
					} else if (link >= 0) {
						int tw = u.s.textWidth(part);
						boolean over = u.over(pageX + 6, ly - 1, tw, 10);
						u.text(part, pageX + 6, ly, over ? 0xFF0B3FB5 : 0xFF2458D0);
						u.fill(pageX + 6, ly + 8, tw, 1, over ? 0xFF0B3FB5 : 0xFF9DB4EE);
						u.hot("l:" + link, pageX + 6, ly - 1, tw, 10);
					} else {
						u.text(part, pageX + 6, ly, Os.INK);
					}
				}
				ly += Surface.LINE + (link >= 0 ? 2 : 0);
			}
			if (head) ly += 3;
		}
		total = ly + scroll - pageY;
		if (total > pageH) {
			// How far down the page is, at its right edge.
			int barH = Math.max(8, pageH * pageH / total), barY = pageY + 1 + (pageH - 2 - barH) * scroll / Math.max(1, total - pageH);
			u.fill(pageX + pageW - 3, barY, 2, barH, 0xFF8A8D9A);
		}
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("back")) {
			if (history.size() > 1) {
				history.remove(history.size() - 1);
				go(history.get(history.size() - 1), false);
			}
		} else if (what.equals("home")) go(Web.HOME, true);
		else if (what.equals("go")) go(address.text(), true);
		else if (what.startsWith("l:")) {
			int i = Wire.number(what.substring(2), -1);
			if (i >= 0 && i < targets.size()) go(targets.get(i), true);
		} else if (what.equals("guest") && guest != null) {
			focus = null;
			guest.down(os.mx - pageX, os.my - pageY);
		}
	}

	@Override
	void released(int px, int py) {
		if (guest != null) guest.up(os.mx - pageX, os.my - pageY);
	}

	@Override
	void key(Os.Key k) {
		if (focus == address) {
			if (k == Os.Key.ENTER) go(address.text(), true);
			else super.key(k);
		} else if (guest != null) {
			guest.key(k);
		} else if (k == Os.Key.UP || k == Os.Key.DOWN) {
			scroll(k == Os.Key.UP ? 1 : -1);
		}
	}

	@Override
	void typed(String t) {
		if (focus == null && guest != null) guest.typed(t);
		else super.typed(t);
	}

	@Override
	void scroll(int lines) {
		if (guest != null) guest.scroll(os.mx - pageX, os.my - pageY, lines);
		else scroll = Math.max(0, Math.min(Math.max(0, total - pageH), scroll - lines * 2 * Surface.LINE));
	}

	@Override
	String state() {
		return "at=" + asked + " title=" + title + " waiting=" + waiting + " guest=" + (guest != null) + " links=" + targets.size() + " back=" + (history.size() - 1);
	}
}

/** Dyna Cloud, the account of the Pocket Phone: signed in here, the laptop's files are on the phone as well. */
final class CloudApp extends App {
	private final Field pass = field("f:pass", 64, false);

	CloudApp(Os os) {
		super(os, "cloud", 214, 112);
		pass.secret = true;
		os.send(Wire.CLOUD, "");
	}

	@Override
	String heading() {
		return "Dyna Cloud";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.icon("cloud", x + 6, y + 4, 2);
		u.text("Dyna Cloud", x + 36, y + 6, Os.INK);
		String state = os.cloud;
		String status = state.equals("on") ? "Signed in as " + os.owner : state.equals("off") ? "Not signed in" : state.equals("new") ? "No account yet" : "Not on this server";
		u.text(u.fit(status, w - 42), x + 36, y + 17, state.equals("on") ? 0xFF2F8F47 : Os.SOFT);
		u.fill(x + 4, y + 31, w - 8, 1, Os.RULE);
		String words = switch (state) {
			case "on" -> "Your " + (os.files.size() == 1 ? "file is" : os.files.size() + " files are") + " on your phone, too: open Dyna Drive there. What you write on one is on the other at once.";
			case "off" -> "Sign in with the password of your phone's Dyna Cloud account, and your files are on your phone as well.";
			case "new" -> "You have no Dyna Cloud account yet. Make one on your Pocket Phone, then sign in here.";
			default -> "Dyna Cloud comes with the Pocket Phone mod, which this server does not have. Your desk is still the same on every laptop here.";
		};
		List<String> lines = u.wrap(words, w - 12);
		for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 36 + i * Surface.LINE, Os.INK);
		int by = y + h - 18;
		if (state.equals("off")) {
			u.text("Password", x + 6, by + 3, Os.SOFT);
			u.field("f:pass", pass, x + 54, by, w - 112, 13);
			u.button("in", "Sign in", x + w - 54, by, 50, true);
		} else if (state.equals("on")) {
			u.button("out", "Sign out", x + w - 58, by, 54);
		} else {
			u.button("look", "Look again", x + w - 68, by, 64);
		}
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("in")) {
			os.send(Wire.CLOUD, "in", pass.text());
			pass.set("");
		} else if (what.equals("out")) os.send(Wire.CLOUD, "out");
		else if (what.equals("look")) os.send(Wire.CLOUD, "");
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER && os.cloud.equals("off")) act("in", 0, 0);
		else super.key(k);
	}

	@Override
	String state() {
		return "cloud=" + os.cloud;
	}
}

/** A chat for everybody on the same router. */
final class ChatApp extends App {
	private final Field say = field("f:say", Wire.SAY_CHARS, false);
	private int back;

	ChatApp(Os os) {
		super(os, "chat", 214, 132);
		stretch = true;
	}

	@Override
	String heading() {
		return os.online() ? "Chat on " + os.linkName : "Chat";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.box(x + 3, y + 3, w - 6, h - 22, Os.RULE, Os.WHITE);
		if (!os.online()) {
			List<String> lines = u.wrap("The chat is for the laptops on one router. This laptop is on no network.", w - 18);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 8, y + 8 + i * Surface.LINE, Os.SOFT);
			u.button("net", "Open Network", x + 8, y + 40, 80, true);
			return;
		}
		// From the newest line up, as many as fit.
		List<String[]> rows = new ArrayList<>();
		for (String[] line : os.chat) {
			boolean first = true;
			for (String part : u.wrap(line[0] + ": " + line[1], w - 16)) {
				rows.add(new String[] {part, first ? line[0] : ""});
				first = false;
			}
		}
		int fit = Math.max(1, (h - 28) / Surface.LINE);
		back = Math.max(0, Math.min(back, rows.size() - fit));
		int from = Math.max(0, rows.size() - fit - back);
		for (int i = from; i < rows.size() - back && i - from < fit; i++) {
			String[] row = rows.get(i);
			int ly = y + 6 + (i - from) * Surface.LINE;
			u.text(row[0], x + 7, ly, Os.INK);
			if (!row[1].isEmpty()) u.text(row[1] + ":", x + 7, ly, row[1].equals(os.owner) ? 0xFF2458D0 : 0xFF2F8F47);
		}
		if (os.chat.isEmpty()) u.text(os.linkMembers.size() < 2 ? "Nobody else is on " + os.linkName + " yet." : "Say hello to " + (os.linkMembers.size() - 1) + " on " + os.linkName + ".", x + 7, y + 6, Os.SOFT);
		u.field("f:say", say, x + 3, y + h - 16, w - 44, 13);
		u.button("send", "Send", x + w - 38, y + h - 16, 35, true);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("net")) os.open("net");
		else if (what.equals("send") && !say.text().trim().isEmpty()) {
			os.send(Wire.CHAT, say.text());
			say.set("");
			back = 0;
		}
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) act("send", 0, 0);
		else super.key(k);
	}

	@Override
	void scroll(int lines) {
		back = Math.max(0, back + lines);
	}

	@Override
	String state() {
		return "lines=" + os.chat.size() + (os.chat.isEmpty() ? "" : " last=" + os.chat.get(os.chat.size() - 1)[0] + ": " + os.chat.get(os.chat.size() - 1)[1]);
	}
}

/** One board for everybody on the router: what one draws, all see at once. */
final class BoardApp extends App {
	private static final int CELL = 4, SIDE = Wire.BOARD_SIDE;
	private int colour = 3;
	private boolean drawing;

	BoardApp(Os os) {
		super(os, "board", 200, 138);
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.box(x + 3, y + 3, SIDE * CELL + 2, SIDE * CELL + 2, 0xFF8A8D9A, Os.WHITE);
		if (!os.down) drawing = false;
		if (!os.online()) {
			List<String> lines = u.wrap("The board is shared by the laptops on one router. This laptop is on no network.", SIDE * CELL - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 9, y + 10 + i * Surface.LINE, Os.SOFT);
			u.button("net", "Open Network", x + 9, y + 58, 80, true);
			return;
		}
		if (drawing && u.front()) dot(os.mx - x - 4, os.my - y - 4);
		for (int r = 0; r < SIDE; r++) {
			for (int c = 0; c < SIDE;) {
				char ink = os.board[r * SIDE + c];
				int end = c + 1;
				while (end < SIDE && os.board[r * SIDE + end] == ink) end++;
				int i = Character.digit(ink, 16);
				if (i > 0) u.fill(x + 4 + c * CELL, y + 4 + r * CELL, (end - c) * CELL, CELL, PaintApp.COLOURS[i]);
				c = end;
			}
		}
		u.hot("board", x + 4, y + 4, SIDE * CELL, SIDE * CELL);
		int px = x + SIDE * CELL + 12;
		for (int i = 0; i < 16; i++) {
			int cx = px + (i % 4) * 13, cy = y + 4 + (i / 4) * 13;
			u.box(cx, cy, 12, 12, i == colour ? Os.INK : 0xFF8A8D9A, PaintApp.COLOURS[i]);
			if (i == colour) u.box(cx + 1, cy + 1, 10, 10, Os.WHITE, PaintApp.COLOURS[i]);
			u.hot("c:" + i, cx, cy, 12, 12);
		}
		List<String> lines = u.wrap("Everybody on " + os.linkName + " draws here.", 54);
		for (int i = 0; i < lines.size() && i < 4; i++) u.text(lines.get(i), px, y + 60 + i * Surface.LINE, Os.SOFT);
		u.button("keep", "Keep a copy", px - 2, y + 106, 56);
		if (os.linkMine) u.button("wipe", "Wipe", px - 2, y + 121, 56);
	}

	private void dot(int px, int py) {
		if (px < 0 || py < 0) return;
		int cx = px / CELL, cy = py / CELL;
		if (cx >= SIDE || cy >= SIDE) return;
		char ink = Character.forDigit(colour, 16);
		if (os.board[cy * SIDE + cx] == ink) return;
		os.board[cy * SIDE + cx] = ink;
		os.send(Wire.DOT, "" + cx, "" + cy, "" + ink);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("net")) os.open("net");
		else if (what.equals("board")) {
			drawing = true;
			dot(px - 4, py - 4);
		} else if (what.startsWith("c:")) colour = Wire.number(what.substring(2), colour);
		else if (what.equals("keep")) os.send(Wire.SAVE, Desk.PICTURE, "Board of " + os.linkName, SIDE + ":" + new String(os.board));
		else if (what.equals("wipe")) os.send(Wire.WIPE);
	}

	@Override
	String state() {
		int n = 0;
		for (char c : os.board) if (c != 'f') n++;
		return "dots=" + n + " colour=" + colour;
	}
}

/** A shell: the desk by typed commands, and a few things only a shell does. */
final class TermApp extends App {
	/** From dark to light; all of one width in the game's letters, so that the rows stand under each other. */
	private static final String SHADES = "#%&8Xxo=+-";
	private final Field in = field("f:in", 100, false);
	private final List<String> lines = new ArrayList<>();
	private String last = "";
	private int back;

	TermApp(Os os) {
		super(os, "term", 240, 132);
		stretch = true;
		print("DynaOS shell. Type help and press Enter.");
	}

	private void print(String line) {
		for (String part : line.split("\n", -1)) lines.add(part);
		while (lines.size() > 300) lines.remove(0);
	}

	private Desk.File file(String name) {
		return os.files.get(Desk.key(name.trim()));
	}

	private void run(String typed) {
		print(os.owner + "@dyna:~$ " + typed);
		String line = typed.trim();
		if (line.isEmpty()) return;
		last = line;
		int space = line.indexOf(' ');
		String cmd = (space < 0 ? line : line.substring(0, space)).toLowerCase(Locale.ROOT), rest = space < 0 ? "" : line.substring(space + 1).trim();
		switch (cmd) {
			case "help" -> print("ls  cat <file>  rm <file>  echo <words> [> file]\nopen <app>  apps  net  mail  whoami  date\nswitch [<name> on|off]  print <file>  ping\ncowsay <words>  neofetch  clear");
			case "switch" -> {
				// "switch" lists them; "switch <name> on" turns one. The server answers when it is done.
				List<Os.Dev> all = new ArrayList<>();
				for (Os.Dev d : os.gear) if (d.kind().equals("switch")) all.add(d);
				if (!os.online()) print("switch: offline. Join a router first.");
				else if (rest.isEmpty()) {
					os.send(Wire.GEAR);
					if (all.isEmpty()) print("no switch known around \"" + os.linkName + "\" (asked the router: type switch again)");
					for (Os.Dev d : all) print((d.on() ? "on   " : "off  ") + d.name() + "  at " + d.where());
				} else {
					String lower = rest.toLowerCase(Locale.ROOT);
					boolean on = lower.endsWith(" on"), offWord = lower.endsWith(" off");
					String name = on ? rest.substring(0, rest.length() - 3).trim() : offWord ? rest.substring(0, rest.length() - 4).trim() : rest;
					Os.Dev found = null;
					for (Os.Dev d : all) if (d.name().equalsIgnoreCase(name)) found = d;
					if (found == null) print("switch: no switch \"" + name + "\". Try: switch");
					else {
						boolean to = on || (!offWord && !found.on());
						os.send(Wire.SW, found.key(), to ? "1" : "0");
						print(found.name() + " -> " + (to ? "on" : "off"));
					}
				}
			}
			case "print" -> {
				Desk.File f = file(rest);
				if (f == null) print("print: no file \"" + rest + "\"");
				else {
					os.send(Wire.PRINT, f.name());
					print("sent " + f.name() + " to the printer");
				}
			}
			case "ping" -> {
				if (!os.online()) print("ping: offline");
				else {
					print(os.ping < 0 ? "asked \"" + os.linkName + "\": type ping again" : "\"" + os.linkName + "\" answered in " + os.ping + " ms");
					os.ping();
				}
			}
			case "ls" -> {
				if (os.files.isEmpty()) print("(the drive is empty)");
				for (Desk.File f : os.files.values()) {
					int side = Desk.pictureSize(f.body());
					print((side > 0 ? "pic  " : "note ") + f.name() + (side > 0 ? "  " + side + "x" + side : "  " + f.body().length() + " letters"));
				}
			}
			case "cat" -> {
				Desk.File f = file(rest);
				if (f == null) {
					print("cat: no file \"" + rest + "\"");
					return;
				}
				int side = Desk.pictureSize(f.body());
				if (side == 0) {
					print(f.body().isEmpty() ? "(empty)" : f.body());
					return;
				}
				// A picture, in letters: the darker the dot, the heavier the letter. Every second row, as letters are tall.
				String dots = f.body().substring(f.body().indexOf(':') + 1);
				for (int r = 0; r < side; r += 2) {
					StringBuilder b = new StringBuilder();
					for (int c = 0; c < side; c++) {
						int rgb = PaintApp.COLOURS[Character.digit(dots.charAt(r * side + c), 16)];
						int light = ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 10;
						b.append(SHADES.charAt(Math.min(SHADES.length() - 1, light * SHADES.length() / 256)));
					}
					print(b.toString());
				}
			}
			case "rm" -> {
				Desk.File f = file(rest);
				if (f == null) print("rm: no file \"" + rest + "\"");
				else {
					os.send(Wire.DELETE, f.name());
					print("removed " + f.name());
				}
			}
			case "echo" -> {
				int to = rest.lastIndexOf('>');
				if (to < 0) print(rest);
				else {
					String name = rest.substring(to + 1).trim();
					if (name.isEmpty()) print("echo: say which file after >");
					else {
						os.send(Wire.SAVE, Desk.NOTE, name, rest.substring(0, to).trim());
						print("wrote " + name);
					}
				}
			}
			case "open" -> {
				String id = rest.toLowerCase(Locale.ROOT);
				for (String app : os.apps()) if (Os.title(app).equalsIgnoreCase(rest)) id = app;
				if (id.equals("term") || os.open(id) == null) print("open: no app \"" + rest + "\". Try: apps");
			}
			case "apps" -> {
				StringBuilder b = new StringBuilder();
				for (String app : os.apps()) b.append(b.length() > 0 ? "  " : "").append(app);
				print(b.toString());
			}
			case "net" -> print(os.online() ? "on \"" + os.linkName + "\" (router of " + os.linkOwner + "), " + os.linkMembers.size() + " on it: " + String.join(", ", os.linkMembers) : "offline. Open the Network app to join a router.");
			case "mail" -> print(os.mails.size() + " letters, " + os.unread() + " unread");
			case "whoami" -> print(os.owner);
			case "date" -> print(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH).format(Instant.ofEpochMilli(os.now).atZone(ZoneId.systemDefault())));
			case "clear" -> lines.clear();
			case "cowsay" -> {
				String words = rest.isEmpty() ? "Moo." : rest.length() > 28 ? rest.substring(0, 28) : rest;
				String edge = "-".repeat(words.length() + 2);
				print(" " + edge + "\n< " + words + " >\n " + edge + "\n    \\  ^__^\n     \\ (oo)\\____\n       (__)\\    )\\\n          ||--w |\n          ||   ||");
			}
			case "neofetch" -> print(" _  _   " + os.owner + "@dyna\n| \\/ |  OS: DynaOS\n|_/\\_|  Apps: " + os.apps().size() + "\n  /\\    Files: " + os.files.size() + " of " + Wire.FILES + "\n /__\\   Net: "
					+ (os.online() ? os.linkName : "offline") + "\n        Cloud: " + os.cloud);
			default -> print(cmd + ": no such command. Try: help");
		}
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.fill(x, y, w, h + 1, 0xFF0B100C);
		List<String> rows = new ArrayList<>();
		for (String line : lines) rows.addAll(line.isEmpty() ? List.of("") : wrapRaw(u, line, w - 8));
		String prompt = os.owner + "@dyna:~$ " + in.text() + (u.front() && (os.now / 500) % 2 == 0 ? "_" : "");
		List<String> typing = wrapRaw(u, prompt, w - 8);
		int fit = Math.max(1, (h - 4) / Surface.LINE) - typing.size();
		back = Math.max(0, Math.min(back, rows.size() - fit));
		int from = Math.max(0, rows.size() - fit - back), ly = y + 3;
		for (int i = from; i < rows.size() - back && i - from < fit; i++, ly += Surface.LINE) u.text(rows.get(i), x + 4, ly, 0xFF7CE08A);
		for (String part : typing) {
			u.text(part, x + 4, ly, 0xFFE8F5EA);
			ly += Surface.LINE;
		}
		u.hot("f:in", x, y, w, h);
	}

	/** Cut where the line is full, not at spaces: spaces mean something in a picture of letters. */
	private static List<String> wrapRaw(Os.Ui u, String line, int wide) {
		List<String> out = new ArrayList<>();
		String left = line;
		while (u.s.textWidth(left) > wide && left.length() > 1) {
			int n = left.length() - 1;
			while (n > 1 && u.s.textWidth(left.substring(0, n)) > wide) n--;
			out.add(left.substring(0, n));
			left = left.substring(n);
		}
		out.add(left);
		return out;
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) {
			String typed = in.text();
			in.set("");
			back = 0;
			run(typed);
		} else if (k == Os.Key.UP) in.set(last);
		else if (k == Os.Key.BACKSPACE) in.back();
	}

	@Override
	void scroll(int lines) {
		back = Math.max(0, back + lines * 2);
	}

	@Override
	String state() {
		return lines.isEmpty() ? "" : lines.get(lines.size() - 1);
	}

	/** For the tests: all that stands on the screen. */
	String all() {
		return String.join("\n", lines);
	}
}

/** Creepers under the grass: open every square that hides none. */
final class SweeperApp extends App {
	private static final int COLS = 12, ROWS = 9, CREEPERS = 15, CELL = 13;
	private static final int[] NUMBER = {0, 0xFF2458D0, 0xFF2F8F47, 0xFFD9453C, 0xFF3C44AA, 0xFF835432, 0xFF169C9C, 0xFF1D1D21, 0xFF7F7F7F};
	private final boolean[] creeper = new boolean[COLS * ROWS], open = new boolean[COLS * ROWS], flag = new boolean[COLS * ROWS];
	private boolean placed, dead, won, flagging;
	private int opened;

	SweeperApp(Os os) {
		super(os, "sweeper", COLS * CELL + 8, ROWS * CELL + 24);
	}

	private void begin() {
		java.util.Arrays.fill(creeper, false);
		java.util.Arrays.fill(open, false);
		java.util.Arrays.fill(flag, false);
		placed = dead = won = false;
		opened = 0;
	}

	private int around(int c, int r) {
		int n = 0;
		for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
			int x = c + dx, y = r + dy;
			if (x >= 0 && y >= 0 && x < COLS && y < ROWS && creeper[y * COLS + x]) n++;
		}
		return n;
	}

	private void reveal(int c, int r) {
		if (c < 0 || r < 0 || c >= COLS || r >= ROWS || open[r * COLS + c] || flag[r * COLS + c]) return;
		open[r * COLS + c] = true;
		opened++;
		if (around(c, r) == 0) for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) reveal(c + dx, r + dy);
	}

	private void click(int c, int r) {
		if (dead || won || c < 0 || r < 0 || c >= COLS || r >= ROWS || open[r * COLS + c]) return;
		if (flagging) {
			flag[r * COLS + c] = !flag[r * COLS + c];
			return;
		}
		if (flag[r * COLS + c]) return;
		if (!placed) {
			// The first square and the ones around it never hide a creeper.
			Random random = new Random(os.now * 31 + c * 7 + r);
			for (int n = 0; n < CREEPERS;) {
				int x = random.nextInt(COLS), y = random.nextInt(ROWS);
				if (creeper[y * COLS + x] || (Math.abs(x - c) <= 1 && Math.abs(y - r) <= 1)) continue;
				creeper[y * COLS + x] = true;
				n++;
			}
			placed = true;
		}
		if (creeper[r * COLS + c]) {
			dead = true;
			return;
		}
		reveal(c, r);
		won = opened == COLS * ROWS - CREEPERS;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		int flags = 0;
		for (boolean f : flag) if (f) flags++;
		u.button("new", "New", x + 4, y + 3, 30);
		u.button("flag", flagging ? "Flags: on" : "Flags: off", x + 37, y + 3, 56, flagging);
		String status = dead ? "Boom!" : won ? "All clear!" : (CREEPERS - flags) + " creepers";
		u.text(status, x + w - 4 - u.s.textWidth(status), y + 6, dead ? 0xFFB02E26 : won ? 0xFF2F8F47 : Os.SOFT);
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				int cx = x + 4 + c * CELL, cy = y + 20 + r * CELL, i = r * COLS + c;
				if (open[i]) {
					u.box(cx, cy, CELL, CELL, 0xFFC9CCD8, 0xFFECEEF4);
					int n = around(c, r);
					if (n > 0) u.text("" + n, cx + 4, cy + 3, NUMBER[n]);
				} else if ((dead || won) && creeper[i]) {
					u.box(cx, cy, CELL, CELL, 0xFF2C6E2F, dead ? 0xFF5FCB4A : 0xFF9BE08A);
					u.fill(cx + 3, cy + 3, 2, 2, Os.INK);
					u.fill(cx + 8, cy + 3, 2, 2, Os.INK);
					u.fill(cx + 5, cy + 6, 3, 4, Os.INK);
				} else {
					u.box(cx, cy, CELL, CELL, 0xFF3F7D33, u.over(cx, cy, CELL, CELL) && !dead && !won ? 0xFF7BC86A : 0xFF63B052);
					if (flag[i]) {
						u.fill(cx + 4, cy + 3, 5, 4, 0xFFD9453C);
						u.fill(cx + 4, cy + 3, 1, 8, Os.INK);
					}
				}
				u.hot("s:" + i, cx, cy, CELL, CELL);
			}
		}
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("new")) begin();
		else if (what.equals("flag")) flagging = !flagging;
		else if (what.startsWith("s:")) {
			int i = Wire.number(what.substring(2), -1);
			if (i >= 0) click(i % COLS, i / COLS);
		}
	}

	@Override
	void typed(String t) {
		if (t.equalsIgnoreCase("f")) flagging = !flagging;
	}

	@Override
	String state() {
		int flags = 0;
		for (boolean f : flag) if (f) flags++;
		return "open=" + opened + " dead=" + dead + " won=" + won + " flags=" + flags + " flagging=" + flagging;
	}
}

/** Slide the tiles; two of a kind that meet become one of the next. */
final class SlideApp extends App {
	private static final int[] FACE = {0xFFDDE0EA, 0xFFF3E9D2, 0xFFF6DDA6, 0xFFF7B267, 0xFFF79D65, 0xFFF4845F, 0xFFF25C54, 0xFFEFCB4A, 0xFFE9C02E, 0xFF9AD65C, 0xFF52B788, 0xFF3A86C8, 0xFF7B5FD6};
	private final int[] tiles = new int[16];
	private Random random;
	private int score, best;
	private boolean over;

	SlideApp(Os os) {
		super(os, "slide", 124, 138);
	}

	private void begin() {
		random = new Random(os.now * 17 + 3);
		java.util.Arrays.fill(tiles, 0);
		score = 0;
		over = false;
		spawn();
		spawn();
	}

	private void spawn() {
		List<Integer> free = new ArrayList<>();
		for (int i = 0; i < 16; i++) if (tiles[i] == 0) free.add(i);
		if (!free.isEmpty()) tiles[free.get(random.nextInt(free.size()))] = random.nextInt(10) == 0 ? 2 : 1;
	}

	/** Slides every row towards dx, dy. True when anything moved. */
	private boolean move(int dx, int dy) {
		boolean moved = false;
		for (int line = 0; line < 4; line++) {
			int[] at = new int[4];
			for (int k = 0; k < 4; k++) {
				// The squares of this line, from the side the tiles slide to.
				int c = dx != 0 ? (dx > 0 ? 3 - k : k) : line, r = dy != 0 ? (dy > 0 ? 3 - k : k) : line;
				at[k] = r * 4 + c;
			}
			int[] row = new int[4];
			int n = 0;
			boolean joined = false;
			for (int k = 0; k < 4; k++) {
				int v = tiles[at[k]];
				if (v == 0) continue;
				if (n > 0 && row[n - 1] == v && !joined) {
					row[n - 1] = v + 1;
					score += 1 << (v + 1);
					joined = true;
				} else {
					row[n++] = v;
					joined = false;
				}
			}
			for (int k = 0; k < 4; k++) {
				if (tiles[at[k]] != row[k]) moved = true;
				tiles[at[k]] = row[k];
			}
		}
		return moved;
	}

	private boolean stuck() {
		for (int i = 0; i < 16; i++) {
			if (tiles[i] == 0) return false;
			if (i % 4 < 3 && tiles[i] == tiles[i + 1]) return false;
			if (i < 12 && tiles[i] == tiles[i + 4]) return false;
		}
		return true;
	}

	private void slide(int dx, int dy) {
		if (random == null) begin();
		if (over) return;
		if (move(dx, dy)) spawn();
		best = Math.max(best, score);
		over = stuck();
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (random == null) begin();
		u.text("Score " + score, x + 4, y + 5, Os.INK);
		u.button("new", "New", x + w - 34, y + 2, 30);
		u.box(x + 3, y + 18, 118, 118, 0xFF8A8D9A, 0xFFB9BCC8);
		for (int i = 0; i < 16; i++) {
			int cx = x + 6 + (i % 4) * 29, cy = y + 21 + (i / 4) * 29, v = tiles[i];
			u.fill(cx, cy, 26, 26, FACE[Math.min(v, FACE.length - 1)]);
			if (v == 0) continue;
			String t = "" + (1 << v);
			u.text(t, cx + (26 - u.s.textWidth(t)) / 2, cy + 9, v > 2 && v < 7 || v > 9 ? Os.WHITE : Os.INK);
		}
		if (over) {
			u.fill(x + 14, y + 66, 96, 22, 0xE01C1C24);
			String t = "No move left. Enter: again";
			t = u.fit(t, 90);
			u.text(t, x + 62 - u.s.textWidth(t) / 2, y + 73, Os.WHITE);
		}
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("new")) begin();
	}

	@Override
	void key(Os.Key k) {
		switch (k) {
			case LEFT -> slide(-1, 0);
			case RIGHT -> slide(1, 0);
			case UP -> slide(0, -1);
			case DOWN -> slide(0, 1);
			case ENTER -> {
				if (over) begin();
			}
			default -> {
			}
		}
	}

	@Override
	void typed(String t) {
		for (char c : t.toLowerCase(Locale.ROOT).toCharArray()) {
			switch (c) {
				case 'a' -> slide(-1, 0);
				case 'd' -> slide(1, 0);
				case 'w' -> slide(0, -1);
				case 's' -> slide(0, 1);
				default -> {
				}
			}
		}
	}

	@Override
	String state() {
		StringBuilder b = new StringBuilder("score=" + score + " over=" + over + " tiles=");
		for (int v : tiles) b.append(v == 0 ? "." : Integer.toString(v, 36));
		return b.toString();
	}
}

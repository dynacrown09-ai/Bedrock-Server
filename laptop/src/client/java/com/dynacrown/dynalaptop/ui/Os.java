package com.dynacrown.dynalaptop.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.dynacrown.dynalaptop.core.Arena;
import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Wire;

/**
 * DynaOS, what a laptop shows: a desktop with icons, windows that can be moved, a bar at the
 * bottom. It knows nothing of Minecraft: it draws on a {@link Surface}, is told of the mouse and
 * the keys, and talks to the server in lines of text ({@link Wire}). The server keeps the desk;
 * what is shown here is what the server last said.
 */
public final class Os {
	public enum Key {
		ENTER, TAB, BACKSPACE, ESCAPE, LEFT, RIGHT, UP, DOWN, DELETE
	}

	static final int[] ACCENT = {0xFFFFC83D, 0xFF4F8DF5, 0xFF43B866, 0xFFE8584F, 0xFFA466E0, 0xFF2DB5A8};
	static final int BAR = 16, TITLE = 13;
	static final int INK = 0xFF20222C, PAPER = 0xFFF2F3F7, SOFT = 0xFF6B6F80, RULE = 0xFFC9CCD8, WHITE = 0xFFFFFFFF;
	private static final Map<String, String> TITLES = Map.ofEntries(Map.entry("files", "Files"), Map.entry("notes", "Notes"), Map.entry("paint", "Paint"), Map.entry("mail", "DynaMail"),
			Map.entry("market", "Market"), Map.entry("settings", "Settings"), Map.entry("calc", "Calculator"), Map.entry("snake", "Snake"), Map.entry("browser", "Browser"),
			Map.entry("net", "Network"), Map.entry("trails", "Trails"), Map.entry("cloud", "Cloud"), Map.entry("chat", "Chat"), Map.entry("board", "Board"),
			Map.entry("term", "Terminal"), Map.entry("sweeper", "Sweeper"), Map.entry("slide", "Slide"));
	/** The colours of the four lights of Trails. */
	static final int[] SEAT = {0xFF4F8DF5, 0xFFE8584F, 0xFF43B866, 0xFFFFC83D};

	/** A network in reach of this laptop. */
	record Net(String key, String name, String owner, boolean locked, int count, boolean mine, int bars) {
	}

	private final Consumer<String> send;
	String owner = "";
	int wallpaper, accent;
	final Set<String> installed = new LinkedHashSet<>();
	final Map<String, Desk.File> files = new LinkedHashMap<>();
	final List<Desk.Mail> mails = new ArrayList<>();

	// What the server last said of the networks, and of the one this laptop is on ("" when on none).
	final List<Net> nets = new ArrayList<>();
	String linkKey = "", linkName = "", linkOwner = "";
	boolean linkMine, linkLocked;
	final List<String> linkMembers = new ArrayList<>();
	/** How often the list of networks has come, for the apps that wait for it. */
	int netsCame;
	// Trails, as the server plays it.
	String arenaState = Arena.LOBBY, arenaWinner = "";
	int arenaCount;
	final String[] seatName = {"", "", "", ""}, seatKind = {"-", "-", "-", "-"};
	final int[] seatScore = new int[4], seatX = new int[4], seatY = new int[4];
	final boolean[] seatAlive = new boolean[4];
	final char[] grid = new char[Arena.COLS * Arena.ROWS];
	/** The chat of the network: who, what. */
	final List<String[]> chat = new ArrayList<>();
	final char[] board = new char[Wire.BOARD_SIDE * Wire.BOARD_SIDE];
	/** Dyna Cloud: "none" (the server has no Pocket Phone), "new" (no account yet), "off", "on". */
	String cloud = "none";
	/** The page the browser asked for last, and how many pages have come. */
	String pageAddress = "", pageTitle = "", pageBody = "";
	int pagesCame;
	/** Programs of another mod that a page can show: DynaTok of the Pocket Phone, under "dynatok". */
	private final Map<String, Guest> guests = new LinkedHashMap<>();

	/** The windows, the one in front last; and in the order they were opened, for the bar. */
	private final List<Win> wins = new ArrayList<>(), opened = new ArrayList<>();
	private final List<Hot> hots = new ArrayList<>();
	private int ox, oy, w = 320, h = 200;
	int mx, my;
	long now;
	boolean down;
	private Win drag;
	private int dragX, dragY;
	private boolean menu, off;
	private String toast = "";
	private boolean toastGood;
	/** The toast is shown for a while from the first drawing after it came, by the clock the drawing is given. */
	private long toastUntil;
	private boolean toastNew;

	static final class Win {
		final App app;
		int x, y;
		/** Hidden in the bar; filling the screen. */
		boolean min, max;
		/** Where the inside of the app begins in the window: an app of a fixed size sits in the middle of a large window. */
		int cx, cy;

		Win(App app) {
			this.app = app;
		}
	}

	private record Hot(Win win, String id, int x, int y, int w, int h) {
		boolean has(int px, int py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	public Os(Consumer<String> send) {
		this.send = send;
		java.util.Arrays.fill(grid, '.');
		java.util.Arrays.fill(board, 'f');
	}

	/** Gives the laptop a program of another mod to show on a page; null takes it away. */
	public void guest(String name, Guest guest) {
		if (guest == null) guests.remove(name);
		else guests.put(name, guest);
	}

	Guest guest(String name) {
		return guests.get(name);
	}

	boolean online() {
		return !linkKey.isEmpty();
	}

	void send(String... parts) {
		send.accept(Wire.join(parts));
	}

	static String title(String app) {
		return TITLES.getOrDefault(app, app);
	}

	int accent() {
		return ACCENT[Math.floorMod(accent, ACCENT.length)];
	}

	/** Dark letters on a light colour, light ones on a dark. */
	static int inkOn(int argb) {
		int light = ((argb >> 16 & 255) * 3 + (argb >> 8 & 255) * 6 + (argb & 255)) / 10;
		return light > 140 ? INK : WHITE;
	}

	List<String> apps() {
		List<String> all = new ArrayList<>(Desk.BUILT_IN);
		for (String a : Desk.OPTIONAL) if (installed.contains(a)) all.add(a);
		return all;
	}

	int unread() {
		int n = 0;
		for (Desk.Mail m : mails) if (!m.read()) n++;
		return n;
	}

	// ------------------------------------------------------------------ what the server says

	public void receive(String text) {
		String[] p = Wire.split(text);
		switch (p[0]) {
			case Wire.NETS -> {
				nets.clear();
				for (int i = 1; i + 6 < p.length; i += 7) nets.add(new Net(p[i], p[i + 1], p[i + 2], "1".equals(p[i + 3]), Wire.number(p[i + 4], 0), "1".equals(p[i + 5]), Wire.number(p[i + 6], 1)));
				netsCame++;
			}
			case Wire.LINK -> {
				boolean was = online();
				linkKey = Wire.at(p, 1);
				linkName = Wire.at(p, 2);
				linkOwner = Wire.at(p, 3);
				linkMine = "1".equals(Wire.at(p, 4));
				linkLocked = "1".equals(Wire.at(p, 5));
				linkMembers.clear();
				for (String m : Wire.at(p, 6).split(",")) if (!m.isEmpty()) linkMembers.add(m);
				if (!online() || !was) {
					chat.clear();
					java.util.Arrays.fill(grid, '.');
					java.util.Arrays.fill(board, 'f');
					arenaState = Arena.LOBBY;
					for (int i = 0; i < 4; i++) {
						seatName[i] = "";
						seatKind[i] = "-";
						seatAlive[i] = false;
					}
				}
			}
			case Wire.GRID -> {
				String g = Wire.at(p, 1);
				if (g.length() == grid.length) g.getChars(0, grid.length, grid, 0);
			}
			case Wire.ARENA -> {
				if (p.length < 4 + 24) return;
				arenaState = p[1];
				arenaWinner = p[2];
				arenaCount = Wire.number(p[3], 0);
				for (int i = 0; i < 4; i++) {
					int at = 4 + i * 6;
					seatName[i] = p[at];
					seatKind[i] = p[at + 1];
					seatScore[i] = Wire.number(p[at + 2], 0);
					seatAlive[i] = "1".equals(p[at + 3]);
					seatX[i] = Math.max(0, Math.min(Arena.COLS - 1, Wire.number(p[at + 4], 0)));
					seatY[i] = Math.max(0, Math.min(Arena.ROWS - 1, Wire.number(p[at + 5], 0)));
					if (seatAlive[i] && !Arena.LOBBY.equals(arenaState)) grid[seatY[i] * Arena.COLS + seatX[i]] = (char) ('0' + i);
				}
			}
			case Wire.CHAT -> {
				chat.add(new String[] {Wire.at(p, 1), Wire.at(p, 2)});
				while (chat.size() > 60) chat.remove(0);
			}
			case Wire.BOARD -> {
				String b = Wire.at(p, 1);
				if (b.length() == board.length) b.getChars(0, board.length, board, 0);
			}
			case Wire.DOT -> {
				int x = Wire.number(Wire.at(p, 1), -1), y = Wire.number(Wire.at(p, 2), -1);
				String c = Wire.at(p, 3);
				if (x >= 0 && y >= 0 && x < Wire.BOARD_SIDE && y < Wire.BOARD_SIDE && c.length() == 1) board[y * Wire.BOARD_SIDE + x] = c.charAt(0);
			}
			case Wire.CLOUD -> cloud = Wire.at(p, 1);
			case Wire.PAGE -> {
				pageAddress = Wire.at(p, 1);
				pageTitle = Wire.at(p, 2);
				pageBody = Wire.at(p, 3);
				pagesCame++;
			}
			case Wire.OPEN -> {
				owner = Wire.at(p, 1);
				wallpaper = Wire.number(Wire.at(p, 2), 0);
				accent = Wire.number(Wire.at(p, 3), 0);
				apps(Wire.at(p, 4));
				files.clear();
				mails.clear();
			}
			case Wire.FILE -> {
				String name = Desk.cleanName(Wire.at(p, 2));
				if (name != null && Desk.fits(Wire.at(p, 1), Wire.at(p, 3))) files.put(Desk.key(name), new Desk.File(p[1], name, p[3]));
			}
			case Wire.GONE -> files.remove(Desk.key(Wire.at(p, 1)));
			case Wire.MAIL -> {
				Desk.Mail m = Desk.mail(p);
				if (m == null) return;
				for (int i = 0; i < mails.size(); i++) {
					if (mails.get(i).id() == m.id()) {
						mails.set(i, m);
						return;
					}
				}
				mails.add(m);
			}
			case Wire.UNMAIL -> {
				int id = Wire.number(Wire.at(p, 1), -1);
				mails.removeIf(m -> m.id() == id);
			}
			case Wire.APPS -> apps(Wire.at(p, 1));
			case Wire.LOOK -> {
				wallpaper = Wire.number(Wire.at(p, 1), wallpaper);
				accent = Wire.number(Wire.at(p, 2), accent);
			}
			case Wire.SAY -> {
				toastGood = "1".equals(Wire.at(p, 1));
				toast = Wire.at(p, 2);
				toastNew = true;
				for (Win win : new ArrayList<>(wins)) win.app.said(toastGood, toast);
			}
			default -> {
			}
		}
	}

	private void apps(String list) {
		installed.clear();
		for (String a : list.split(",")) if (Desk.OPTIONAL.contains(a)) installed.add(a);
		for (Win win : new ArrayList<>(wins)) if (!apps().contains(win.app.id)) close(win);
	}

	// ------------------------------------------------------------------ windows

	/** The window in front: the last one that is not hidden in the bar. */
	private Win top() {
		for (int i = wins.size() - 1; i >= 0; i--) if (!wins.get(i).min) return wins.get(i);
		return null;
	}

	private void focus(Win win) {
		if (wins.remove(win)) wins.add(win);
	}

	private void close(Win win) {
		if (wins.contains(win)) win.app.closed();
		wins.remove(win);
		opened.remove(win);
		if (drag == win) drag = null;
	}

	/** Opens an app, or brings its window to the front. */
	App open(String id) {
		for (Win win : wins) {
			if (win.app.id.equals(id)) {
				win.min = false;
				focus(win);
				return win.app;
			}
		}
		if (!apps().contains(id)) return null;
		App app = App.make(this, id);
		Win win = new Win(app);
		int n = opened.size();
		win.x = Math.max(0, (w - app.w - 2) / 2 + (n % 4) * 10 - 10);
		win.y = Math.max(0, (h - BAR - app.h - TITLE - 2) / 2 + (n % 4) * 6 - 6);
		wins.add(win);
		opened.add(win);
		return app;
	}

	/** Opens a file in the app that is for it. */
	void openFile(Desk.File f) {
		App app = open(Desk.PICTURE.equals(f.kind()) ? "paint" : "notes");
		if (app != null) app.load(f);
	}

	// ------------------------------------------------------------------ drawing

	/** What an app draws with: the surface, and a list of the places that can be clicked. */
	final class Ui {
		final Surface s;
		private final Win win;

		Ui(Surface s, Win win) {
			this.s = s;
			this.win = win;
		}

		void fill(int x, int y, int w, int h, int argb) {
			s.fill(x, y, w, h, argb);
		}

		void text(String t, int x, int y, int argb) {
			s.text(t, x, y, argb);
		}

		void box(int x, int y, int w, int h, int edge, int inside) {
			s.fill(x, y, w, h, edge);
			s.fill(x + 1, y + 1, w - 2, h - 2, inside);
		}

		void hot(String id, int x, int y, int w, int h) {
			hots.add(new Hot(win, id, x, y, w, h));
		}

		/** Whether this is the window in front: the one the keys go to. */
		boolean front() {
			return win != null && win == top();
		}

		boolean over(int x, int y, int w, int h) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}

		void icon(String name, int x, int y, int scale) {
			Icons.draw(s, name, x, y, scale);
		}

		/** The text, cut so that it is no wider than that. */
		String fit(String t, int wide) {
			if (s.textWidth(t) <= wide) return t;
			String cut = t;
			while (!cut.isEmpty() && s.textWidth(cut + "..") > wide) cut = cut.substring(0, cut.length() - 1);
			return cut + "..";
		}

		/** The text in lines no wider than that: broken at spaces where it can be. */
		List<String> wrap(String t, int wide) {
			List<String> out = new ArrayList<>();
			for (String para : t.split("\n", -1)) {
				String line = "";
				for (String word : para.split(" ", -1)) {
					String next = line.isEmpty() ? word : line + " " + word;
					if (s.textWidth(next) <= wide) {
						line = next;
						continue;
					}
					if (!line.isEmpty()) out.add(line);
					line = word;
					while (s.textWidth(line) > wide && line.length() > 1) {
						int n = line.length() - 1;
						while (n > 1 && s.textWidth(line.substring(0, n)) > wide) n--;
						out.add(line.substring(0, n));
						line = line.substring(n);
					}
				}
				out.add(line);
			}
			return out;
		}

		void button(String id, String label, int x, int y, int wide) {
			button(id, label, x, y, wide, false);
		}

		/** A button 13 high; a strong one has the desk's colour. */
		void button(String id, String label, int x, int y, int wide, boolean strong) {
			boolean over = over(x, y, wide, 13);
			int face = strong ? accent() : over ? 0xFFFFFFFF : 0xFFE1E3EC;
			box(x, y, wide, 13, strong && over ? INK : 0xFF8A8D9A, face);
			String t = fit(label, wide - 4);
			s.text(t, x + (wide - s.textWidth(t)) / 2, y + 3, strong ? inkOn(face) : INK);
			hot(id, x, y, wide, 13);
		}

		/** A box to type in. A click on it makes it the one the keys go to. */
		void field(String id, Field f, int x, int y, int wide, int high) {
			boolean on = win != null && win.app.focus == f && win == top();
			box(x, y, wide, high, on ? accent() : 0xFF8A8D9A, WHITE);
			String caret = on && (now / 500) % 2 == 0 ? "_" : "";
			if (!f.multi) {
				String t = f.secret ? "*".repeat(f.text().length()) : f.text();
				while (!t.isEmpty() && s.textWidth(t + "_") > wide - 6) t = t.substring(1);
				s.text(t + caret, x + 3, y + (high - 8) / 2, INK);
			} else {
				List<String> lines = wrap(f.text(), wide - 8);
				int fitLines = Math.max(1, (high - 4) / Surface.LINE), from = Math.max(0, lines.size() - fitLines);
				for (int i = from; i < lines.size(); i++) s.text(lines.get(i) + (i == lines.size() - 1 ? caret : ""), x + 3, y + 3 + (i - from) * Surface.LINE, INK);
			}
			hot(id, x, y, wide, high);
		}
	}

	private int contentX(Win win) {
		return ox + (win.max ? 0 : win.x) + 1 + win.cx;
	}

	private int contentY(Win win) {
		return oy + (win.max ? 0 : win.y) + TITLE + 1 + win.cy;
	}

	public void render(Surface s, int sw, int sh, int mouseX, int mouseY, long time) {
		mx = mouseX;
		my = mouseY;
		now = time;
		w = Math.max(280, Math.min(420, sw - 20));
		h = Math.max(180, Math.min(236, sh - 20));
		ox = (sw - w) / 2;
		oy = (sh - h) / 2;
		hots.clear();
		s.fill(0, 0, sw, sh, 0xB0000000);
		// The lid around the screen.
		s.fill(ox - 7, oy - 7, w + 14, h + 14, 0xFF0E0F14);
		s.fill(ox - 6, oy - 6, w + 12, h + 12, 0xFF2A2C38);
		s.fill(ox - 1, oy - 1, w + 2, h + 2, 0xFF08080C);
		Wallpaper.draw(s, ox, oy, w, h - BAR, wallpaper, accent());
		Ui desk = new Ui(s, null);
		desktop(desk);
		if (drag != null) {
			drag.x = mx - dragX - ox;
			drag.y = my - dragY - oy;
		}
		for (Win win : new ArrayList<>(wins)) if (!win.min) window(s, win);
		bar(desk);
		if (menu) menu(desk);
		if (toastNew) {
			toastNew = false;
			toastUntil = now + 3500;
		}
		if (now < toastUntil && !toast.isEmpty()) {
			String t = desk.fit(toast, w - 24);
			int tw = s.textWidth(t) + 10;
			s.fill(ox + w - tw - 4, oy + h - BAR - 17, tw, 13, toastGood ? 0xF01F6B3A : 0xF09A2B2B);
			s.text(t, ox + w - tw + 1, oy + h - BAR - 14, WHITE);
		}
	}

	private void desktop(Ui u) {
		List<String> apps = apps();
		int rows = Math.max(1, (h - BAR - 8) / 38);
		for (int i = 0; i < apps.size(); i++) {
			int cx = ox + 6 + (i / rows) * 46, cy = oy + 6 + (i % rows) * 38;
			if (u.over(cx, cy, 46, 36)) u.fill(cx, cy, 46, 36, 0x30FFFFFF);
			u.icon(apps.get(i), cx + 11, cy + 1, 2);
			String name = u.fit(title(apps.get(i)), 46);
			int tx = cx + (46 - u.s.textWidth(name)) / 2;
			u.text(name, tx + 1, cy + 28, 0xC0000000);
			u.text(name, tx, cy + 27, WHITE);
			u.hot("app:" + apps.get(i), cx, cy, 46, 36);
		}
	}

	private void window(Surface s, Win win) {
		App app = win.app;
		// The room inside: the app's own size, or all of the screen above the bar.
		int aw = win.max ? w - 2 : app.w0, ah = win.max ? h - BAR - TITLE - 2 : app.h0;
		app.w = app.stretch ? aw : app.w0;
		app.h = app.stretch ? ah : app.h0;
		win.cx = Math.max(0, (aw - app.w) / 2);
		win.cy = Math.max(0, (ah - app.h) / 2);
		win.x = Math.max(0, Math.min(w - app.w0 - 2, win.x));
		win.y = Math.max(0, Math.min(h - BAR - app.h0 - TITLE - 2, win.y));
		int x = ox + (win.max ? 0 : win.x), y = oy + (win.max ? 0 : win.y), ww = aw + 2, wh = ah + TITLE + 2;
		boolean front = win == top();
		Ui u = new Ui(s, win);
		u.hot("win", x, y, ww, wh);
		if (!win.max) s.fill(x + 2, y + 2, ww, wh, 0x50000000);
		s.fill(x, y, ww, wh, 0xFF15161C);
		int barColour = front ? accent() : 0xFF8A8D9A, ink = inkOn(barColour);
		s.fill(x + 1, y + 1, ww - 2, TITLE - 1, barColour);
		u.icon(app.id, x + 1, y + 1, 1);
		s.text(u.fit(app.heading(), ww - 58), x + 16, y + 3, ink);
		u.hot("title", x, y, ww, TITLE);
		// Three buttons, as on a window anywhere: into the bar, over the whole screen, shut.
		int bx = x + ww - 37, by = y + 1;
		if (u.over(bx, by, 12, 12)) s.fill(bx, by, 12, TITLE - 1, 0x40FFFFFF);
		s.fill(bx + 3, by + 6, 6, 1, ink);
		u.hot("min", bx, by, 12, 12);
		bx += 12;
		if (u.over(bx, by, 12, 12)) s.fill(bx, by, 12, TITLE - 1, 0x40FFFFFF);
		if (win.max) {
			// Two sheets, one behind the other: the window goes back to its size.
			frame(s, bx + 3, by + 4, 5, 5, ink);
			s.fill(bx + 5, by + 2, 5, 1, ink);
			s.fill(bx + 9, by + 2, 1, 5, ink);
		} else {
			frame(s, bx + 3, by + 3, 6, 6, ink);
		}
		u.hot("max", bx, by, 12, 12);
		bx += 12;
		boolean overX = u.over(bx, by, 12, 12);
		if (overX) s.fill(bx, by, 12, TITLE - 1, 0xFFD9453C);
		for (int i = 0; i < 6; i++) {
			s.fill(bx + 3 + i, by + 3 + i, 1, 1, overX ? WHITE : ink);
			if (i != 5 - i) s.fill(bx + 8 - i, by + 3 + i, 1, 1, overX ? WHITE : ink);
		}
		u.hot("x", bx, by, 12, 12);
		s.fill(x + 1, y + TITLE, aw, ah + 1, PAPER);
		app.draw(u, contentX(win), contentY(win));
	}

	private static void frame(Surface s, int x, int y, int w, int h, int argb) {
		s.fill(x, y, w, 1, argb);
		s.fill(x, y + h - 1, w, 1, argb);
		s.fill(x, y + 1, 1, h - 2, argb);
		s.fill(x + w - 1, y + 1, 1, h - 2, argb);
	}

	private void bar(Ui u) {
		int y = oy + h - BAR;
		u.fill(ox, y, w, BAR, 0xFF14151C);
		u.fill(ox, y, w, 1, 0xFF34364A);
		if (menu || u.over(ox, y, 18, BAR)) u.fill(ox, y + 1, 18, BAR - 1, 0xFF34364A);
		u.icon("crown", ox + 3, y + 2, 1);
		u.hot("menu", ox, y, 18, BAR);
		int x = ox + 22, each = Math.max(18, Math.min(62, (w - 22 - 64) / Math.max(1, opened.size())));
		for (Win win : opened) {
			boolean front = win == top();
			u.fill(x, y + 2, each - 2, BAR - 3, front ? 0xFF3A3D52 : u.over(x, y, each - 2, BAR) ? 0xFF2A2C3A : 0xFF1E2029);
			u.fill(x + (win.min ? 4 : 0), y + BAR - 2, each - 2 - (win.min ? 8 : 0), 1, front ? accent() : 0xFF5A5D70);
			u.icon(win.app.id, x + 1, y + 2, 1);
			if (each > 30) u.text(u.fit(title(win.app.id), each - 18), x + 15, y + 5, WHITE);
			u.hot("task:" + win.app.id, x, y, each - 2, BAR);
			x += each;
		}
		ZonedDateTime t = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
		String clock = String.format("%02d:%02d", t.getHour(), t.getMinute());
		int cw = u.s.textWidth(clock);
		u.text(clock, ox + w - cw - 4, y + 5, WHITE);
		// The network: three bars when the laptop is on one, a grey stroke when not. A click opens the Network app.
		int nx = ox + w - cw - 20;
		for (int i = 0; i < 3; i++) u.fill(nx + i * 4, y + 10 - i * 3, 3, 2 + i * 3, online() ? accent() : 0xFF4A4D5C);
		u.hot("app:net", nx - 2, y, 16, BAR);
		int n = unread();
		if (n > 0) {
			String count = "" + n;
			int bx = ox + w - cw - 42 - u.s.textWidth(count);
			u.icon("mail", bx, y + 2, 1);
			u.text(count, bx + 14, y + 5, accent());
			u.hot("app:mail", bx, y, 16 + u.s.textWidth(count), BAR);
		}
	}

	private void menu(Ui u) {
		List<String> apps = apps();
		// As many columns as the apps need: the menu is never higher than the screen.
		int items = apps.size() + 1, perCol = Math.max(3, (h - BAR - 20) / 14), cols = (items + perCol - 1) / perCol, rows = Math.min(items, perCol);
		int cw = 92, mw = cols * cw + 2, mh = rows * 14 + 16, x = ox, y = oy + h - BAR - mh;
		u.fill(x, y, mw, mh, 0xFF1C1D26);
		u.fill(x, y, mw, 1, accent());
		u.hot("menupane", x, y, mw, mh);
		u.text(u.fit(owner.isEmpty() ? "DynaOS" : owner, mw - 8), x + 4, y + 4, accent());
		u.fill(x + 3, y + 14, mw - 6, 1, 0xFF34364A);
		for (int i = 0; i < items; i++) {
			int rx = x + 1 + (i / perCol) * cw, ry = y + 16 + (i % perCol) * 14;
			String id = i < apps.size() ? apps.get(i) : "power";
			if (u.over(rx, ry, cw, 14)) u.fill(rx, ry, cw, 14, 0xFF34364A);
			u.icon(id, rx + 2, ry + 1, 1);
			u.text(u.fit(i < apps.size() ? title(id) : "Shut down", cw - 20), rx + 18, ry + 3, WHITE);
			u.hot(i < apps.size() ? "app:" + id : "power", rx, ry, cw, 14);
		}
	}

	// ------------------------------------------------------------------ the mouse and the keys

	private Hot hit(int x, int y) {
		for (int i = hots.size() - 1; i >= 0; i--) if (hots.get(i).has(x, y)) return hots.get(i);
		return null;
	}

	public void mouseDown(int x, int y) {
		mx = x;
		my = y;
		down = true;
		Hot hot = hit(x, y);
		boolean was = menu;
		menu = false;
		if (hot == null) return;
		if (hot.win != null) {
			Win win = hot.win;
			if (!wins.contains(win)) return;
			focus(win);
			switch (hot.id) {
				case "x" -> close(win);
				case "min" -> win.min = true;
				case "max" -> win.max = !win.max;
				case "title" -> {
					if (win.max) return;
					drag = win;
					dragX = x - ox - win.x;
					dragY = y - oy - win.y;
				}
				case "win" -> {
				}
				default -> {
					if (win.app.fields.containsKey(hot.id)) win.app.focus = win.app.fields.get(hot.id);
					else win.app.act(hot.id, x - contentX(win), y - contentY(win));
				}
			}
			return;
		}
		if (hot.id.equals("menu")) menu = !was;
		else if (hot.id.equals("menupane")) menu = true;
		else if (hot.id.equals("power")) {
			send(Wire.LID);
			off = true;
		} else if (hot.id.startsWith("app:")) open(hot.id.substring(4));
		else if (hot.id.startsWith("task:")) {
			// A click on the bar brings a window to the front; a click on the one in front hides it.
			Win t = top();
			if (t != null && t.app.id.equals(hot.id.substring(5))) t.min = true;
			else open(hot.id.substring(5));
		}
	}

	public void mouseUp() {
		down = false;
		drag = null;
		Win t = top();
		if (t != null) t.app.released(mx - contentX(t), my - contentY(t));
	}

	public void scroll(int x, int y, int lines) {
		Hot hot = hit(x, y);
		if (hot != null && hot.win != null && lines != 0) hot.win.app.scroll(lines);
	}

	/** Whether the window of that app is hidden in the bar; fills the screen. */
	public boolean minimised(String app) {
		for (Win win : wins) if (win.app.id.equals(app)) return win.min;
		return false;
	}

	public boolean maximised(String app) {
		for (Win win : wins) if (win.app.id.equals(app)) return win.max;
		return false;
	}

	/** The network this laptop is on, "" when on none. */
	public String network() {
		return linkName;
	}

	public String cloud() {
		return cloud;
	}

	public void key(Key k) {
		if (k == Key.ESCAPE) {
			if (menu) menu = false;
			else if (top() != null) close(top());
			else {
				send(Wire.CLOSE);
				off = true;
			}
			return;
		}
		Win t = top();
		if (t != null) t.app.key(k);
	}

	public void typed(String text) {
		Win t = top();
		if (t == null || text == null) return;
		StringBuilder clean = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\n' || (c >= ' ' && c != 127)) clean.append(c);
		}
		if (clean.length() > 0) t.app.typed(clean.toString());
	}

	/** The screen is going: every app is told, so that what it showed of another mod stops. */
	public void shut() {
		for (Win win : new ArrayList<>(wins)) close(win);
	}

	/** True once the player has left the laptop: the screen goes. */
	public boolean off() {
		return off;
	}

	// ------------------------------------------------------------------ for the tests

	/** The apps that have a window, the one in front last. */
	public List<String> windows() {
		List<String> out = new ArrayList<>();
		for (Win win : wins) out.add(win.app.id);
		return out;
	}

	/** The middle of the thing of that name as it was last drawn (the one most in front), or null. */
	public int[] place(String id) {
		for (int i = hots.size() - 1; i >= 0; i--) {
			Hot hot = hots.get(i);
			if (hot.id.equals(id)) return new int[] {hot.x + hot.w / 2, hot.y + hot.h / 2};
		}
		return null;
	}

	public String toast() {
		return toast;
	}

	public boolean menuOpen() {
		return menu;
	}

	public String owner() {
		return owner;
	}

	public int wallpaper() {
		return wallpaper;
	}

	public int accentIndex() {
		return accent;
	}

	public Map<String, Desk.File> files() {
		return files;
	}

	public List<Desk.Mail> mails() {
		return mails;
	}

	/** What the app in front says about itself, for the tests ("" when it says nothing). */
	public String state() {
		Win t = top();
		return t == null ? "" : t.app.state();
	}

	/** Where the window of that app is on the screen: left, top; or null. */
	public int[] windowAt(String app) {
		for (Win win : wins) if (win.app.id.equals(app)) return new int[] {ox + (win.max ? 0 : win.x), oy + (win.max ? 0 : win.y)};
		return null;
	}
}

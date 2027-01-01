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
	private static final Map<String, String> TITLES = Map.of("files", "Files", "notes", "Notes", "paint", "Paint", "mail", "DynaMail", "market", "Market", "settings", "Settings", "calc", "Calculator", "snake", "Snake");

	private final Consumer<String> send;
	String owner = "";
	int wallpaper, accent;
	final Set<String> installed = new LinkedHashSet<>();
	final Map<String, Desk.File> files = new LinkedHashMap<>();
	final List<Desk.Mail> mails = new ArrayList<>();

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

	private Win top() {
		return wins.isEmpty() ? null : wins.get(wins.size() - 1);
	}

	private void focus(Win win) {
		if (wins.remove(win)) wins.add(win);
	}

	private void close(Win win) {
		wins.remove(win);
		opened.remove(win);
		if (drag == win) drag = null;
	}

	/** Opens an app, or brings its window to the front. */
	App open(String id) {
		for (Win win : wins) {
			if (win.app.id.equals(id)) {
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
				String t = f.text();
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
		return ox + win.x + 1;
	}

	private int contentY(Win win) {
		return oy + win.y + TITLE + 1;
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
		for (Win win : new ArrayList<>(wins)) window(s, win);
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
		win.x = Math.max(0, Math.min(w - app.w - 2, win.x));
		win.y = Math.max(0, Math.min(h - BAR - app.h - TITLE - 2, win.y));
		int x = ox + win.x, y = oy + win.y, ww = app.w + 2, wh = app.h + TITLE + 2;
		boolean front = win == top();
		Ui u = new Ui(s, win);
		u.hot("win", x, y, ww, wh);
		s.fill(x + 2, y + 2, ww, wh, 0x50000000);
		s.fill(x, y, ww, wh, 0xFF15161C);
		int barColour = front ? accent() : 0xFF8A8D9A;
		s.fill(x + 1, y + 1, ww - 2, TITLE - 1, barColour);
		u.icon(app.id, x + 1, y + 1, 1);
		s.text(u.fit(app.heading(), ww - 32), x + 16, y + 3, inkOn(barColour));
		u.hot("title", x, y, ww, TITLE);
		boolean overX = u.over(x + ww - 13, y + 1, 12, 12);
		s.fill(x + ww - 13, y + 1, 12, TITLE - 1, overX ? 0xFFFF6A5E : 0xFFD9453C);
		s.text("x", x + ww - 10, y + 2, WHITE);
		u.hot("x", x + ww - 13, y + 1, 12, 12);
		s.fill(x + 1, y + TITLE, app.w, app.h + 1, PAPER);
		app.draw(u, contentX(win), contentY(win));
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
			if (front) u.fill(x, y + BAR - 2, each - 2, 1, accent());
			u.icon(win.app.id, x + 1, y + 2, 1);
			if (each > 30) u.text(u.fit(title(win.app.id), each - 18), x + 15, y + 5, WHITE);
			u.hot("task:" + win.app.id, x, y, each - 2, BAR);
			x += each;
		}
		ZonedDateTime t = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
		String clock = String.format("%02d:%02d", t.getHour(), t.getMinute());
		int cw = u.s.textWidth(clock);
		u.text(clock, ox + w - cw - 4, y + 5, WHITE);
		int n = unread();
		if (n > 0) {
			String count = "" + n;
			int bx = ox + w - cw - 24 - u.s.textWidth(count);
			u.icon("mail", bx, y + 2, 1);
			u.text(count, bx + 14, y + 5, accent());
			u.hot("app:mail", bx, y, 16 + u.s.textWidth(count), BAR);
		}
	}

	private void menu(Ui u) {
		List<String> apps = apps();
		int rows = apps.size() + 1, mw = 108, mh = rows * 14 + 16, x = ox, y = oy + h - BAR - mh;
		u.fill(x, y, mw, mh, 0xFF1C1D26);
		u.fill(x, y, mw, 1, accent());
		u.hot("menupane", x, y, mw, mh);
		u.text(u.fit(owner.isEmpty() ? "DynaOS" : owner, mw - 8), x + 4, y + 4, accent());
		u.fill(x + 3, y + 14, mw - 6, 1, 0xFF34364A);
		for (int i = 0; i < rows; i++) {
			int ry = y + 16 + i * 14;
			String id = i < apps.size() ? apps.get(i) : "power";
			if (u.over(x, ry, mw, 14)) u.fill(x + 1, ry, mw - 2, 14, 0xFF34364A);
			u.icon(id, x + 3, ry + 1, 1);
			u.text(i < apps.size() ? title(id) : "Shut down", x + 19, ry + 3, WHITE);
			u.hot(i < apps.size() ? "app:" + id : "power", x, ry, mw, 14);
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
				case "title" -> {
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
		else if (hot.id.startsWith("task:")) open(hot.id.substring(5));
	}

	public void mouseUp() {
		down = false;
		drag = null;
	}

	public void scroll(int x, int y, int lines) {
		Hot hot = hit(x, y);
		if (hot != null && hot.win != null && lines != 0) hot.win.app.scroll(lines);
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
		for (Win win : wins) if (win.app.id.equals(app)) return new int[] {ox + win.x, oy + win.y};
		return null;
	}
}

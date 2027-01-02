package com.dynacrown.dynalaptop.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.dynalaptop.core.Desk;

/** A box to type in. The keys add to its end and take from its end. */
final class Field {
	private final StringBuilder b = new StringBuilder();
	final int max;
	final boolean multi;
	/** Shown as stars: a password. */
	boolean secret;

	Field(int max, boolean multi) {
		this.max = max;
		this.multi = multi;
	}

	String text() {
		return b.toString();
	}

	void set(String t) {
		b.setLength(0);
		type(t == null ? "" : t);
	}

	void type(String t) {
		for (int i = 0; i < t.length() && b.length() < max; i++) {
			char c = t.charAt(i);
			if (c == '\n' && !multi) continue;
			b.append(c);
		}
	}

	void back() {
		if (b.length() == 0) return;
		int cut = b.length() > 1 && Character.isLowSurrogate(b.charAt(b.length() - 1)) && Character.isHighSurrogate(b.charAt(b.length() - 2)) ? 2 : 1;
		b.setLength(b.length() - cut);
	}
}

/** One program of the laptop, in a window of a size of its own. */
abstract class App {
	final Os os;
	final String id;
	/** The size of the inside of its window now, and the size it has when the window does not fill the screen. */
	int w, h;
	final int w0, h0;
	/** Whether the app uses all the room of a window that fills the screen; one that does not sits in its middle. */
	boolean stretch;
	final Map<String, Field> fields = new LinkedHashMap<>();
	Field focus;

	App(Os os, String id, int w, int h) {
		this.os = os;
		this.id = id;
		this.w = w0 = w;
		this.h = h0 = h;
	}

	static App make(Os os, String id) {
		return switch (id) {
			case "files" -> new FilesApp(os);
			case "notes" -> new NotesApp(os);
			case "paint" -> new PaintApp(os);
			case "mail" -> new MailApp(os);
			case "market" -> new MarketApp(os);
			case "calc" -> new CalcApp(os);
			case "snake" -> new SnakeApp(os);
			case "browser" -> new BrowserApp(os);
			case "net" -> new NetApp(os);
			case "trails" -> new TrailsApp(os);
			case "cloud" -> new CloudApp(os);
			case "chat" -> new ChatApp(os);
			case "board" -> new BoardApp(os);
			case "term" -> new TermApp(os);
			case "sweeper" -> new SweeperApp(os);
			case "slide" -> new SlideApp(os);
			case "tasks" -> new TaskApp(os);
			case "home" -> new HomeApp(os);
			case "dynafy" -> new DynafyApp(os);
			case "craft" -> new CraftApp(os);
			case "stock" -> new StockApp(os);
			case "radar" -> new RadarApp(os);
			case "bank" -> new BankApp(os);
			case "news" -> new NewsApp(os);
			case "skin" -> new SkinApp(os);
			default -> new SettingsApp(os);
		};
	}

	Field field(String name, int max, boolean multi) {
		Field f = new Field(max, multi);
		fields.put(name, f);
		if (focus == null) focus = f;
		return f;
	}

	String heading() {
		return Os.title(id);
	}

	/** Draws the inside of the window, whose top left corner is at x, y. */
	abstract void draw(Os.Ui u, int x, int y);

	/** A click on the thing of that name; px, py count from the window's inside corner. */
	void act(String what, int px, int py) {
	}

	void key(Os.Key k) {
		if (focus == null) return;
		if (k == Os.Key.BACKSPACE) focus.back();
		else if (k == Os.Key.ENTER && focus.multi) focus.type("\n");
		else if (k == Os.Key.TAB) {
			List<Field> all = new ArrayList<>(fields.values());
			focus = all.get((all.indexOf(focus) + 1) % all.size());
		}
	}

	void typed(String t) {
		if (focus != null) focus.type(t);
	}

	void scroll(int lines) {
	}

	/** A key was let go: UP, DOWN, LEFT, RIGHT, or the letter or space it types. */
	void let(String key) {
	}

	/** The window was closed, or the laptop left. */
	void closed() {
	}

	/** The mouse button went up; px, py count from the window's inside corner. */
	void released(int px, int py) {
	}

	/** The server said something: a thing done, or why not. */
	void said(boolean good, String text) {
	}

	void load(Desk.File f) {
	}

	String state() {
		return "";
	}
}

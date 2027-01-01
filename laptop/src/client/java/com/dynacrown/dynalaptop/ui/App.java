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
	final int w, h;
	final Map<String, Field> fields = new LinkedHashMap<>();
	Field focus;

	App(Os os, String id, int w, int h) {
		this.os = os;
		this.id = id;
		this.w = w;
		this.h = h;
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

	/** The server said something: a thing done, or why not. */
	void said(boolean good, String text) {
	}

	void load(Desk.File f) {
	}

	String state() {
		return "";
	}
}

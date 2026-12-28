package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Editor for one note. Saves when closed; a note left empty is removed. */
public final class NoteApp extends App {
	private static final int MAX = 2000;
	private final Store.Note note;
	private final TextField text = new TextField(MAX, true);
	private final Scroller scroll = new Scroller();
	private boolean deleted;
	private boolean confirm;
	private int lastCursorY = -1;
	private int areaY;

	public NoteApp(Store.Note note) {
		this.note = note;
		text.set(note.text);
		text.placeholder = "Write something...";
	}

	@Override
	public String title() {
		return confirm ? "Delete note?" : "Note";
	}

	@Override
	public String usageName() {
		return "Notes";
	}

	@Override
	public String action() {
		return confirm ? "check" : "trash";
	}

	@Override
	public void onAction() {
		if (!confirm) {
			confirm = true;
			return;
		}
		deleted = true;
		phone.pop();
	}

	@Override
	public boolean back() {
		if (confirm) {
			confirm = false;
			return true;
		}
		return false;
	}

	@Override
	public void opened() {
		phone.focus(text);
	}

	@Override
	public void closed() {
		String s = text.text();
		if (deleted || s.isBlank()) {
			phone.store.notes.remove(note);
		} else if (!s.equals(note.text)) {
			note.text = s;
			note.time = phone.host.nowMillis();
			// Most recently edited first.
			phone.store.notes.remove(note);
			phone.store.notes.add(0, note);
		}
		phone.save();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top - 11;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		areaY = top + 5 - scroll.off;
		int used = text.renderArea(g, 7, areaY, Phone.W - 16, phone.focused(text), phone.ticks, Theme.TEXT);
		unclip(g);
		scroll.content(used + 12);
		// Keep the cursor line in view when it moves.
		int cy = text.cursorY();
		if (cy != lastCursorY) {
			lastCursorY = cy;
			if (cy - scroll.off < 0) scroll.off = cy;
			if (cy + TextField.LINE_H + 8 - scroll.off > h) scroll.off = cy + TextField.LINE_H + 8 - h;
		}
		scroll.bar(g, Phone.W);
		hit(0, top, Phone.W, h, () -> phone.focus(text));
		g.fill(0, Phone.BOTTOM - 11, Phone.W, 1, Theme.LINE);
		Draw.textR(g, text.text().length() + "/" + MAX, Phone.W - 6, Phone.BOTTOM - 8, Theme.DIM);
	}

	@Override
	public boolean key(Key k) {
		return false;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}

package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

public final class NotesApp extends App {
	private static final int ROW = 30;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Notes";
	}

	@Override
	public String action() {
		return "plus";
	}

	@Override
	public void onAction() {
		if (phone.store.notes.size() >= Store.MAX_NOTES) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Note list is full");
			return;
		}
		Store.Note n = new Store.Note();
		n.time = phone.host.nowMillis();
		phone.store.notes.add(0, n);
		phone.launch(new NoteApp(n));
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<Store.Note> notes = phone.store.notes;
		if (notes.isEmpty()) {
			empty(g, "notes", "No notes", "Tap + to write one. Notes are saved on this computer.");
			return;
		}
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		scroll.content(notes.size() * ROW + 6);
		clip(g, 0, top, Phone.W, h);
		long now = phone.host.nowMillis();
		int y = top + 4 - scroll.off;
		for (Store.Note n : notes) {
			if (y + ROW > top && y < top + h) {
				boolean hot = over(mx, my, 5, y, Phone.W - 10, ROW - 3);
				Draw.round(g, 5, y, Phone.W - 10, ROW - 3, 5, hot ? Theme.CARD_HI : Theme.CARD);
				g.fill(5, y + 4, 2, ROW - 11, Theme.YELLOW);
				String[] lines = n.text.strip().split("\n", 2);
				String first = lines[0].isBlank() ? "Empty note" : lines[0];
				String rest = lines.length > 1 ? lines[1].replace('\n', ' ').strip() : "";
				g.text(Draw.fit(g, first, Phone.W - 26), 12, y + 5, Theme.TEXT);
				String when = Ui.ago(now, n.time);
				g.text(when, 12, y + 16, Theme.DIM);
				g.text(Draw.fit(g, rest, Phone.W - 30 - g.textWidth(when)), 12 + g.textWidth(when) + 5, y + 16, Theme.SUB);
				hit(5, y, Phone.W - 10, ROW - 3, () -> {
					phone.click();
					phone.launch(new NoteApp(n));
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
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

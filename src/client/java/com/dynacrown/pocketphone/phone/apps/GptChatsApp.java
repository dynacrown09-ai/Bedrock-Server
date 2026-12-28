package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Assistant;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** ChatGPT: the list of earlier chats. Tap one to go on with it, the bin (twice) to delete it. */
public final class GptChatsApp extends App {
	private static final int ROW = 27;

	private final Scroller scroll = new Scroller();
	private Assistant.Chat confirm;

	@Override
	public String title() {
		return "Chats";
	}

	@Override
	public String usageName() {
		return Assistant.APP_NAME;
	}

	/** New chat. */
	@Override
	public String action() {
		return "plus";
	}

	@Override
	public void onAction() {
		phone.assistant.newChat();
		phone.pop();
	}

	@Override
	public void opened() {
		phone.assistant.refresh();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Assistant ai = phone.assistant;
		List<Assistant.Chat> chats = ai.chats();
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		if (chats.isEmpty()) {
			scroll.content(0);
			if (ai.listError() != null) {
				int y = top + 40;
				for (String l : Draw.wrap(g, ai.listError(), Phone.W - 20)) {
					Draw.textC(g, l, Phone.W / 2, y, Theme.SUB);
					y += 10;
				}
				button(g, mx, my, 24, y + 8, Phone.W - 48, 16, "Try again", GptApp.GREEN, Theme.WHITE, ai::refresh);
			} else if (!ai.listLoaded()) {
				Draw.textC(g, "Loading..", Phone.W / 2, top + h / 2 - 4, Theme.SUB);
			} else {
				empty(g, "bubble", "No chats yet", "Your conversations with ChatGPT are kept here.");
			}
			return;
		}
		clip(g, 0, top, Phone.W, h);
		int y = top - scroll.off;
		long now = phone.host.nowMillis();
		for (Assistant.Chat c : chats) {
			if (y + ROW > top && y < top + h) row(g, mx, my, ai, c, y, now);
			y += ROW;
		}
		unclip(g);
		scroll.content(chats.size() * ROW + 4);
		scroll.bar(g, Phone.W);
	}

	private void row(Gfx g, int mx, int my, Assistant ai, Assistant.Chat c, int y, long now) {
		boolean onBin = over(mx, my, Phone.W - 22, y, 22, ROW);
		if (over(mx, my, 0, y, Phone.W, ROW) && !onBin) g.fill(0, y, Phone.W, ROW, Theme.CARD);
		boolean open = c == ai.current();
		if (open) g.fill(0, y + 3, 2, ROW - 6, GptApp.GREEN);
		boolean asking = confirm == c;
		g.text(Draw.fit(g, c.title.isEmpty() ? "New chat" : c.title, Phone.W - 34), 8, y + 5, Theme.TEXT);
		String sub = asking ? "Tap the bin again to delete" : c.count + (c.count == 1 ? " message, " : " messages, ") + Ui.ago(now, c.updated);
		g.text(Draw.fit(g, sub, Phone.W - 34), 8, y + 16, asking ? Theme.RED : Theme.SUB);
		g.fill(8, y + ROW - 1, Phone.W - 8, 1, Theme.LINE);
		hit(0, y, Phone.W, ROW, () -> {
			phone.click();
			confirm = null;
			ai.open(c);
			phone.pop();
		});
		Icons.draw(g, "trash", Phone.W - 15, y + 10, asking ? Theme.RED : onBin ? Theme.WHITE : Theme.DIM);
		hit(Phone.W - 22, y, 22, ROW, () -> {
			phone.click();
			if (confirm != c) {
				confirm = c;
				return;
			}
			confirm = null;
			ai.delete(c, error -> {
				if (error != null) {
					phone.sound(Host.Sound.ERROR);
					phone.toast(error);
				}
			});
		});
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

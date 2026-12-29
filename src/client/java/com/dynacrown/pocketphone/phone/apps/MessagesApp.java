package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

public final class MessagesApp extends App {
	private static final int ROW = 28;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Messages";
	}

	@Override
	public String action() {
		return "plus";
	}

	@Override
	public void onAction() {
		phone.launch(new ContactsApp());
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!phone.host.serverHasMod()) {
			empty(g, "chat", "No signal", "Messages work in single player and on servers that have Pocket Phone installed.");
			return;
		}
		List<Messages.Conv> convs = phone.messages.sorted();
		if (convs.isEmpty()) {
			empty(g, "chat", "No messages yet", "Tap + to write to a player.");
			return;
		}
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		scroll.content(convs.size() * ROW);
		clip(g, 0, top, Phone.W, h);
		long now = phone.host.nowMillis();
		int y = top - scroll.off;
		for (Messages.Conv c : convs) {
			if (y + ROW > top && y < top + h) {
				String name = phone.messages.name(c.peer);
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Ui.avatar(g, phone, c.peer, name, 15, y + ROW / 2, 9);
				if (phone.messages.online(c.peer)) {
					Draw.circle(g, 22, y + ROW / 2 + 7, 2, Theme.BG);
					Draw.circle(g, 22, y + ROW / 2 + 7, 1, Theme.GREEN);
				}
				Messages.Msg last = c.msgs.get(c.msgs.size() - 1);
				String when = Ui.ago(now, last.time);
				int unread = c.unread();
				Draw.textR(g, when, Phone.W - 6, y + 5, unread > 0 ? accent() : Theme.DIM);
				g.text(Draw.fit(g, name, Phone.W - 36 - g.textWidth(when) - 8), 30, y + 5, Theme.TEXT);
				String prev = (last.mine ? "You: " : "") + ChatApp.preview(last.text);
				g.text(Draw.fit(g, prev, Phone.W - 36 - (unread > 0 ? 16 : 4)), 30, y + 16, unread > 0 ? Theme.TEXT : Theme.SUB);
				if (unread > 0) {
					String s = unread > 9 ? "9+" : String.valueOf(unread);
					int bw = Math.max(9, g.textWidth(s) + 4);
					Draw.round(g, Phone.W - 6 - bw, y + 15, bw, 9, 4, accent());
					Draw.textC(g, s, Phone.W - 6 - bw + bw / 2 + 1, y + 16, Theme.WHITE);
				}
				g.fill(30, y + ROW - 1, Phone.W - 30, 1, Theme.LINE);
				String peer = c.peer;
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					phone.launch(new ChatApp(peer));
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

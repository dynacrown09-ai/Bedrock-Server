package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** List of players. Opens a chat by default; can also be used to pick a player for something else. */
public final class ContactsApp extends App {
	private static final int ROW = 24;
	private final Scroller scroll = new Scroller();
	private final String heading;
	private final Consumer<String> onPick;

	public ContactsApp() {
		this("Contacts", null);
	}

	public ContactsApp(String heading, Consumer<String> onPick) {
		this.heading = heading;
		this.onPick = onPick;
	}

	@Override
	public String title() {
		return heading;
	}

	@Override
	public String usageName() {
		return "Contacts";
	}

	private List<Messages.Contact> people() {
		if (phone.messages.synced()) return phone.messages.contacts();
		// Without the server mod we can still show who is online.
		List<Messages.Contact> l = new ArrayList<>();
		for (Host.Player p : phone.host.onlinePlayers()) {
			if (p.id().equals(phone.host.playerId())) continue;
			Messages.Contact c = new Messages.Contact();
			c.id = p.id();
			c.name = p.name();
			c.online = true;
			l.add(c);
		}
		return l;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<Messages.Contact> people = people();
		if (people.isEmpty()) {
			empty(g, "contacts", "Nobody else here", "Players appear here once they have joined this world.");
			return;
		}
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		scroll.content(people.size() * ROW + 4);
		clip(g, 0, top, Phone.W, h);
		int y = top - scroll.off;
		for (Messages.Contact c : people) {
			if (y + ROW > top && y < top + h) {
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Ui.avatar(g, phone, c.id, c.name, 14, y + ROW / 2, 8);
				g.text(Draw.fit(g, c.name, Phone.W - 34), 28, y + 4, Theme.TEXT);
				Draw.circle(g, 30, y + 17, 1, c.online ? Theme.GREEN : Theme.DIM);
				g.text(c.online ? "Online" : "Offline", 35, y + 14, c.online ? Theme.GREEN : Theme.DIM);
				g.fill(28, y + ROW - 1, Phone.W - 28, 1, Theme.LINE);
				String id = c.id;
				hit(0, y, Phone.W, ROW, () -> pick(id));
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private void pick(String id) {
		if (!phone.host.serverHasMod()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Server has no Pocket Phone");
			return;
		}
		phone.click();
		phone.pop();
		if (onPick != null) {
			onPick.accept(id);
		} else {
			phone.launch(new ChatApp(id));
		}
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

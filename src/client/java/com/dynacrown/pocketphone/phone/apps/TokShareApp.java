package com.dynacrown.pocketphone.phone.apps;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Tok;

/**
 * Passes a DynaTok video on: copy its link, or send the link to a friend as a message. Whoever
 * taps the link in the message lands in DynaTok at that video.
 */
public final class TokShareApp extends App {
	private final long id;
	private final Scroller scroll = new Scroller();
	private final Set<String> sent = new HashSet<>();

	public TokShareApp(long id) {
		this.id = id;
	}

	@Override
	public String title() {
		return "Send video";
	}

	@Override
	public String usageName() {
		return Catalog.TOK_NAME;
	}

	public String link() {
		return Tok.link(id);
	}

	public void copy() {
		phone.host.copyToClipboard(link());
		phone.toast("Link copied");
	}

	/** Sends the link to a player as a message. */
	public void sendTo(String player) {
		if (!phone.host.serverHasMod()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("No signal");
			return;
		}
		if (!sent.add(player)) return;
		phone.messages.send(player, link());
		phone.toast("Sent to " + phone.messages.name(player));
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP, h = Phone.BOTTOM - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 5 - scroll.off;
		int start = y;

		g.text("LINK", 8, y, Theme.DIM);
		y += 11;
		Draw.round(g, 5, y, Phone.W - 10, 36, 6, Theme.CARD);
		g.text(Draw.fit(g, link(), Phone.W - 22), 11, y + 5, accent());
		button(g, mx, my, 11, y + 18, Phone.W - 22, 13, "Copy link", accent(), Theme.WHITE, this::copy);
		y += 42;

		g.text("SEND TO A FRIEND", 8, y, Theme.DIM);
		y += 11;
		List<Messages.Contact> people = phone.messages.contacts();
		if (people.isEmpty()) {
			g.text("Nobody to send it to yet.", 8, y, Theme.SUB);
			y += 14;
		}
		for (Messages.Contact c : people) {
			if (y + 20 > top && y < top + h) {
				boolean done = sent.contains(c.id);
				boolean hot = !done && over(mx, my, 5, y, Phone.W - 10, 20);
				Draw.round(g, 5, y, Phone.W - 10, 20, 6, hot ? Theme.CARD_HI : Theme.CARD);
				Ui.avatar(g, phone, c.id, c.name, 16, y + 10, 6);
				g.text(Draw.fit(g, c.name, Phone.W - 64), 27, y + 6, Theme.TEXT);
				if (done) {
					Draw.textR(g, "Sent", Phone.W - 12, y + 6, Theme.GREEN);
				} else {
					Icons.draw(g, "send", Phone.W - 20, y + 7, accent());
					String who = c.id;
					hit(5, y, Phone.W - 10, 20, () -> {
						phone.click();
						sendTo(who);
					});
				}
			}
			y += 23;
		}
		y += 4;
		for (String l : Draw.wrap(g, "A tap on the link in the message opens the video.", Phone.W - 16)) {
			g.text(l, 8, y, Theme.DIM);
			y += 10;
		}
		unclip(g);
		scroll.content(y - start + 6);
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

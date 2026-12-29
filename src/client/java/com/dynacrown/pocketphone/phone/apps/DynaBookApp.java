package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Social;
import com.dynacrown.pocketphone.phone.Theme;

/** DynaBook: a feed of posts from players on the server, friends, and your own profile. */
public final class DynaBookApp extends SocialScreen {
	private static final String[] TABS = {"Feed", "Friends", "Me"};
	private static final int TAB_H = 19;
	private static final int ROW = 24;

	private final Scroller[] scroll = {new Scroller(), new Scroller(), new Scroller()};
	private int tab;
	private boolean friendsOnly;
	private String confirmRemove;

	public DynaBookApp() {
		this(0);
	}

	public DynaBookApp(int tab) {
		this.tab = Math.max(0, Math.min(2, tab));
	}

	@Override
	public String title() {
		return "DynaBook";
	}

	@Override
	public String action() {
		return "plus";
	}

	@Override
	public void onAction() {
		if (!phone.host.serverHasMod()) {
			phone.toast("No signal");
			return;
		}
		phone.launch(new ComposeApp(null));
	}

	@Override
	public void opened() {
		if (phone.host.serverHasMod() && !phone.social.synced()) phone.social.sync();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (offline(g)) return;
		int top = Phone.TOP + TAB_H;
		int h = Phone.BOTTOM - top;
		Scroller sc = scroll[tab];
		sc.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 4 - sc.off;
		int start = y;
		y = switch (tab) {
			case 0 -> feed(g, mx, my, y, top, h);
			case 1 -> friends(g, mx, my, y);
			default -> profile(g, mx, my, y, top, h);
		};
		unclip(g);
		sc.content(y - start + 8);
		sc.bar(g, Phone.W);
		tabs(g);
	}

	private void tabs(Gfx g) {
		int top = Phone.TOP;
		g.fill(0, top, Phone.W, TAB_H, Theme.BG);
		int[] widths = {32, Phone.W - 10 - 64, 32};
		Draw.round(g, 5, top + 3, Phone.W - 10, 14, 5, Theme.CARD);
		int x = 5;
		for (int i = 0; i < 3; i++) {
			int tw = widths[i];
			if (tab == i) Draw.round(g, x + 1, top + 4, tw - 2, 12, 4, accent());
			String label = TABS[i];
			int n = i == 1 ? phone.social.incoming.size() : 0;
			int cx = x + tw / 2 + 1 - (n > 0 ? 3 : 0);
			Draw.textC(g, label, cx, top + 7, tab == i ? Theme.WHITE : Theme.SUB);
			if (n > 0) Draw.circle(g, cx + g.textWidth(label) / 2 + 3, top + 10, 2, Theme.RED);
			int idx = i;
			hit(x, top + 3, tw, 14, () -> {
				phone.click();
				tab = idx;
				confirmRemove = null;
			});
			x += tw;
		}
	}

	// ---------------------------------------------------------------- feed

	private int feed(Gfx g, int mx, int my, int y, int top, int h) {
		// Filter.
		chip(g, mx, my, 5, y, "Everyone", !friendsOnly, () -> friendsOnly = false);
		chip(g, mx, my, 5 + g.textWidth("Everyone") + 14, y, "Friends", friendsOnly, () -> friendsOnly = true);
		y += 17;
		String me = phone.host.playerId();
		int shown = 0;
		for (Social.Post p : phone.social.posts()) {
			if (friendsOnly && !p.author.equals(me) && !phone.social.friends.contains(p.author)) continue;
			y = place(g, mx, my, p, y, top, h);
			shown++;
		}
		if (shown == 0) {
			String msg = !phone.social.synced() ? "Loading..." : friendsOnly ? "No posts from friends yet" : "Nothing here yet";
			Draw.textC(g, msg, Phone.W / 2, y + 30, Theme.SUB);
			if (phone.social.synced()) Draw.textC(g, "Tap + to post something", Phone.W / 2, y + 42, Theme.DIM);
			y += 60;
		}
		return y;
	}

	/** Draws a post if any of it is visible; always advances y. */
	private int place(Gfx g, int mx, int my, Social.Post p, int y, int top, int h) {
		int ch = cardHeight(g, p, false);
		if (y + ch > top && y < top + h) card(g, mx, my, p, y, false);
		return y + ch + 4;
	}

	private void chip(Gfx g, int mx, int my, int x, int y, String label, boolean on, Runnable pick) {
		int w = g.textWidth(label) + 10;
		Draw.round(g, x, y, w, 13, 6, on ? accent() : over(mx, my, x, y, w, 13) ? Theme.CARD_HI : Theme.CARD);
		g.text(label, x + 5, y + 3, on ? Theme.WHITE : Theme.SUB);
		hit(x, y, w, 13, () -> {
			phone.click();
			pick.run();
		});
	}

	// ---------------------------------------------------------------- friends

	private int friends(Gfx g, int mx, int my, int y) {
		Social s = phone.social;
		if (!s.incoming.isEmpty()) {
			y = heading(g, y, "FRIEND REQUESTS");
			for (String id : List.copyOf(s.incoming)) {
				// Taller row: the two answers sit under the name.
				String name = phone.messages.name(id);
				Ui.avatar(g, phone, id, name, 14, y + 12, 8);
				g.text(Draw.fit(g, name, Phone.W - 34), 27, y + 4, Theme.TEXT);
				g.text("Friend request", 27, y + 14, Theme.SUB);
				small(g, mx, my, 27, y + 25, 44, "Accept", accent(), Theme.WHITE, () -> s.friend(id, "accept"));
				small(g, mx, my, 75, y + 25, 44, "Decline", Theme.CARD_HI, Theme.TEXT, () -> s.friend(id, "remove"));
				g.fill(27, y + 43, Phone.W - 27, 1, Theme.LINE);
				y += 46;
			}
			y += 4;
		}
		y = heading(g, y, "FRIENDS");
		if (s.friends.isEmpty()) {
			g.text("No friends yet. Add someone", 8, y + 2, Theme.DIM);
			g.text("from the list below.", 8, y + 12, Theme.DIM);
			y += 26;
		}
		for (String id : List.copyOf(s.friends)) {
			boolean on = phone.messages.online(id);
			person(g, y, id, on ? "Online" : "Offline", on ? Theme.GREEN : Theme.DIM, id.equals(confirmRemove) ? 58 : 52);
			if (id.equals(confirmRemove)) {
				small(g, mx, my, Phone.W - 55, y + 5, 50, "Unfriend?", Theme.RED, Theme.WHITE, () -> {
					s.friend(id, "remove");
					confirmRemove = null;
				});
			} else {
				small(g, mx, my, Phone.W - 49, y + 5, 30, "Chat", accent(), Theme.WHITE, () -> phone.launch(new ChatApp(id)));
				small(g, mx, my, Phone.W - 17, y + 5, 12, "x", Theme.CARD_HI, Theme.SUB, () -> confirmRemove = id);
			}
			y += ROW;
		}
		y += 4;

		List<Messages.Contact> others = new ArrayList<>();
		for (Messages.Contact c : phone.messages.contacts()) {
			if (!s.friends.contains(c.id) && !s.incoming.contains(c.id)) others.add(c);
		}
		if (!others.isEmpty()) {
			y = heading(g, y, "OTHER PLAYERS");
			for (Messages.Contact c : others) {
				boolean sent = s.outgoing.contains(c.id);
				person(g, y, c.id, sent ? "Sent" : c.online ? "Online" : "Offline", sent ? Theme.SUB : c.online ? Theme.GREEN : Theme.DIM, sent ? 48 : 38);
				if (sent) {
					small(g, mx, my, Phone.W - 45, y + 5, 40, "Cancel", Theme.CARD_HI, Theme.SUB, () -> s.friend(c.id, "remove"));
				} else {
					small(g, mx, my, Phone.W - 35, y + 5, 30, "Add", Theme.CARD_HI, Theme.TEXT, () -> s.friend(c.id, "add"));
				}
				y += ROW;
			}
		}
		return y;
	}

	private int heading(Gfx g, int y, String text) {
		g.text(text, 8, y + 2, Theme.DIM);
		return y + 13;
	}

	/** Avatar, name and status; {@code reserve} is the width kept free for buttons on the right. */
	private void person(Gfx g, int y, String id, String status, int statusColor, int reserve) {
		String name = phone.messages.name(id);
		Ui.avatar(g, phone, id, name, 14, y + ROW / 2, 8);
		g.text(Draw.fit(g, name, Phone.W - 27 - reserve), 27, y + 4, Theme.TEXT);
		g.text(Draw.fit(g, status, Phone.W - 27 - reserve), 27, y + 14, statusColor);
		g.fill(27, y + ROW - 1, Phone.W - 27, 1, Theme.LINE);
	}

	private void small(Gfx g, int mx, int my, int x, int y, int w, String label, int bg, int fg, Runnable action) {
		button(g, mx, my, x, y, w, 14, label, bg, fg, action);
	}

	// ---------------------------------------------------------------- profile

	private int profile(Gfx g, int mx, int my, int y, int top, int h) {
		Social s = phone.social;
		String me = phone.host.playerId();
		String name = phone.host.playerName();
		int mine = 0;
		int likes = 0;
		for (Social.Post p : s.posts()) {
			if (p.author.equals(me)) {
				mine++;
				likes += p.likes;
			}
		}
		Draw.roundGradient(g, CARD_X, y, CARD_W, 44, 6, Draw.darken(accent(), 0.25f), Draw.darken(accent(), 0.6f));
		Ui.avatar(g, phone, me, name, CARD_X + 20, y + 22, 13);
		g.text(Draw.fit(g, name, CARD_W - 46), CARD_X + 40, y + 9, Theme.WHITE);
		g.text(mine + (mine == 1 ? " post" : " posts") + " - " + likes + (likes == 1 ? " like" : " likes"), CARD_X + 40, y + 20, 0xD0FFFFFF);
		g.text(s.friends.size() + (s.friends.size() == 1 ? " friend" : " friends"), CARD_X + 40, y + 30, 0xD0FFFFFF);
		y += 50;
		y = heading(g, y, "YOUR POSTS");
		if (mine == 0) {
			Draw.textC(g, "You have not posted yet", Phone.W / 2, y + 12, Theme.SUB);
			Draw.textC(g, "Tap + to share something", Phone.W / 2, y + 24, Theme.DIM);
			return y + 40;
		}
		for (Social.Post p : s.posts()) {
			if (p.author.equals(me)) y = place(g, mx, my, p, y, top, h);
		}
		return y;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll[tab].wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll[tab].drag(dy);
	}
}

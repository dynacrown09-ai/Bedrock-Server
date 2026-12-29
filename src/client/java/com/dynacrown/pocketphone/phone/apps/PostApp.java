package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Social;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** One DynaBook post with its comments. */
public final class PostApp extends SocialScreen {
	private static final int INPUT_H = 19;
	private final long id;
	private final Scroller scroll = new Scroller();
	private final TextField input = new TextField(Protocol.MAX_COMMENT_TEXT, false);
	private boolean confirm;
	private int seen = -1;

	public PostApp(long id) {
		this.id = id;
		input.placeholder = "Write a comment";
	}

	private Social.Post post() {
		return phone.social.find(id);
	}

	private boolean mine() {
		Social.Post p = post();
		return p != null && p.author.equals(phone.host.playerId());
	}

	@Override
	public String title() {
		return confirm ? "Delete post?" : "Post";
	}

	@Override
	public String usageName() {
		return "DynaBook";
	}

	@Override
	public String action() {
		return !mine() ? null : confirm ? "check" : "trash";
	}

	@Override
	public void onAction() {
		if (!mine()) return;
		if (!confirm) {
			confirm = true;
			return;
		}
		phone.social.delete(id);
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
		phone.focus(input);
	}

	private void submit() {
		String text = input.text().trim();
		if (text.isEmpty() || post() == null) return;
		phone.social.comment(id, text);
		input.clear();
		scroll.toEnd();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (offline(g)) return;
		Social.Post p = post();
		if (p == null) {
			empty(g, "dynabook", "Post not available", "It may have been deleted.");
			return;
		}
		if (p.comments == null) phone.social.want(p, phone.ticks);
		int top = Phone.TOP;
		int h = Phone.BOTTOM - INPUT_H - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 4 - scroll.off;
		int start = y;
		card(g, mx, my, p, y, true);
		y += cardHeight(g, p, true) + 6;

		g.text("COMMENTS", 8, y, Theme.DIM);
		y += 12;
		List<Social.Comment> cs = p.comments;
		if (cs == null) {
			g.text(p.commentCount == 0 ? "No comments yet" : "Loading...", 8, y, Theme.SUB);
			y += 12;
		} else if (cs.isEmpty()) {
			g.text("No comments yet", 8, y, Theme.SUB);
			y += 12;
		} else {
			if (cs.size() != seen) {
				if (seen >= 0 && scroll.atEnd()) scroll.toEnd();
				seen = cs.size();
			}
			long now = phone.host.nowMillis();
			for (Social.Comment c : cs) {
				List<String> lines = Draw.wrap(g, c.text(), Phone.W - 30);
				int ch = 11 + lines.size() * 10 + 4;
				if (y + ch > top && y < top + h) {
					String name = phone.messages.name(c.author());
					Ui.avatar(g, phone, c.author(), name, 12, y + 7, 6);
					String when = Ui.ago(now, c.time());
					Draw.textR(g, when, Phone.W - 7, y, Theme.DIM);
					g.text(Draw.fit(g, name, Phone.W - 32 - g.textWidth(when)), 22, y, accent());
					for (int i = 0; i < lines.size(); i++) g.text(lines.get(i), 22, y + 11 + i * 10, Theme.TEXT);
				}
				y += ch;
			}
		}
		unclip(g);
		scroll.content(y - start + 8);
		scroll.bar(g, Phone.W);

		int iy = Phone.BOTTOM - INPUT_H;
		g.fill(0, iy, Phone.W, INPUT_H, Theme.BG);
		g.fill(0, iy, Phone.W, 1, Theme.LINE);
		Draw.round(g, 4, iy + 3, Phone.W - 26, 13, 6, Theme.CARD);
		input.render(g, 9, iy + 6, Phone.W - 36, phone.focused(input), phone.ticks, Theme.TEXT);
		hit(4, iy + 3, Phone.W - 26, 13, () -> phone.focus(input));
		boolean ready = !input.text().trim().isEmpty();
		Draw.circle(g, Phone.W - 11, iy + 9, 6, ready ? accent() : Theme.CARD_HI);
		Icons.draw(g, "send", Phone.W - 14, iy + 6, ready ? Theme.WHITE : Theme.DIM);
		hit(Phone.W - 20, iy + 1, 20, INPUT_H - 1, () -> {
			phone.click();
			submit();
		});
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			submit();
			return true;
		}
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

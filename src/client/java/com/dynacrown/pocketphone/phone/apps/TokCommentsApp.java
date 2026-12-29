package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Tok;

/** The comments under one DynaTok video, and a line to write your own. */
public final class TokCommentsApp extends App {
	private static final int INPUT_H = 19;
	private final long id;
	private final Scroller scroll = new Scroller();
	private final TextField input = new TextField(Protocol.MAX_COMMENT_TEXT, false);
	private int seen = -1;

	public TokCommentsApp(long id) {
		this.id = id;
		input.placeholder = "Write a comment";
	}

	@Override
	public String title() {
		return "Comments";
	}

	@Override
	public String usageName() {
		return Catalog.TOK_NAME;
	}

	@Override
	public void opened() {
		phone.focus(input);
	}

	public void submit() {
		String text = input.text().trim();
		if (text.isEmpty() || phone.tok.find(id) == null) return;
		phone.tok.comment(id, text);
		input.clear();
		scroll.toEnd();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Tok.Video v = phone.tok.find(id);
		if (v == null) {
			empty(g, "camera", "Video not available", "It may have been deleted.");
			return;
		}
		phone.tok.wantComments(v);
		int top = Phone.TOP;
		int h = Phone.BOTTOM - INPUT_H - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 5 - scroll.off;
		int start = y;
		String head = TokApp.who(phone, v) + (v.text.isEmpty() ? "'s video" : ": " + v.text);
		g.text(Draw.fit(g, head, Phone.W - 16), 8, y, Theme.SUB);
		y += 13;
		List<Tok.Comment> cs = v.comments;
		if (cs == null || cs.isEmpty()) {
			g.text(cs == null && v.commentCount > 0 ? "Loading..." : "No comments yet", 8, y, Theme.DIM);
			y += 12;
		} else {
			if (cs.size() != seen) {
				if (seen >= 0 && scroll.atEnd()) scroll.toEnd();
				seen = cs.size();
			}
			long now = phone.host.nowMillis();
			for (Tok.Comment c : cs) {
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

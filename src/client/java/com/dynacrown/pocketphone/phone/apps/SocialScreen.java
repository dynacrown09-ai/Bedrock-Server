package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Social;
import com.dynacrown.pocketphone.phone.Theme;

/** Shared drawing of a DynaBook post, used by the feed and by the single-post screen. */
abstract class SocialScreen extends App {
	static final int CARD_X = 4;
	static final int CARD_W = Phone.W - 8;
	static final int TEXT_W = CARD_W - 10;
	private static final int FEED_LINES = 4;

	static int cardHeight(Gfx g, Social.Post p, boolean full) {
		if (p.lines == null) p.lines = p.text.isEmpty() ? List.of() : Draw.wrap(g, p.text, TEXT_W);
		int lines = full ? p.lines.size() : Math.min(FEED_LINES, p.lines.size());
		return 26 + lines * 10 + (lines > 0 ? 2 : 0) + (p.hasImage ? Protocol.IMG_H * 2 + 4 : 0) + 15;
	}

	/** Draws one post at y and registers its tap areas. In the feed, tapping the post opens it. */
	final void card(Gfx g, int mx, int my, Social.Post p, int y, boolean full) {
		int h = cardHeight(g, p, full);
		Draw.round(g, CARD_X, y, CARD_W, h, 6, Theme.CARD);
		if (!full) {
			hit(CARD_X, y, CARD_W, h, () -> {
				phone.click();
				phone.launch(new PostApp(p.id));
			});
		}
		String name = phone.messages.name(p.author);
		Ui.avatar(g, phone, p.author, name, CARD_X + 11, y + 12, 7);
		g.text(Draw.fit(g, name, CARD_W - 30), CARD_X + 22, y + 5, Theme.TEXT);
		String when = Ui.ago(phone.host.nowMillis(), p.time);
		g.text(phone.social.friends.contains(p.author) ? when + " - friend" : when, CARD_X + 22, y + 15, Theme.DIM);

		int cy = y + 26;
		int lines = full ? p.lines.size() : Math.min(FEED_LINES, p.lines.size());
		for (int i = 0; i < lines; i++) {
			String line = p.lines.get(i);
			if (!full && i == FEED_LINES - 1 && p.lines.size() > FEED_LINES) line = Draw.fit(g, line + " ...", TEXT_W - 8);
			g.text(line, CARD_X + 5, cy, Theme.TEXT);
			cy += 10;
		}
		if (lines > 0) cy += 2;
		if (p.hasImage) {
			if (p.image != null) {
				int iw = Social.width(p.image);
				g.image(p.image, iw, p.image.length / iw, CARD_X + 5, cy, Protocol.IMG_W * 2, Protocol.IMG_H * 2);
			} else {
				g.fill(CARD_X + 5, cy, Protocol.IMG_W * 2, Protocol.IMG_H * 2, Theme.CARD_HI);
				Icons.drawC(g, "image", Phone.W / 2, cy + Protocol.IMG_H, Theme.DIM);
				phone.social.want(p, phone.ticks);
			}
			cy += Protocol.IMG_H * 2 + 4;
		}
		// Like and comment counts.
		boolean hotLike = over(mx, my, CARD_X, cy - 2, 40, 15);
		Icons.draw(g, p.liked ? "heart" : "heartline", CARD_X + 6, cy + 2, p.liked ? Theme.RED : hotLike ? Theme.TEXT : Theme.SUB);
		g.text(String.valueOf(p.likes), CARD_X + 16, cy + 1, p.liked ? Theme.RED : Theme.SUB);
		Icons.draw(g, "bubble", CARD_X + 46, cy + 1, Theme.SUB);
		g.text(String.valueOf(p.commentCount), CARD_X + 56, cy + 1, Theme.SUB);
		hit(CARD_X, cy - 2, 40, 15, () -> {
			phone.click();
			phone.social.like(p.id);
		});
	}

	/** Message for when DynaBook cannot be used; returns true when it was drawn. */
	final boolean offline(Gfx g) {
		if (phone.host.serverHasMod()) return false;
		empty(g, "dynabook", "No signal", "DynaBook works in single player and on servers that have Pocket Phone installed.");
		return true;
	}
}

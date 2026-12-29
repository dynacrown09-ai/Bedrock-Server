package com.dynacrown.pocketphone.phone.apps;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Puts one of this phone's videos up on DynaTok: choose it, write a line about it, post. */
public final class TokPostApp extends App {
	/** A video in the list: the middle of its first picture. */
	private static final int TW = 54;
	private static final int TH = 30;
	private static final int FOOT = 42;

	private final Scroller scroll = new Scroller();
	private final TextField caption = new TextField(Protocol.TOK_MAX_TEXT, false);
	private final Map<String, int[]> thumbs = new HashMap<>();
	private final Map<String, String> lengths = new HashMap<>();
	private List<String> names = List.of();
	private String picked;

	public TokPostApp() {
		caption.placeholder = "Say something about it";
	}

	@Override
	public String title() {
		return "New video";
	}

	@Override
	public String usageName() {
		return Catalog.TOK_NAME;
	}

	@Override
	public void opened() {
		names = Clip.list(Clip.dir(phone.host));
		if (picked == null || !names.contains(picked)) picked = names.isEmpty() ? null : names.get(0);
		phone.focus(caption);
	}

	public String picked() {
		return picked;
	}

	public void pick(String name) {
		if (names.contains(name)) picked = name;
	}

	public void caption(String text) {
		caption.set(text);
	}

	/** Starts sending the chosen video and goes back to the videos, where a bar shows how far it is. */
	public void post() {
		if (picked == null) return;
		String problem = phone.tok.upload(picked, caption.text().trim());
		if (problem != null) {
			phone.sound(Host.Sound.ERROR);
			phone.toast(problem);
			return;
		}
		phone.toast("Posting..");
		phone.pop();
	}

	private int[] thumb(String name) {
		return thumbs.computeIfAbsent(name, n -> {
			Clip c = Clip.load(Clip.dir(phone.host), n, 1);
			lengths.put(n, c == null ? "" : Clip.time(c.totalMillis()));
			return c == null || c.frames.isEmpty() ? new int[0] : Clip.cut(c.frames.get(0), c.w, c.h, TW, TH);
		});
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (names.isEmpty()) {
			empty(g, "camera", "No videos to post", "Film one with the Camera in VIDEO mode, then come back.");
			return;
		}
		int top = Phone.TOP, h = Phone.BOTTOM - FOOT - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 5 - scroll.off;
		int start = y;
		g.text("CHOOSE A VIDEO", 8, y, Theme.DIM);
		y += 11;
		for (int i = 0; i < names.size(); i++) {
			String name = names.get(i);
			int x = 6 + (i % 2) * (TW + 6), ty = y + (i / 2) * (TH + 14);
			if (ty + TH + 12 < top || ty > top + h) continue;
			boolean on = name.equals(picked);
			if (on) Draw.round(g, x - 2, ty - 2, TW + 4, TH + 4, 3, accent());
			int[] px = thumb(name);
			if (px.length == 0) g.fill(x, ty, TW, TH, Theme.CARD_HI);
			else g.image(px, TW, TH, x, ty, TW, TH);
			g.text(lengths.getOrDefault(name, ""), x, ty + TH + 3, on ? Theme.TEXT : Theme.SUB);
			hit(x - 2, ty - 2, TW + 4, TH + 14, () -> {
				phone.click();
				pick(name);
			});
		}
		y += (names.size() + 1) / 2 * (TH + 14);
		unclip(g);
		scroll.content(y - start + 6);
		scroll.bar(g, Phone.W);

		int fy = Phone.BOTTOM - FOOT;
		g.fill(0, fy, Phone.W, FOOT, Theme.BG);
		g.fill(0, fy, Phone.W, 1, Theme.LINE);
		Draw.round(g, 5, fy + 5, Phone.W - 10, 13, 6, Theme.CARD);
		caption.render(g, 10, fy + 8, Phone.W - 20, phone.focused(caption), phone.ticks, Theme.TEXT);
		hit(5, fy + 5, Phone.W - 10, 13, () -> phone.focus(caption));
		button(g, mx, my, 5, fy + 22, Phone.W - 10, 16, "Post", accent(), Theme.WHITE, this::post);
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			post();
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

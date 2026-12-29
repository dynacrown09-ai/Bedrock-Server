package com.dynacrown.pocketphone.phone.apps;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** Choose the photo or the video to send over Bluetooth; a tap sends it. */
public final class BtPickApp extends App {
	private static final int TW = 18, TH = 12, CELL_W = 39, CELL_H = 28;

	private final String id;
	private final Bluetooth.Kind kind;
	private final Scroller scroll = new Scroller();
	private final Map<String, int[]> thumbs = new HashMap<>();
	private List<String> names;

	public BtPickApp(String id, Bluetooth.Kind kind) {
		this.id = id;
		this.kind = kind;
	}

	@Override
	public String title() {
		return kind == Bluetooth.Kind.PHOTO ? "Send a photo" : "Send a video";
	}

	@Override
	public String usageName() {
		return "Settings";
	}

	@Override
	public void opened() {
		names = kind == Bluetooth.Kind.PHOTO ? phone.host.photos() : Clip.list(Clip.dir(phone.host));
	}

	/** Sends the file of that name and returns to the phone's page, where the progress shows. */
	public void choose(String name) {
		String problem = phone.bluetooth.send(id, kind, name);
		if (problem != null) {
			phone.toast(problem);
			return;
		}
		phone.pop();
	}

	private int[] thumb(String name) {
		return thumbs.computeIfAbsent(name, n -> {
			if (kind == Bluetooth.Kind.PHOTO) return phone.host.photoPixels(n, TW, TH);
			Clip c = Clip.load(Clip.dir(phone.host), n, 1);
			return c == null || c.frames.isEmpty() ? new int[0] : Clip.shrink(c.frames.get(0), c.w, c.h, TW, TH);
		});
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (names.isEmpty()) {
			empty(g, kind == Bluetooth.Kind.PHOTO ? "photos" : "camera", kind == Bluetooth.Kind.PHOTO ? "No photos yet" : "No videos yet", "Take one with the Camera");
			return;
		}
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y0 = top + 6 - scroll.off;
		for (int i = 0; i < names.size(); i++) {
			int x = 6 + (i % 3) * CELL_W, y = y0 + (i / 3) * CELL_H;
			if (y + CELL_H < top || y > top + vh) continue;
			String name = names.get(i);
			int[] px = thumb(name);
			if (px != null && px.length == TW * TH) Draw.image(g, px, TW, TH, x, y, 2);
			else g.fill(x, y, TW * 2, TH * 2, Theme.CARD);
			if (over(mx, my, x, y, TW * 2, TH * 2)) Draw.roundOutline(g, x - 1, y - 1, TW * 2 + 2, TH * 2 + 2, 0, accent());
			if (kind == Bluetooth.Kind.VIDEO) {
				g.fill(x + 1, y + TH * 2 - 10, 11, 9, 0xC0101319);
				g.text(">", x + 4, y + TH * 2 - 9, Theme.WHITE);
			}
			hit(x, y, TW * 2, TH * 2, () -> {
				phone.click();
				choose(name);
			});
		}
		int rows = (names.size() + 2) / 3;
		unclip(g);
		scroll.content(rows * CELL_H + 10);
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

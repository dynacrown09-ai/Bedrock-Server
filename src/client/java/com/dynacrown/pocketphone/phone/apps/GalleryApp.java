package com.dynacrown.pocketphone.phone.apps;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

public final class GalleryApp extends App {
	/** How many of a photo's pixels the viewer asks for, for each pixel the screen counts. */
	public static final int FINE = 4;

	private static final int TW = 18;
	private static final int TH = 12;
	private static final int CELL_W = TW * 2;
	private static final int CELL_H = TH * 2;
	/** Where the buttons of a photo that fills the screen are, for the checks. */
	public static final int POST_Y = Phone.BOTTOM - 22;
	public static final int DELETE_Y = 118;

	private final Scroller scroll = new Scroller();
	private final Consumer<String> onPick;
	private String viewing;
	private boolean confirm;
	/** Showing the videos instead of the photos. */
	private boolean videos;
	/** First picture and length of each video, read once. */
	private final Map<String, Clip> posters = new HashMap<>();
	/** The middle of each first picture, cut to the shape of a cell. */
	private final Map<String, int[]> thumbs = new HashMap<>();

	public GalleryApp() {
		this(null);
	}

	/** Opens on the videos when {@code videos} is true. */
	public GalleryApp(boolean videos) {
		this(null);
		this.videos = videos;
	}

	/** Picker mode: tapping a photo closes the screen and hands the photo's name to {@code onPick}. */
	public GalleryApp(Consumer<String> onPick) {
		this.onPick = onPick;
	}

	@Override
	public String title() {
		return onPick != null ? "Choose a photo" : viewing == null ? "Photos" : confirm ? "Delete photo?" : "Photo";
	}

	@Override
	public String usageName() {
		return "Photos";
	}

	@Override
	public String action() {
		return viewing == null || confirm ? null : "trash";
	}

	/** A photo that is looked at fills the screen. */
	@Override
	public boolean fullScreen() {
		return viewing != null;
	}

	@Override
	public void onAction() {
		if (viewing == null) return;
		if (!confirm) {
			confirm = true;
			return;
		}
		if (!phone.host.deletePhoto(viewing)) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Could not delete");
		}
		viewing = null;
		confirm = false;
	}

	@Override
	public boolean back() {
		if (confirm) {
			confirm = false;
			return true;
		}
		if (viewing != null) {
			viewing = null;
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<String> photos = phone.host.photos();
		if (viewing != null && !photos.contains(viewing)) viewing = null;
		if (viewing != null) {
			viewer(g, mx, my, photos);
			return;
		}
		int top = Phone.TOP;
		if (onPick == null) {
			tabs(g, photos.size());
			top += TABS;
			if (videos) {
				videoGrid(g, mx, my, top);
				return;
			}
		}
		if (photos.isEmpty()) {
			empty(g, "photos", "No photos yet", "Open the Camera to take one.");
			return;
		}
		int h = Phone.BOTTOM - top;
		int gap = (Phone.W - 3 * CELL_W) / 4;
		int rows = (photos.size() + 2) / 3;
		scroll.view(top, h);
		scroll.content(rows * (CELL_H + gap) + gap);
		clip(g, 0, top, Phone.W, h);
		for (int i = 0; i < photos.size(); i++) {
			int x = gap + (i % 3) * (CELL_W + gap);
			int y = top + gap + (i / 3) * (CELL_H + gap) - scroll.off;
			if (y + CELL_H <= top || y >= top + h) continue;
			String name = photos.get(i);
			int[] px = phone.host.photoPixels(name, TW * 4, TH * 4);
			if (px != null) {
				g.image(px, TW * 4, TH * 4, x, y, TW * 2, TH * 2);
			} else {
				g.fill(x, y, CELL_W, CELL_H, Theme.CARD);
			}
			if (over(mx, my, x, y, CELL_W, CELL_H)) Draw.roundOutline(g, x - 1, y - 1, CELL_W + 2, CELL_H + 2, 0, Theme.WHITE);
			hit(x, y, CELL_W, CELL_H, () -> {
				phone.click();
				if (onPick != null) {
					phone.pop();
					onPick.accept(name);
				} else {
					viewing = name;
				}
			});
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private static final int TABS = 20;

	private void tabs(Gfx g, int photoCount) {
		int top = Phone.TOP;
		int videoCount = Clip.list(Clip.dir(phone.host)).size();
		int tw = (Phone.W - 8) / 2;
		for (int i = 0; i < 2; i++) {
			int x = 4 + i * tw;
			boolean on = videos == (i == 1);
			if (on) Draw.round(g, x + 1, top + 4, tw - 2, 12, 4, accent());
			Draw.textC(g, (i == 0 ? "Photos " + photoCount : "Videos " + videoCount), x + tw / 2, top + 7, on ? Theme.WHITE : Theme.SUB);
			boolean want = i == 1;
			hit(x, top, tw, TABS, () -> {
				if (videos == want) return;
				phone.click();
				videos = want;
				scroll.off = 0;
			});
		}
	}

	private void videoGrid(Gfx g, int mx, int my, int top) {
		Path dir = Clip.dir(phone.host);
		List<String> names = Clip.list(dir);
		if (names.isEmpty()) {
			empty(g, "camera", "No videos yet", "In the Camera, choose VIDEO and press the red button.");
			return;
		}
		int h = Phone.BOTTOM - top;
		int gap = (Phone.W - 3 * CELL_W) / 4;
		int rows = (names.size() + 2) / 3;
		scroll.view(top, h);
		scroll.content(rows * (CELL_H + gap) + gap);
		clip(g, 0, top, Phone.W, h);
		for (int i = 0; i < names.size(); i++) {
			int x = gap + (i % 3) * (CELL_W + gap);
			int y = top + gap + (i / 3) * (CELL_H + gap) - scroll.off;
			if (y + CELL_H <= top || y >= top + h) continue;
			String name = names.get(i);
			Clip c = posters.computeIfAbsent(name, n -> Clip.load(dir, n, 1));
			if (c != null) {
				int[] small = thumbs.computeIfAbsent(name, n -> Clip.cut(c.frames.get(0), c.w, c.h, TW * 4, TH * 4));
				g.image(small, TW * 4, TH * 4, x, y, TW * 2, TH * 2);
				String t = Clip.time(c.totalMillis());
				int tw = g.textWidth(t);
				g.fill(x + CELL_W - tw - 3, y + CELL_H - 10, tw + 3, 10, 0xB0000000);
				g.text(t, x + CELL_W - tw - 1, y + CELL_H - 8, Theme.WHITE);
			} else {
				g.fill(x, y, CELL_W, CELL_H, Theme.CARD);
			}
			VideoApp.playMark(g, x + 7, y + 7, 0xE0FFFFFF);
			if (over(mx, my, x, y, CELL_W, CELL_H)) Draw.roundOutline(g, x - 1, y - 1, CELL_W + 2, CELL_H + 2, 0, Theme.WHITE);
			hit(x, y, CELL_W, CELL_H, () -> {
				phone.click();
				phone.launch(new VideoApp(name));
			});
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private void viewer(Gfx g, int mx, int my, List<String> photos) {
		// The photo: all of the screen. One that lies on its side keeps its shape, on black.
		boolean wide = phone.host.photoWide(viewing);
		// Four of the photo's pixels for each one the screen counts, each way: as fine as a phone's screen gets.
		int pw = Phone.W * FINE, ph = wide ? Phone.W * FINE * 9 / 16 : Phone.H * FINE;
		int[] px = phone.host.photoPixels(viewing, pw, ph);
		if (px != null) {
			wholeScreen(g, px, pw, ph, 0);
		} else {
			g.fill(0, 0, Phone.W, Phone.H, 0xFF000000);
			Draw.textC(g, "Loading...", Phone.W / 2, Phone.H / 2 - 4, Theme.DIM);
		}
		int idx = photos.indexOf(viewing);
		overlayBar(g, mx, my);
		Draw.textC(g, (idx + 1) + " of " + photos.size(), Phone.W / 2, Phone.STATUS_H + 4, Theme.WHITE);

		// Newer and older: the left and the right edge.
		int ay = Phone.H / 2 - 12;
		if (idx > 0) arrow(g, mx, my, 3, ay, false, () -> viewing = photos.get(idx - 1));
		if (idx < photos.size() - 1) arrow(g, mx, my, Phone.W - 3 - 16, ay, true, () -> viewing = photos.get(idx + 1));

		g.gradient(0, POST_Y - 24, Phone.W, Phone.H - POST_Y + 24, 0x00000000, 0xC0000000);
		String current = viewing;
		button(g, mx, my, 14, POST_Y, Phone.W - 28, 16, "Post to DynaBook", accent(), Theme.WHITE, () -> phone.launch(new ComposeApp(current)));

		if (confirm) {
			g.fill(0, 0, Phone.W, Phone.H, 0x90000000);
			int cy = DELETE_Y - 34;
			Draw.round(g, 13, cy, Phone.W - 26, 64, 7, Theme.CARD);
			Draw.textC(g, "Delete photo?", Phone.W / 2, cy + 8, Theme.TEXT);
			Draw.textC(g, "It cannot be undone.", Phone.W / 2, cy + 19, Theme.SUB);
			int bw = (Phone.W - 26 - 15) / 2;
			button(g, mx, my, 18, DELETE_Y, bw, 16, "Keep", Theme.CARD_HI, Theme.TEXT, () -> confirm = false);
			button(g, mx, my, 18 + bw + 5, DELETE_Y, bw, 16, "Delete", Theme.RED, Theme.WHITE, this::onAction);
		}
	}

	private void arrow(Gfx g, int mx, int my, int x, int y, boolean right, Runnable run) {
		boolean hot = over(mx, my, x, y, 16, 24);
		Draw.round(g, x, y, 16, 24, 6, hot ? 0xB0303640 : 0x80101216);
		for (int i = 0; i < 4; i++) {
			int col = right ? x + 9 - i : x + 6 + i;
			g.fill(col, y + 12 - i - 1, 1, 2 * i + 2, Theme.WHITE);
		}
		hit(x, y - 6, 16, 36, () -> {
			if (confirm) return;
			phone.click();
			run.run();
		});
	}

	@Override
	public boolean key(com.dynacrown.pocketphone.phone.Key k) {
		if (viewing == null || confirm) return false;
		List<String> photos = phone.host.photos();
		int idx = photos.indexOf(viewing);
		if (k == com.dynacrown.pocketphone.phone.Key.LEFT && idx > 0) viewing = photos.get(idx - 1);
		else if (k == com.dynacrown.pocketphone.phone.Key.RIGHT && idx >= 0 && idx < photos.size() - 1) viewing = photos.get(idx + 1);
		else return false;
		return true;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		if (viewing == null) scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (viewing == null) scroll.drag(dy);
	}
}

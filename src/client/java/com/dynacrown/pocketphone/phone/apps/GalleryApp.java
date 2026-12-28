package com.dynacrown.pocketphone.phone.apps;

import java.util.List;
import java.util.function.Consumer;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

public final class GalleryApp extends App {
	private static final int TW = 18;
	private static final int TH = 12;
	private static final int CELL_W = TW * 2;
	private static final int CELL_H = TH * 2;
	private static final int VW = 58;
	private static final int VH = 36;

	private final Scroller scroll = new Scroller();
	private final Consumer<String> onPick;
	private String viewing;
	private boolean confirm;

	public GalleryApp() {
		this(null);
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
		return viewing == null ? null : confirm ? "check" : "trash";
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
		if (photos.isEmpty()) {
			empty(g, "photos", "No photos yet", "Open the Camera to take one.");
			return;
		}
		int top = Phone.TOP;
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
			int[] px = phone.host.photoPixels(name, TW, TH);
			if (px != null) {
				Draw.image(g, px, TW, TH, x, y, 2);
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

	private void viewer(Gfx g, int mx, int my, List<String> photos) {
		int top = Phone.TOP;
		int x = (Phone.W - VW * 2) / 2;
		int y = top + 8;
		int[] px = phone.host.photoPixels(viewing, VW, VH);
		if (px != null) {
			Draw.image(g, px, VW, VH, x, y, 2);
		} else {
			g.fill(x, y, VW * 2, VH * 2, Theme.CARD);
			Draw.textC(g, "Loading...", Phone.W / 2, y + VH - 4, Theme.DIM);
		}
		int idx = photos.indexOf(viewing);
		y += VH * 2 + 8;
		Draw.textC(g, (idx + 1) + " of " + photos.size(), Phone.W / 2, y, Theme.SUB);
		y += 12;
		Draw.textC(g, Draw.fit(g, viewing, Phone.W - 12), Phone.W / 2, y, Theme.DIM);
		y += 14;
		int bw = (Phone.W - 14) / 2;
		if (idx > 0) {
			button(g, mx, my, 5, y, bw, 16, "Newer", Theme.CARD, Theme.TEXT, () -> viewing = photos.get(idx - 1));
		}
		if (idx < photos.size() - 1) {
			button(g, mx, my, 9 + bw, y, bw, 16, "Older", Theme.CARD, Theme.TEXT, () -> viewing = photos.get(idx + 1));
		}
		y += 20;
		String current = viewing;
		button(g, mx, my, 5, y, Phone.W - 10, 16, "Post to DynaBook", accent(), Theme.WHITE, () -> phone.launch(new ComposeApp(current)));
		y += 22;
		for (String l : Draw.wrap(g, "Full-size photos are in the pocketphone/photos folder of your game.", Phone.W - 16)) {
			Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
			y += 10;
		}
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

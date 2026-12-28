package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

public final class CameraApp extends App {
	private boolean selfie;

	@Override
	public String title() {
		return "Camera";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		g.fill(0, 0, Phone.W, Phone.H, 0xFF050607);
		// Back.
		Icons.draw(g, "back", 7, 17, Theme.WHITE);
		hit(0, 11, 24, 18, () -> {
			phone.click();
			phone.pop();
		});
		Draw.textC(g, selfie ? "SELFIE" : "PHOTO", Phone.W / 2, 17, Theme.YELLOW);

		// Viewfinder.
		int vx = 8, vy = 34, vw = Phone.W - 16, vh = 112;
		Draw.round(g, vx, vy, vw, vh, 6, 0xFF12151A);
		int c = 0xB0FFFFFF;
		int l = 9;
		g.fill(vx + 6, vy + 6, l, 1, c);
		g.fill(vx + 6, vy + 6, 1, l, c);
		g.fill(vx + vw - 6 - l, vy + 6, l, 1, c);
		g.fill(vx + vw - 7, vy + 6, 1, l, c);
		g.fill(vx + 6, vy + vh - 7, l, 1, c);
		g.fill(vx + 6, vy + vh - 6 - l, 1, l, c);
		g.fill(vx + vw - 6 - l, vy + vh - 7, l, 1, c);
		g.fill(vx + vw - 7, vy + vh - 6 - l, 1, l, c);
		int cx = Phone.W / 2, cy = vy + vh / 2;
		BigIcon.draw(g, selfie ? "person" : "camera", cx, cy - 18, 2, Theme.DIM);
		String[] lines = selfie
				? new String[] {"The phone hides and", "the camera turns", "to face you."}
				: new String[] {"The phone hides and", "captures what you", "are looking at."};
		for (int i = 0; i < lines.length; i++) {
			Draw.textC(g, lines[i], cx, cy + 6 + i * 10, Theme.SUB);
		}

		// Controls.
		int by = 178;
		List<String> photos = phone.host.photos();
		Draw.round(g, 14, by - 11, 22, 22, 5, Theme.CARD_HI);
		if (!photos.isEmpty()) {
			int[] px = phone.host.photoPixels(photos.get(0), 9, 9);
			if (px != null) Draw.image(g, px, 9, 9, 16, by - 9, 2);
		} else {
			Icons.drawC(g, "photos", 25, by, Theme.DIM);
		}
		hit(10, by - 15, 30, 30, () -> {
			phone.click();
			phone.launch(new GalleryApp());
		});

		boolean hot = over(mx, my, cx - 16, by - 16, 32, 32);
		Draw.circle(g, cx, by, 15, Theme.WHITE);
		Draw.circle(g, cx, by, 13, 0xFF050607);
		Draw.circle(g, cx, by, 11, hot ? 0xFFD8DCE4 : Theme.WHITE);
		hit(cx - 16, by - 16, 32, 32, () -> {
			phone.sound(Host.Sound.SHUTTER);
			phone.host.takePhoto(selfie);
		});

		Draw.circle(g, Phone.W - 25, by, 11, Theme.CARD_HI);
		Icons.drawC(g, "flip", Phone.W - 25, by, Theme.WHITE);
		hit(Phone.W - 40, by - 15, 30, 30, () -> {
			phone.click();
			selfie = !selfie;
		});
		Draw.textC(g, photos.size() + (photos.size() == 1 ? " photo" : " photos"), cx, by + 22, Theme.DIM);
	}
}

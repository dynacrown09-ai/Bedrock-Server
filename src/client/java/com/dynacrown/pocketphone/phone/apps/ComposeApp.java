package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Writing a new DynaBook post, optionally with a photo from the phone. */
public final class ComposeApp extends App {
	private static final int AREA_H = 64;
	private final TextField text = new TextField(Protocol.MAX_POST_TEXT, true);
	private String photo;
	private int scrollY;
	private int lastCursorY = -1;

	/** @param photo file name of a photo to attach from the start, or null */
	public ComposeApp(String photo) {
		this.photo = photo;
		text.placeholder = "What's happening?";
	}

	@Override
	public String title() {
		return "New post";
	}

	@Override
	public String usageName() {
		return "DynaBook";
	}

	@Override
	public void opened() {
		phone.focus(text);
	}

	private boolean ready() {
		return !text.text().isBlank() || photo != null;
	}

	private void send() {
		if (!ready()) return;
		if (!phone.host.serverHasMod()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("No signal");
			return;
		}
		int[] px = null;
		if (photo != null) {
			px = phone.host.photoPixels(photo, Protocol.IMG_HD_W, Protocol.IMG_HD_H);
			if (px == null) {
				phone.toast("Photo is still loading");
				return;
			}
		}
		phone.social.post(text.text().strip(), px);
		phone.pop();
		phone.toast("Posted");
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 5;
		boolean f = phone.focused(text);
		Draw.round(g, 4, y, Phone.W - 8, AREA_H, 5, Theme.CARD);
		if (f) Draw.roundOutline(g, 4, y, Phone.W - 8, AREA_H, 5, accent());
		clip(g, 4, y + 3, Phone.W - 8, AREA_H - 6);
		text.renderArea(g, 9, y + 5 - scrollY, Phone.W - 18, f, phone.ticks, Theme.TEXT);
		unclip(g);
		int cy = text.cursorY();
		if (cy != lastCursorY) {
			lastCursorY = cy;
			if (cy < scrollY) scrollY = cy;
			if (cy + TextField.LINE_H + 6 - scrollY > AREA_H - 6) scrollY = cy + TextField.LINE_H + 6 - (AREA_H - 6);
		}
		hit(4, y, Phone.W - 8, AREA_H, () -> phone.focus(text));
		y += AREA_H + 3;
		Draw.textR(g, text.text().length() + "/" + Protocol.MAX_POST_TEXT, Phone.W - 6, y, Theme.DIM);
		y += 12;

		if (photo == null) {
			boolean hot = over(mx, my, 4, y, Phone.W - 8, 18);
			Draw.round(g, 4, y, Phone.W - 8, 18, 5, hot ? Theme.CARD_HI : Theme.CARD);
			Icons.draw(g, "image", 10, y + 6, accent());
			g.text("Add a photo", 22, y + 6, Theme.TEXT);
			hit(4, y, Phone.W - 8, 18, () -> {
				phone.click();
				phone.launch(new GalleryApp(name -> photo = name));
			});
			y += 24;
		} else {
			int ix = (Phone.W - Protocol.IMG_W * 2) / 2;
			int[] px = phone.host.photoPixels(photo, Protocol.IMG_HD_W, Protocol.IMG_HD_H);
			if (px != null) {
				g.image(px, Protocol.IMG_HD_W, Protocol.IMG_HD_H, ix, y, Protocol.IMG_W * 2, Protocol.IMG_H * 2);
			} else {
				g.fill(ix, y, Protocol.IMG_W * 2, Protocol.IMG_H * 2, Theme.CARD);
				Draw.textC(g, "Loading...", Phone.W / 2, y + Protocol.IMG_H - 4, Theme.DIM);
			}
			int bx = ix + Protocol.IMG_W * 2 - 13;
			Draw.round(g, bx, y + 2, 11, 11, 5, 0xD0101216);
			Icons.draw(g, "x", bx + 3, y + 5, Theme.WHITE);
			hit(bx - 3, y - 1, 17, 17, () -> {
				phone.click();
				photo = null;
			});
			y += Protocol.IMG_H * 2 + 6;
		}

		boolean ready = ready();
		button(g, mx, my, 4, y, Phone.W - 8, 18, "Post", ready ? accent() : Theme.CARD, ready ? Theme.WHITE : Theme.DIM, this::send);
	}
}

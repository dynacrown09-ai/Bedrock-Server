package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Drive;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Dyna Drive: the notes and pictures of the owner's laptop, on the phone. A note can be read and
 * changed here and is the same note on the laptop; "+" writes a new one.
 */
public final class DriveApp extends App {
	public static final String NAME = "Dyna Drive";
	private static final int ROW = 30;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public String action() {
		return phone.drive.on() ? "plus" : null;
	}

	@Override
	public void onAction() {
		if (!phone.drive.on()) return;
		phone.launch(new DriveFileApp(new Drive.File("note", phone.drive.freeName("Phone note"), ""), true));
	}

	@Override
	public void opened() {
		phone.drive.sync();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		String err = phone.drive.error();
		if (!err.isEmpty()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast(err);
		}
		if (!phone.drive.answered()) {
			empty(g, "cloud", "Looking for your laptop", "Asking the server.");
			return;
		}
		if (!phone.drive.there()) {
			empty(g, "cloud", "No laptops here", "This server has no Dyna Laptop mod.");
			return;
		}
		if (!phone.drive.on()) {
			empty(g, "cloud", "Not shared yet", "Open Cloud on a laptop and sign in with your Dyna Cloud password. Your laptop's files then show here.");
			return;
		}
		List<Drive.File> files = phone.drive.files();
		if (files.isEmpty()) {
			empty(g, "folder", "No files", "Tap + to write a note. It is on your laptop at once.");
			return;
		}
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		scroll.content(files.size() * ROW + 6);
		clip(g, 0, top, Phone.W, h);
		int y = top + 4 - scroll.off;
		for (Drive.File f : files) {
			if (y + ROW > top && y < top + h) {
				boolean hot = over(mx, my, 5, y, Phone.W - 10, ROW - 3);
				Draw.round(g, 5, y, Phone.W - 10, ROW - 3, 5, hot ? Theme.CARD_HI : Theme.CARD);
				int side = f.side();
				if (side > 0) thumb(g, f, side, 9, y + 5);
				else g.fill(5, y + 4, 2, ROW - 11, Theme.YELLOW);
				int tx = side > 0 ? 30 : 12;
				g.text(Draw.fit(g, f.name(), Phone.W - tx - 12), tx, y + 5, Theme.TEXT);
				String about = f.note() ? f.body().strip().replace('\n', ' ') : side > 0 ? "Picture " + side + " x " + side : "Picture";
				if (f.note() && about.isEmpty()) about = "Empty note";
				g.text(Draw.fit(g, about, Phone.W - tx - 12), tx, y + 16, Theme.SUB);
				hit(5, y, Phone.W - 10, ROW - 3, () -> {
					phone.click();
					phone.launch(new DriveFileApp(f, false));
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	/** A picture of the laptop, sixteen dots across whatever its size. */
	private static void thumb(Gfx g, Drive.File f, int side, int x, int y) {
		int step = side / 16, from = f.body().indexOf(':') + 1;
		for (int r = 0; r < 16; r++) {
			for (int c = 0; c < 16; c++) {
				int end = c, ink = Character.digit(f.body().charAt(from + r * step * side + c * step), 16);
				while (end + 1 < 16 && Character.digit(f.body().charAt(from + r * step * side + (end + 1) * step), 16) == ink) end++;
				g.fill(x + c, y + r, end - c + 1, 1, Drive.COLOURS[ink & 15]);
				c = end;
			}
		}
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

package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Drive;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** One file of the laptop on the phone: a note to read and change, or a picture to look at. */
public final class DriveFileApp extends App {
	private final Drive.File file;
	private final boolean fresh;
	private final TextField text = new TextField(Protocol.DRIVE_BODY, true);
	private final Scroller scroll = new Scroller();
	private boolean deleted;
	private boolean confirm;
	private int lastCursorY = -1;

	public DriveFileApp(Drive.File file, boolean fresh) {
		this.file = file;
		this.fresh = fresh;
		text.set(file.body());
		text.placeholder = "Write something...";
	}

	@Override
	public String title() {
		return confirm ? "Delete it?" : file.name();
	}

	@Override
	public String usageName() {
		return DriveApp.NAME;
	}

	@Override
	public String action() {
		return confirm ? "check" : "trash";
	}

	@Override
	public void onAction() {
		if (!confirm) {
			confirm = true;
			return;
		}
		deleted = true;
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
		if (file.note()) phone.focus(text);
	}

	@Override
	public void closed() {
		if (deleted) {
			if (!fresh) phone.drive.delete(file.name());
			return;
		}
		if (!file.note()) return;
		String s = text.text();
		// A new note nothing was written in is not kept; one that was emptied stays, empty, as on the laptop.
		if (fresh ? !s.isBlank() : !s.equals(file.body())) phone.drive.save("note", file.name(), s);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		if (!file.note()) {
			picture(g, top);
			return;
		}
		int h = Phone.BOTTOM - top - 11;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int areaY = top + 5 - scroll.off;
		int used = text.renderArea(g, 7, areaY, Phone.W - 16, phone.focused(text), phone.ticks, Theme.TEXT);
		unclip(g);
		scroll.content(used + 12);
		int cy = text.cursorY();
		if (cy != lastCursorY) {
			lastCursorY = cy;
			if (cy - scroll.off < 0) scroll.off = cy;
			if (cy + TextField.LINE_H + 8 - scroll.off > h) scroll.off = cy + TextField.LINE_H + 8 - h;
		}
		scroll.bar(g, Phone.W);
		hit(0, top, Phone.W, h, () -> phone.focus(text));
		g.fill(0, Phone.BOTTOM - 11, Phone.W, 1, Theme.LINE);
		g.text("On your laptop", 6, Phone.BOTTOM - 8, Theme.DIM);
		Draw.textR(g, text.text().length() + "/" + Protocol.DRIVE_BODY, Phone.W - 6, Phone.BOTTOM - 8, Theme.DIM);
	}

	private void picture(Gfx g, int top) {
		int side = file.side();
		if (side == 0) {
			empty(g, "folder", "Cannot be shown", "This picture is not one the phone knows.");
			return;
		}
		int dot = 96 / side, x = (Phone.W - dot * side) / 2, y = top + 14, from = file.body().indexOf(':') + 1;
		g.fill(x - 2, y - 2, dot * side + 4, dot * side + 4, Theme.LINE);
		for (int r = 0; r < side; r++) {
			for (int c = 0; c < side; c++) {
				int end = c, ink = Character.digit(file.body().charAt(from + r * side + c), 16);
				while (end + 1 < side && Character.digit(file.body().charAt(from + r * side + end + 1), 16) == ink) end++;
				g.fill(x + c * dot, y + r * dot, (end - c + 1) * dot, dot, Drive.COLOURS[ink & 15]);
				c = end;
			}
		}
		Draw.textC(g, "Painted on your laptop", Phone.W / 2, y + dot * side + 10, Theme.SUB);
		Draw.textC(g, side + " by " + side + " dots", Phone.W / 2, y + dot * side + 21, Theme.DIM);
	}

	@Override
	public boolean key(Key k) {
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

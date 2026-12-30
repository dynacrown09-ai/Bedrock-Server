package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Recorder;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The Voice Recorder: a red button that records what the microphone hears, and below it the
 * recordings, to listen to, rename and delete.
 */
public final class RecorderApp extends App {
	public static final String NAME = "Voice Recorder";
	private static final int PANEL_H = 88, ROW = 25;
	/** The middle of the record button, the top of the list and the buttons of a row: public for the checks. */
	public static final int REC_X = Phone.W / 2, REC_Y = Phone.TOP + 62;
	public static final int LIST_TOP = Phone.TOP + PANEL_H;
	public static final int ROW_H = ROW, EDIT_X = Phone.W - 27, TRASH_X = Phone.W - 11;
	private final Scroller scroll = new Scroller();
	private String problem = "";
	private long asked = -1;

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public String action() {
		return "folder";
	}

	@Override
	public void onAction() {
		if (!phone.host.openFolder(phone.recorder.dir())) phone.toast(phone.recorder.dirText());
	}

	@Override
	public void opened() {
		phone.recorder.scan();
	}

	/** The red button. */
	public void toggle() {
		Recorder r = phone.recorder;
		if (r.recording()) {
			Recorder.Take t = r.stop();
			problem = "";
			phone.sound(Host.Sound.NOTIFY);
			phone.toast(t == null ? "Too short to keep" : "Saved");
			scroll.toTop();
		} else {
			String why = r.start();
			problem = why == null ? "" : why;
			if (why != null) phone.sound(Host.Sound.ERROR);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Recorder r = phone.recorder;
		boolean rec = r.recording();
		int top = Phone.TOP;
		g.fill(0, top, Phone.W, PANEL_H, 0xFF14171D);
		g.fill(0, top + PANEL_H - 1, Phone.W, 1, Theme.LINE);

		String time = Clip.time(r.recordedMs());
		int tw = g.textWidth(time) * 2;
		g.textScaled(time, Phone.W / 2 - tw / 2, top + 6, 2, rec ? Theme.TEXT : Theme.DIM);
		// What the microphone heard in the last seconds: one line for each tick.
		float[] shape = r.shape();
		int wx = (Phone.W - Recorder.SHAPE) / 2, wy = top + 36;
		for (int i = 0; i < shape.length; i++) {
			int h = rec ? 1 + Math.round(Math.min(1, shape[i] * 2.2f) * 9) : 1;
			g.fill(wx + i, wy - h, 1, h * 2, rec ? Theme.RED : Theme.LINE);
		}
		boolean hot = over(mx, my, REC_X - 14, REC_Y - 14, 29, 29);
		Draw.circle(g, REC_X, REC_Y, 14, hot ? 0xFFFFFFFF : 0xFFE4E7EE);
		Draw.circle(g, REC_X, REC_Y, 12, 0xFF14171D);
		if (rec) Draw.round(g, REC_X - 5, REC_Y - 5, 11, 11, 2, Theme.RED);
		else Draw.circle(g, REC_X, REC_Y, 9, Theme.RED);
		hit(REC_X - 16, REC_Y - 16, 33, 33, () -> {
			phone.click();
			toggle();
		});
		String hint = !problem.isEmpty() ? problem : rec ? "Tap to stop" : "Tap to record";
		Draw.textC(g, hint, Phone.W / 2, top + PANEL_H - 11, problem.isEmpty() ? Theme.SUB : Theme.RED);

		List<Recorder.Take> takes = r.takes();
		int h = Phone.BOTTOM - LIST_TOP;
		if (takes.isEmpty()) {
			Draw.textC(g, "No recordings yet", Phone.W / 2, LIST_TOP + 30, Theme.SUB);
			Draw.textC(g, "They are kept as .wav files", Phone.W / 2, LIST_TOP + 44, Theme.DIM);
			Draw.textC(g, "in your phone's folder.", Phone.W / 2, LIST_TOP + 54, Theme.DIM);
			return;
		}
		scroll.view(LIST_TOP, h);
		scroll.content(takes.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		long now = phone.host.nowMillis();
		for (Recorder.Take t : takes) {
			if (y + ROW > LIST_TOP && y < LIST_TOP + h) row(g, mx, my, r, t, y, now);
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private void row(Gfx g, int mx, int my, Recorder r, Recorder.Take t, int y, long now) {
		boolean on = t.file.equals(r.playing());
		boolean sounding = on && r.deck.playing();
		if (on) g.fill(0, y, Phone.W, ROW, Theme.CARD);
		Draw.circle(g, 13, y + 12, 8, on ? accent() : Theme.CARD_HI);
		Icons.drawC(g, sounding ? "pause" : "play", 13 + (sounding ? 0 : 1), y + 12, Theme.WHITE);
		g.text(Draw.fit(g, t.name, Phone.W - 62), 26, y + 4, Theme.TEXT);
		String sub = on ? Clip.time(r.deck.positionMs()) + " / " + Clip.time(t.millis) : Clip.time(t.millis) + "  " + Ui.ago(now, t.made);
		g.text(Draw.fit(g, sub, Phone.W - 62), 26, y + 14, on ? accent() : Theme.DIM);
		if (on && t.millis > 0) {
			g.fill(26, y + ROW - 2, Phone.W - 32, 1, Theme.LINE);
			g.fill(26, y + ROW - 2, (int) ((Phone.W - 32) * Math.min(t.millis, r.deck.positionMs()) / t.millis), 1, accent());
		} else {
			g.fill(26, y + ROW - 1, Phone.W - 26, 1, Theme.LINE);
		}
		hit(0, y, Phone.W - 36, ROW, () -> {
			phone.click();
			phone.recorder.play(t);
		});
		boolean hotE = over(mx, my, EDIT_X - 8, y, 16, ROW), hotT = over(mx, my, TRASH_X - 8, y, 16, ROW);
		Icons.drawC(g, "edit", EDIT_X, y + 12, hotE ? Theme.TEXT : Theme.DIM);
		boolean sure = asked == t.made && t.file.equals(askedFile);
		Icons.drawC(g, "trash", TRASH_X, y + 12, sure ? Theme.RED : hotT ? Theme.TEXT : Theme.DIM);
		hit(EDIT_X - 8, y, 16, ROW, () -> {
			phone.click();
			rename(t);
		});
		hit(TRASH_X - 8, y, 17, ROW, () -> {
			phone.click();
			delete(t);
		});
	}

	private java.nio.file.Path askedFile;

	/** Opens the screen that renames a recording. */
	public void rename(Recorder.Take t) {
		phone.launch(new NameApp("Rename", NAME, "The name of the recording, and of its file.", t.name, Recorder.NAME_MAX,
				name -> phone.recorder.rename(t, name)));
	}

	/** The bin: the first tap asks, the second deletes. */
	public void delete(Recorder.Take t) {
		if (asked == t.made && t.file.equals(askedFile)) {
			asked = -1;
			askedFile = null;
			if (phone.recorder.delete(t)) phone.toast("Deleted");
			return;
		}
		asked = t.made;
		askedFile = t.file;
		phone.toast("Tap the bin again to delete");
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

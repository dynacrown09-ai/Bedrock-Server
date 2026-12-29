package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Tok;

/**
 * DynaTok: one video at a time, playing over and over. Swipe up, scroll or press Down for the next
 * one. Under the video: like, comments, send to a friend, save to this phone.
 */
public final class TokApp extends App {
	private static final int VX = (Phone.W - Clip.W) / 2;
	private static final int VW = Clip.W;
	private static final int VH = Clip.H;
	/** Top of the video, of the row of buttons, and of the row that steps through the videos. */
	public static final int VIDEO_Y = Phone.TOP + 21;
	public static final int ACTIONS_Y = VIDEO_Y + VH + 31;
	public static final int NAV_Y = Phone.BOTTOM - 20;
	private static final int SLIDE_FRAMES = 5;

	/** A video to show first: the one a link or a notification pointed at. 0 for none. */
	private long wanted;
	/** The video on screen, by its number, so that new videos arriving do not move it away. */
	private long currentId;
	private int index;
	private boolean paused;
	private boolean confirm;
	/** Where in the video we are, in milliseconds, and when that was last worked out. */
	private long pos;
	private long at = -1;
	private int slide;
	private int slideDir;
	private long lastWheel = Long.MIN_VALUE / 2;
	private long lastDrag = Long.MIN_VALUE / 2;
	private int dragSum;
	private boolean dragStepped;

	public TokApp() {
	}

	public TokApp(long video) {
		wanted = video;
	}

	/**
	 * What a tap on a link to a video does: opens DynaTok at that video. A phone without the app is
	 * taken to the app's page in the store instead.
	 */
	public static void open(Phone phone, long video) {
		if (!phone.store.installed(Catalog.TOK) || Catalog.soon(Catalog.TOK)) {
			phone.toast("Get " + Catalog.TOK_NAME + " first");
			phone.launch(new StoreItemApp(Catalog.find(Catalog.TOK)));
			return;
		}
		if (phone.current() instanceof TokApp t) t.show(video);
		else phone.launch(new TokApp(video));
	}

	/** The author's name: as this phone knows the player, else as the server named them. */
	static String who(Phone phone, Tok.Video v) {
		String name = phone.messages.name(v.author);
		return name.equals("Unknown") && !v.name.isEmpty() ? v.name : name;
	}

	public void show(long video) {
		wanted = video;
		confirm = false;
	}

	/** The video on screen, or null. */
	public Tok.Video current() {
		List<Tok.Video> list = phone.tok.videos();
		return index >= 0 && index < list.size() && wanted == 0 ? list.get(index) : null;
	}

	public boolean paused() {
		return paused;
	}

	/** The picture being shown, counted from 0. */
	public int frame() {
		Tok.Video v = current();
		return v == null ? 0 : (int) Math.min(v.frames - 1, pos * v.fps / 1000);
	}

	private boolean mine() {
		Tok.Video v = current();
		return v != null && v.author.equals(phone.host.playerId());
	}

	@Override
	public String title() {
		return confirm ? "Delete video?" : Catalog.TOK_NAME;
	}

	@Override
	public String usageName() {
		return Catalog.TOK_NAME;
	}

	@Override
	public String action() {
		return confirm ? "check" : "plus";
	}

	@Override
	public void onAction() {
		if (confirm) {
			Tok.Video v = current();
			if (v != null && mine()) phone.tok.delete(v.id);
			confirm = false;
			return;
		}
		phone.launch(new TokPostApp());
	}

	@Override
	public String action2() {
		return !confirm && mine() ? "trash" : null;
	}

	@Override
	public void onAction2() {
		if (mine()) confirm = true;
	}

	@Override
	public boolean back() {
		if (!confirm) return false;
		confirm = false;
		return true;
	}

	@Override
	public void opened() {
		if (phone.host.serverHasMod()) phone.tok.sync();
		at = -1;
	}

	/** One video on (+1) or back (-1). */
	public void step(int by) {
		List<Tok.Video> list = phone.tok.videos();
		if (wanted != 0 || confirm || list.isEmpty()) return;
		int to = Math.max(0, Math.min(list.size() - 1, index + by));
		if (to == index) return;
		index = to;
		currentId = list.get(to).id;
		restart();
		slide = SLIDE_FRAMES;
		slideDir = by > 0 ? 1 : -1;
	}

	private void restart() {
		pos = 0;
		at = -1;
		paused = false;
	}

	public void toggle() {
		paused = !paused;
	}

	public void like() {
		Tok.Video v = current();
		if (v == null) return;
		phone.tok.like(v.id);
	}

	public void save() {
		Tok.Video v = current();
		if (v == null) return;
		String problem = phone.tok.save(v);
		if (problem != null && !problem.startsWith("Already")) phone.sound(Host.Sound.ERROR);
		phone.toast(problem != null ? problem : "Saved to Photos");
	}

	/** Finds the video to show and keeps hold of it while the list changes around it. */
	private void follow() {
		Tok tok = phone.tok;
		List<Tok.Video> list = tok.videos();
		long posted = tok.takePosted();
		if (posted != 0) wanted = posted;
		if (wanted != 0) {
			Tok.Video v = tok.find(wanted);
			if (v == null) {
				if (!tok.gone(wanted)) tok.open(wanted);
				return;
			}
			if (v.id != currentId) restart();
			currentId = v.id;
			wanted = 0;
		}
		Tok.Video cur = currentId == 0 ? null : tok.find(currentId);
		if (cur != null) {
			index = list.indexOf(cur);
		} else if (!list.isEmpty()) {
			// Nothing chosen yet, or the video on screen was deleted: the one that took its place.
			index = Math.max(0, Math.min(list.size() - 1, index));
			currentId = list.get(index).id;
			restart();
			confirm = false;
		} else {
			index = 0;
			currentId = 0;
		}
	}

	private void advance(Clip clip) {
		long now = phone.host.nowMillis();
		if (at >= 0 && !paused) {
			long step = Math.max(0, Math.min(1000, now - at));
			pos = (pos + step) % Math.max(1, clip.millis());
		}
		at = now;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!phone.host.serverHasMod()) {
			empty(g, "camera", "No signal", Catalog.TOK_NAME + " needs a server that runs the mod.");
			return;
		}
		Tok tok = phone.tok;
		follow();
		if (wanted != 0) {
			if (tok.gone(wanted)) {
				empty(g, "camera", "This video is gone", "It may have been deleted.");
				button(g, mx, my, 23, Phone.BOTTOM - 44, Phone.W - 46, 16, "Other videos", accent(), Theme.WHITE, () -> wanted = 0);
			} else {
				empty(g, "camera", "Opening video..", null);
			}
			return;
		}
		List<Tok.Video> list = tok.videos();
		if (list.isEmpty()) {
			empty(g, "camera", tok.synced() ? "No videos yet" : "Loading..", tok.synced() ? "Be the first: tap + and post one of your videos." : null);
			uploadBar(g);
			return;
		}
		Tok.Video v = list.get(index);

		int oy = slide > 0 ? slideDir * slide * 10 : 0;
		if (slide > 0) slide--;
		clip(g, 0, Phone.TOP, Phone.W, NAV_Y - 2 - Phone.TOP);

		// Who and when.
		int y = Phone.TOP + 5 + oy;
		String name = who(phone, v);
		Ui.avatar(g, phone, v.author, name, 13, y + 6, 6);
		String when = Ui.ago(phone.host.nowMillis(), v.time);
		Draw.textR(g, when, Phone.W - 8, y + 3, Theme.DIM);
		g.text(Draw.fit(g, name, Phone.W - 34 - g.textWidth(when)), 23, y + 3, Theme.TEXT);

		// The video.
		y = VIDEO_Y + oy;
		g.fill(VX - 1, y - 1, VW + 2, VH + 2, 0xFF000000);
		Clip clip = tok.clip(v);
		if (clip != null) {
			advance(clip);
			tok.watched(v);
			int f = (int) Math.min(clip.frames.size() - 1, pos * clip.fps / 1000);
			Draw.image(g, clip.frames.get(f), clip.w, clip.h, VX, y, 1);
			if (paused) {
				Draw.circle(g, Phone.W / 2, y + VH / 2, 11, 0xC0000000);
				VideoApp.playMark(g, Phone.W / 2 - 3, y + VH / 2 - 5, Theme.WHITE);
			}
			hit(VX, y - oy, VW, VH, () -> {
				phone.click();
				toggle();
			});
			g.fill(VX, y + VH + 2, VW, 2, Theme.CARD_HI);
			g.fill(VX, y + VH + 2, Math.max(1, VW * (f + 1) / clip.frames.size()), 2, accent());
			// The next one is fetched while this one plays, so that a swipe does not have to wait.
			if (index + 1 < list.size()) tok.want(list.get(index + 1));
		} else if (v.failed) {
			Draw.textC(g, "Could not load", Phone.W / 2, y + VH / 2 - 10, Theme.SUB);
			Draw.textC(g, "Tap to try again", Phone.W / 2, y + VH / 2 + 2, Theme.DIM);
			hit(VX, y - oy, VW, VH, () -> tok.retry(v));
		} else {
			tok.want(v);
			at = -1;
			Draw.textC(g, "Loading " + Math.round(v.progress() * 100) + "%", Phone.W / 2, y + VH / 2 - 8, Theme.SUB);
			g.fill(VX + 24, y + VH / 2 + 5, VW - 48, 2, Theme.CARD_HI);
			g.fill(VX + 24, y + VH / 2 + 5, Math.round((VW - 48) * v.progress()), 2, accent());
		}

		// What the author wrote: two lines at most.
		y += VH + 8;
		if (v.lines == null) v.lines = v.text.isEmpty() ? List.of() : Draw.wrap(g, v.text, Phone.W - 16);
		for (int i = 0; i < Math.min(2, v.lines.size()); i++) {
			String line = v.lines.get(i);
			if (i == 1 && v.lines.size() > 2) line = Draw.fit(g, line + " " + v.lines.get(2), Phone.W - 16);
			g.text(line, 8, y + i * 10, Theme.TEXT);
		}
		if (v.lines.isEmpty()) g.text(Clip.time(v.millis()) + " video", 8, y, Theme.DIM);

		// Like, comments, send, save.
		y = ACTIONS_Y + oy;
		int bw = 26, gap = 2, x0 = (Phone.W - 4 * bw - 3 * gap) / 2;
		action(g, mx, my, x0, y, oy, v.liked ? "heart" : "heartline", v.liked ? Theme.RED : Theme.TEXT, String.valueOf(v.likes), this::like);
		action(g, mx, my, x0 + bw + gap, y, oy, "bubble", Theme.TEXT, String.valueOf(v.commentCount), () -> phone.launch(new TokCommentsApp(v.id)));
		action(g, mx, my, x0 + 2 * (bw + gap), y, oy, "share", Theme.TEXT, "Send", () -> phone.launch(new TokShareApp(v.id)));
		action(g, mx, my, x0 + 3 * (bw + gap), y, oy, v.savedAs != null ? "check" : "down", v.savedAs != null ? Theme.GREEN : Theme.TEXT, "Save", this::save);
		Draw.textC(g, v.views + (v.views == 1 ? " view" : " views"), Phone.W / 2, y + 28, Theme.DIM);
		unclip(g);

		// Up and down through the videos.
		int ny = NAV_Y;
		nav(g, mx, my, 8, ny, false, index > 0, () -> step(-1));
		nav(g, mx, my, Phone.W - 8 - 30, ny, true, index + 1 < list.size(), () -> step(1));
		Draw.textC(g, (index + 1) + " of " + list.size(), Phone.W / 2, ny + 4, Theme.SUB);
		uploadBar(g);
	}

	/** A thin bar under the header while a video is being put up. */
	private void uploadBar(Gfx g) {
		if (phone.tok.uploading() != Tok.Up.SENDING) return;
		g.fill(0, Phone.TOP, Phone.W, 2, Theme.CARD_HI);
		g.fill(0, Phone.TOP, Math.max(2, Math.round(Phone.W * phone.tok.uploadProgress())), 2, accent());
	}

	private void action(Gfx g, int mx, int my, int x, int y, int oy, String icon, int tint, String label, Runnable run) {
		boolean hot = over(mx, my, x, y - oy, 26, 24);
		Draw.round(g, x, y, 26, 24, 5, hot ? Theme.CARD_HI : Theme.CARD);
		Icons.draw(g, icon, x + 13 - Icons.width(icon) / 2, y + 3, tint);
		Draw.textC(g, Draw.fit(g, label, 26), x + 13, y + 13, Theme.SUB);
		hit(x, y - oy, 26, 24, () -> {
			phone.click();
			run.run();
		});
	}

	private void nav(Gfx g, int mx, int my, int x, int y, boolean down, boolean on, Runnable run) {
		boolean hot = on && over(mx, my, x, y, 30, 15);
		Draw.round(g, x, y, 30, 15, 5, hot ? Theme.CARD_HI : Theme.CARD);
		int c = on ? Theme.TEXT : Theme.DIM;
		for (int i = 0; i < 4; i++) {
			int row = down ? y + 9 - i : y + 5 + i;
			g.fill(x + 15 - i - 1, row, 2 * i + 2, 1, c);
		}
		if (on) {
			hit(x, y, 30, 15, () -> {
				phone.click();
				run.run();
			});
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.DOWN || k == Key.S) step(1);
		else if (k == Key.UP || k == Key.W) step(-1);
		else if (k == Key.SPACE || k == Key.ENTER) toggle();
		else return false;
		return true;
	}

	@Override
	public boolean typed(String s) {
		// The letters that step and pause also arrive as text; they are not for anything else here.
		return true;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		long now = phone.host.nowMillis();
		if (Math.abs(now - lastWheel) < 220) return;
		lastWheel = now;
		step(amount < 0 ? 1 : -1);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		long now = phone.host.nowMillis();
		if (Math.abs(now - lastDrag) > 350) {
			dragSum = 0;
			dragStepped = false;
		}
		lastDrag = now;
		dragSum += dy;
		if (!dragStepped && Math.abs(dragSum) > 24) {
			dragStepped = true;
			step(dragSum < 0 ? 1 : -1);
		}
	}
}

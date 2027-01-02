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
 * DynaTok: one video at a time, filling the screen and playing over and over. Swipe up, scroll or
 * press Down for the next one. On the video, down its right side: like, comments, send to a
 * friend, save to this phone.
 */
public final class TokApp extends App {
	/** A place on the video; the column of buttons on its right; the row that steps through the videos. */
	public static final int VIDEO_Y = Phone.TOP + 21;
	public static final int ACTIONS_X = Phone.W - 27;
	public static final int ACTIONS_Y = 44;
	public static final int ACTION_STEP = 27;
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
	public boolean fullScreen() {
		return true;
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
	public boolean needsBack() {
		return confirm;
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

	private final com.dynacrown.pocketphone.phone.ClipSound sound = new com.dynacrown.pocketphone.phone.ClipSound();

	/** Samples of the videos' sound played so far. For the checks. */
	public long soundPlayed() {
		return sound.played();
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
			plain(g, mx, my);
			empty(g, "camera", "No signal", Catalog.TOK_NAME + " needs a server that runs the mod.");
			return;
		}
		Tok tok = phone.tok;
		follow();
		if (wanted != 0) {
			plain(g, mx, my);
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
			plain(g, mx, my);
			empty(g, "camera", tok.synced() ? "No videos yet" : "Loading..", tok.synced() ? "Be the first: tap + and post one of your videos." : null);
			uploadBar(g);
			return;
		}
		Tok.Video v = list.get(index);

		int oy = slide > 0 ? slideDir * slide * 22 : 0;
		if (slide > 0) slide--;

		// The video: all of the screen.
		g.fill(0, 0, Phone.W, Phone.H, 0xFF000000);
		Clip clip = tok.clip(v);
		int shown = 0, of = 1;
		if (clip != null) {
			advance(clip);
			tok.watched(v);
			int f = (int) Math.min(clip.frames.size() - 1, pos * clip.fps / 1000);
			shown = f + 1;
			of = clip.frames.size();
			wholeScreen(g, clip.frames.get(f), clip.w, clip.h, oy);
			sound.at(phone, clip, pos, !paused && slide == 0);
			hit(0, Phone.TOP, Phone.W, Phone.BOTTOM - Phone.TOP, () -> {
				phone.click();
				toggle();
			});
			if (paused) {
				Draw.circle(g, Phone.W / 2, Phone.H / 2 - 10, 13, 0xC0000000);
				VideoApp.playMark(g, Phone.W / 2 - 3, Phone.H / 2 - 15, Theme.WHITE);
			}
			// The next one is fetched while this one plays, so that a swipe does not have to wait.
			if (index + 1 < list.size()) tok.want(list.get(index + 1));
		} else if (v.failed) {
			Draw.textC(g, "Could not load", Phone.W / 2, Phone.H / 2 - 20, Theme.SUB);
			Draw.textC(g, "Tap to try again", Phone.W / 2, Phone.H / 2 - 8, Theme.DIM);
			hit(0, Phone.TOP, Phone.W, Phone.BOTTOM - Phone.TOP, () -> tok.retry(v));
		} else {
			tok.want(v);
			at = -1;
			Draw.textC(g, "Loading " + Math.round(v.progress() * 100) + "%", Phone.W / 2, Phone.H / 2 - 18, Theme.SUB);
			g.fill(30, Phone.H / 2 - 5, Phone.W - 60, 2, Theme.CARD_HI);
			g.fill(30, Phone.H / 2 - 5, Math.round((Phone.W - 60) * v.progress()), 2, accent());
		}

		// Above the video: the way back, posting, and which one of how many this is.
		overlayBar(g, mx, my);
		Draw.textC(g, confirm ? "Delete video?" : (index + 1) + " of " + list.size(), Phone.W / 2, Phone.STATUS_H + 4, confirm ? Theme.YELLOW : Theme.WHITE);

		// Below it: who, when, and what the author wrote (two lines at most).
		g.gradient(0, Phone.BOTTOM - 80, Phone.W, Phone.H - Phone.BOTTOM + 80, 0x00000000, 0xD0000000);
		int room = Phone.W - 16;
		if (v.lines == null || v.linesFor != room) {
			v.lines = v.text.isEmpty() ? List.of() : Draw.wrap(g, v.text, room);
			v.linesFor = room;
		}
		int lines = Math.min(2, v.lines.size());
		int y = NAV_Y - 7 - 10 * Math.max(1, lines) - 14;
		String name = who(phone, v);
		Ui.avatar(g, phone, v.author, name, 13, y + 6, 6);
		String when = Ui.ago(phone.host.nowMillis(), v.time);
		g.text(Draw.fit(g, name, room - 22 - g.textWidth(when)), 23, y + 2, Theme.WHITE);
		g.text(when, 23 + g.textWidth(Draw.fit(g, name, room - 22 - g.textWidth(when))) + 5, y + 2, 0xFFB8BEC8);
		y += 15;
		for (int i = 0; i < lines; i++) {
			String line = v.lines.get(i);
			if (i == 1 && v.lines.size() > 2) line = Draw.fit(g, line + " " + v.lines.get(2), room);
			g.text(line, 8, y + i * 10, Theme.WHITE);
		}
		if (v.lines.isEmpty()) g.text(Clip.time(v.millis()) + " video", 8, y, 0xFFB8BEC8);

		// Down the right side: like, comments, send, save.
		action(g, mx, my, 0, v.liked ? "heart" : "heartline", v.liked ? Theme.RED : Theme.WHITE, String.valueOf(v.likes), this::like);
		action(g, mx, my, 1, "bubble", Theme.WHITE, String.valueOf(v.commentCount), () -> phone.launch(new TokCommentsApp(v.id)));
		action(g, mx, my, 2, "share", Theme.WHITE, null, () -> phone.launch(new TokShareApp(v.id)));
		action(g, mx, my, 3, v.savedAs != null ? "check" : "down", v.savedAs != null ? Theme.GREEN : Theme.WHITE, null, this::save);

		// Up and down through the videos.
		int ny = NAV_Y;
		nav(g, mx, my, 8, ny, false, index > 0, () -> step(-1));
		nav(g, mx, my, Phone.W - 8 - 30, ny, true, index + 1 < list.size(), () -> step(1));
		Draw.textC(g, v.views + (v.views == 1 ? " view" : " views"), Phone.W / 2, ny + 4, 0xFFD0D4DC);
		// How far the video is.
		g.fill(0, Phone.BOTTOM - 3, Phone.W, 2, 0x50FFFFFF);
		if (clip != null) g.fill(0, Phone.BOTTOM - 3, Math.max(1, Phone.W * shown / of), 2, Theme.WHITE);
		uploadBar(g);
	}

	/** The screen while there is no video to fill it. */
	private void plain(Gfx g, int mx, int my) {
		g.fill(0, 0, Phone.W, Phone.H, Theme.BG);
		overlayBar(g, mx, my);
		Draw.textC(g, Catalog.TOK_NAME, Phone.W / 2, Phone.STATUS_H + 4, Theme.TEXT);
	}

	/** A thin bar under the top row while a video is being put up. */
	private void uploadBar(Gfx g) {
		if (phone.tok.uploading() != Tok.Up.SENDING) return;
		g.fill(0, Phone.TOP, Phone.W, 2, Theme.CARD_HI);
		g.fill(0, Phone.TOP, Math.max(2, Math.round(Phone.W * phone.tok.uploadProgress())), 2, accent());
	}

	private void action(Gfx g, int mx, int my, int i, String icon, int tint, String label, Runnable run) {
		int x = ACTIONS_X, y = ACTIONS_Y + i * ACTION_STEP;
		boolean hot = over(mx, my, x, y, 22, 24);
		Draw.round(g, x, y, 22, 24, 6, hot ? 0xB0303640 : 0x80101216);
		// A count stands under its sign; a sign without one sits in the middle.
		Icons.draw(g, icon, x + 11 - Icons.width(icon) / 2, y + (label == null ? 8 : 3), tint);
		if (label != null) Draw.textC(g, Draw.fit(g, label, 22), x + 11, y + 14, Theme.WHITE);
		hit(x, y, 22, 24, () -> {
			phone.click();
			run.run();
		});
	}

	private void nav(Gfx g, int mx, int my, int x, int y, boolean down, boolean on, Runnable run) {
		boolean hot = on && over(mx, my, x, y, 30, 15);
		Draw.round(g, x, y, 30, 15, 5, hot ? 0xB0303640 : 0x80101216);
		int c = on ? Theme.WHITE : 0xFF707684;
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

package com.dynacrown.pocketphone.phone;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone's photos and videos as a page of the Dyna Laptop's browser: a list on the left, the
 * one that is looked at large on the right. It is laid out for a screen that lies on its side, so
 * it is no app of the phone; it reads the same photos and videos as the phone's Photos app does.
 *
 * <p>Places are counted in the laptop's pixels, from the page's top left corner.
 */
public final class DeskPhotos {
	private static final int TW = 36, TH = 24, GAP = 3, TABS = 15, BAR = 13;
	/** The list is two pictures wide. */
	public static final int LIST_W = 2 * TW + 3 * GAP + 3;
	private static final int PANEL = 0xFF14171D, PAGE = 0xFF0B0D11;

	private final Phone phone;
	private boolean videos;
	private String photo, video;
	private Clip clip;
	private String clipName;
	private boolean paused, silent, failed;
	private long pos, at = -1;
	private int off, listH, w, h, rows;
	private final ClipSound sound = new ClipSound();
	private final Map<String, int[]> thumbs = new HashMap<>();
	private final List<Object[]> hits = new ArrayList<>();
	private List<String> names = List.of();

	public DeskPhotos(Phone phone) {
		this.phone = phone;
	}

	private void hit(int x, int y, int w, int h, Runnable run) {
		hits.add(new Object[] {x, y, w, h, run});
	}

	private static boolean over(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	private List<String> list() {
		return videos ? Clip.list(Clip.dir(phone.host)) : phone.host.photos();
	}

	/** The one that is looked at: the chosen one while it is there, else the newest. */
	private String chosen() {
		String want = videos ? video : photo;
		if (want != null && names.contains(want)) return want;
		return names.isEmpty() ? null : names.get(0);
	}

	private void choose(String name) {
		if (videos) {
			video = name;
			paused = false;
			pos = 0;
			at = -1;
		} else {
			photo = name;
		}
	}

	private void tab(boolean toVideos) {
		if (videos == toVideos) return;
		videos = toVideos;
		off = 0;
		quiet();
	}

	private void quiet() {
		sound.at(phone, null, 0, false);
		at = -1;
	}

	/** The page left the screen: no video goes on sounding. */
	public void closed() {
		quiet();
		paused = true;
	}

	/** The page came onto the screen. */
	public void opened() {
		paused = false;
		at = -1;
	}

	public void render(Gfx g, int w, int h, int mx, int my) {
		this.w = w;
		this.h = h;
		hits.clear();
		names = list();
		g.fill(0, 0, w, h, PAGE);
		g.fill(0, 0, LIST_W, h, PANEL);

		// Photos or videos.
		int tw = (LIST_W - 4) / 2;
		for (int i = 0; i < 2; i++) {
			int x = 2 + i * tw;
			boolean on = videos == (i == 1);
			if (on) Draw.round(g, x, 2, tw - 1, TABS - 4, 3, phone.accent());
			else if (over(mx, my, x, 0, tw, TABS)) Draw.round(g, x, 2, tw - 1, TABS - 4, 3, Theme.CARD_HI);
			Draw.textC(g, i == 0 ? "Photos" : "Videos", x + tw / 2, 4, on ? Theme.WHITE : Theme.SUB);
			boolean want = i == 1;
			hit(x, 0, tw, TABS, () -> tab(want));
		}

		String now = chosen();
		listH = h - TABS;
		rows = (names.size() + 1) / 2;
		int content = rows * (TH + GAP) + GAP;
		off = Math.max(0, Math.min(off, content - listH));
		g.pushClip(0, TABS, LIST_W, listH);
		Path dir = videos ? Clip.dir(phone.host) : null;
		for (int i = 0; i < names.size(); i++) {
			int x = GAP + (i % 2) * (TW + GAP), y = TABS + GAP + (i / 2) * (TH + GAP) - off;
			if (y + TH <= TABS || y >= h) continue;
			String name = names.get(i);
			int[] px = videos ? thumb(dir, name) : phone.host.photoPixels(name, TW * 2, TH * 2);
			if (px != null) g.image(px, TW * 2, TH * 2, x, y, TW, TH);
			else g.fill(x, y, TW, TH, Theme.CARD);
			if (name.equals(now)) Draw.roundOutline(g, x - 1, y - 1, TW + 2, TH + 2, 0, phone.accent());
			else if (over(mx, my, x, y, TW, TH) && my >= TABS) Draw.roundOutline(g, x - 1, y - 1, TW + 2, TH + 2, 0, Theme.WHITE);
			int top = Math.max(y, TABS), bottom = Math.min(y + TH, h);
			hit(x, top, TW, bottom - top, () -> choose(name));
		}
		g.popClip();
		if (content > listH) {
			int bar = Math.max(8, listH * listH / content);
			g.fill(LIST_W - 2, TABS + (listH - bar) * off / Math.max(1, content - listH), 2, bar, Theme.DIM);
		}

		int vx = LIST_W, vw = w - LIST_W;
		if (now == null) {
			Draw.textC(g, videos ? "No videos yet" : "No photos yet", vx + vw / 2, h / 2 - 10, Theme.TEXT);
			Draw.textC(g, videos ? "Film one with your phone's Camera." : "Take one with your phone's Camera.", vx + vw / 2, h / 2 + 2, Theme.SUB);
			quiet();
			return;
		}
		int idx = names.indexOf(now);
		if (videos) film(g, now, vx, vw, mx, my);
		else picture(g, now, vx, vw);

		// Below: which one it is, and the way to its neighbours.
		int by = h - BAR;
		g.fill(vx, by, vw, BAR, PANEL);
		String label = (idx + 1) + " of " + names.size();
		if (videos && clip != null) label += "   " + Clip.time(pos) + " / " + Clip.time(clip.millis());
		Draw.textC(g, label, vx + vw / 2, by + 3, Theme.SUB);
		if (idx > 0) step(g, mx, my, vx + 2, by, "<", names.get(idx - 1));
		if (idx < names.size() - 1) step(g, mx, my, vx + vw - 16, by, ">", names.get(idx + 1));
	}

	private void step(Gfx g, int mx, int my, int x, int y, String sign, String to) {
		boolean hot = over(mx, my, x, y, 14, BAR);
		Draw.round(g, x, y + 1, 14, BAR - 2, 3, hot ? Theme.CARD_HI : Theme.CARD);
		Draw.textC(g, sign, x + 7, y + 3, Theme.TEXT);
		hit(x, y, 14, BAR, () -> choose(to));
	}

	private int[] thumb(Path dir, String name) {
		if (!thumbs.containsKey(name)) {
			if (thumbs.size() > 120) thumbs.clear();
			Clip c = Clip.load(dir, name, 1);
			thumbs.put(name, c == null || c.frames.isEmpty() ? null : Clip.cut(c.frames.get(0), c.w, c.h, TW * 2, TH * 2));
		}
		return thumbs.get(name);
	}

	/** A photo: all of it, as large as the page allows. */
	private void picture(Gfx g, String name, int vx, int vw) {
		quiet();
		boolean wide = phone.host.photoWide(name);
		int pw = wide ? 480 : 270, ph = wide ? 270 : 480;
		int[] px = phone.host.photoPixels(name, pw, ph);
		int[] r = Clip.fit(pw, ph, vx + 2, 2, vw - 4, h - BAR - 4);
		if (px != null) g.image(px, pw, ph, r[0], r[1], r[2], r[3]);
		else Draw.textC(g, "Loading...", vx + vw / 2, h / 2 - 4, Theme.DIM);
	}

	/** A video: it plays, over and over; a click stops it and lets it go on. */
	private void film(Gfx g, String name, int vx, int vw, int mx, int my) {
		if (!name.equals(clipName)) {
			clipName = name;
			clip = Clip.load(Clip.dir(phone.host), name);
			failed = clip == null || clip.frames.isEmpty();
			pos = 0;
			at = -1;
		}
		if (failed) {
			quiet();
			Draw.textC(g, "Cannot play this video", vx + vw / 2, h / 2 - 10, Theme.TEXT);
			Draw.textC(g, "The file is missing or damaged.", vx + vw / 2, h / 2 + 2, Theme.SUB);
			return;
		}
		long now = phone.host.nowMillis();
		if (at >= 0 && !paused) pos = (pos + Math.max(0, Math.min(1000, now - at))) % Math.max(1, clip.millis());
		at = now;
		sound.at(phone, clip, pos, !paused && !silent);
		int frame = (int) Math.min(clip.frames.size() - 1, pos * clip.fps / 1000);
		int[] r = Clip.fit(clip.w, clip.h, vx + 2, 2, vw - 4, h - BAR - 6);
		g.image(clip.frames.get(frame), clip.w, clip.h, r[0], r[1], r[2], r[3]);
		hit(vx, 0, vw, h - BAR - 2, () -> paused = !paused);
		int cx = vx + vw / 2, cy = (h - BAR) / 2;
		if (paused) {
			Draw.circle(g, cx, cy, 11, 0xC0000000);
			for (int i = 0; i < 5; i++) g.fill(cx - 2 + i, cy - 5 + i, 1, 10 - 2 * i, Theme.WHITE);
		}
		// How far it is.
		g.fill(vx, h - BAR - 2, vw, 2, 0xFF2B303B);
		g.fill(vx, h - BAR - 2, Math.max(1, vw * (frame + 1) / clip.frames.size()), 2, phone.accent());
		if (clip.hasSound()) {
			int sx = vx + vw - 34, sy = h - BAR;
			boolean hot = over(mx, my, sx, sy, 16, BAR);
			Draw.round(g, sx, sy + 1, 16, BAR - 2, 3, silent ? Theme.WHITE : hot ? Theme.CARD_HI : Theme.CARD);
			Icons.drawC(g, "speaker", sx + 8, sy + BAR / 2, silent ? 0xFF14161B : Theme.WHITE);
			if (silent) g.fill(sx + 2, sy + BAR / 2, 12, 1, Theme.RED);
			hit(sx, sy, 16, BAR, () -> silent = !silent);
		}
	}

	private int downX = -1, downY = -1;

	public void down(int x, int y) {
		downX = x;
		downY = y;
	}

	/** A click is the mouse going down and up at one place: the last thing drawn there takes it. */
	public void up(int x, int y) {
		if (downX < 0 || Math.abs(x - downX) > 3 || Math.abs(y - downY) > 3) {
			downX = -1;
			return;
		}
		downX = -1;
		for (int i = hits.size() - 1; i >= 0; i--) {
			Object[] r = hits.get(i);
			if (over(x, y, (Integer) r[0], (Integer) r[1], (Integer) r[2], (Integer) r[3])) {
				phone.click();
				((Runnable) r[4]).run();
				return;
			}
		}
	}

	public void scroll(int x, int y, double lines) {
		if (x < LIST_W) off = Math.max(0, off - (int) Math.round(lines * 9));
	}

	/** Left and right, up and down go through the list; the tab key changes between photos and videos; space stops and starts a video; M silences it. */
	public boolean key(Key k) {
		int idx = names.indexOf(chosen());
		switch (k) {
			case LEFT, UP -> {
				if (idx > 0) choose(names.get(idx - 1));
				return true;
			}
			case RIGHT, DOWN -> {
				if (idx >= 0 && idx < names.size() - 1) choose(names.get(idx + 1));
				return true;
			}
			case TAB -> {
				tab(!videos);
				return true;
			}
			case SPACE, ENTER -> {
				if (!videos) return false;
				paused = !paused;
				return true;
			}
			case M -> {
				if (!videos) return false;
				silent = !silent;
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	/** For the checks: what the page shows. */
	public String state() {
		String now = chosen();
		return "tab=" + (videos ? "videos" : "photos") + " count=" + names.size() + " at=" + (now == null ? -1 : names.indexOf(now)) + " shown=" + (now == null ? "" : now)
				+ (videos ? " paused=" + paused + " silent=" + silent + " ms=" + pos : "");
	}

	/** Where the tab of the videos (or of the photos) is, and the first pictures of the list: for the checks. */
	public static int[] tabAt(boolean videos) {
		int tw = (LIST_W - 4) / 2;
		return new int[] {2 + (videos ? tw : 0) + tw / 2, TABS / 2};
	}

	public static int[] cellAt(int i) {
		return new int[] {GAP + (i % 2) * (TW + GAP) + TW / 2, TABS + GAP + (i / 2) * (TH + GAP) + TH / 2};
	}
}

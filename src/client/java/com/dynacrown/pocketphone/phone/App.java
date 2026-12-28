package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;

/**
 * One screen of the phone. Screens are drawn every frame; while drawing they register the
 * rectangles that react to taps with {@link #hit}, so layout and behaviour stay in one place.
 */
public abstract class App {
	private record Hit(int x, int y, int w, int h, Runnable action) {
	}

	protected Phone phone;
	private final List<Hit> hits = new ArrayList<>();
	private final List<int[]> clips = new ArrayList<>();

	final void attach(Phone p) {
		this.phone = p;
	}

	public abstract String title();

	/** The app this screen belongs to, as Screen Time lists it. Screens of one app share a name. */
	public String usageName() {
		return title();
	}

	/** Icon name for the button at the right of the header, or null for none. */
	public String action() {
		return null;
	}

	public void onAction() {
	}

	/** Icon name for a second header button, left of {@link #action()}, or null for none. */
	public String action2() {
		return null;
	}

	public void onAction2() {
	}

	/** Full-screen apps draw everything themselves (no header bar). */
	public boolean fullScreen() {
		return false;
	}

	public void opened() {
	}

	public void closed() {
	}

	public void tick() {
	}

	/** Draws the content area: y from {@link Phone#TOP} to {@link Phone#BOTTOM}. */
	public abstract void render(Gfx g, int mx, int my);

	/** Called for back/escape. Return true when the app handled it itself. */
	public boolean back() {
		return false;
	}

	public void scroll(int x, int y, double amount) {
	}

	public void drag(int x, int y, int dx, int dy) {
	}

	/** Keys not consumed by a focused text field. */
	public boolean key(Key k) {
		return false;
	}

	/** A key was let go. Only games care. */
	public void keyUp(Key k) {
	}

	/** Characters typed while no text field has focus. */
	public boolean typed(String s) {
		return false;
	}

	// ---------------------------------------------------------------- helpers for subclasses

	protected final void clip(Gfx g, int x, int y, int w, int h) {
		g.pushClip(x, y, w, h);
		clips.add(new int[] {x, y, w, h});
	}

	protected final void unclip(Gfx g) {
		g.popClip();
		if (!clips.isEmpty()) clips.remove(clips.size() - 1);
	}

	/** Registers a tappable rectangle. Parts outside the current clip are ignored. */
	protected final void hit(int x, int y, int w, int h, Runnable action) {
		for (int[] c : clips) {
			int x2 = Math.min(x + w, c[0] + c[2]);
			int y2 = Math.min(y + h, c[1] + c[3]);
			x = Math.max(x, c[0]);
			y = Math.max(y, c[1]);
			w = x2 - x;
			h = y2 - y;
		}
		if (w > 0 && h > 0) hits.add(new Hit(x, y, w, h, action));
	}

	protected static boolean over(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	protected final int accent() {
		return phone.accent();
	}

	final void beginFrame() {
		hits.clear();
		clips.clear();
	}

	/** Runs the top-most hit under the point. */
	final boolean tap(int x, int y) {
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (x >= h.x && y >= h.y && x < h.x + h.w && y < h.y + h.h) {
				h.action.run();
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- common widgets

	/** Rounded button with centred label. */
	protected final void button(Gfx g, int mx, int my, int x, int y, int w, int h, String label, int bg, int fg, Runnable action) {
		boolean hot = over(mx, my, x, y, w, h);
		Draw.round(g, x, y, w, h, 4, hot ? Draw.lighten(bg, 0.12f) : bg);
		Draw.textC(g, Draw.fit(g, label, w - 4), x + w / 2, y + (h - Gfx.FONT_H) / 2 + 1, fg);
		hit(x, y, w, h, () -> {
			phone.click();
			action.run();
		});
	}

	/** Centred two-line message for empty lists. */
	protected final void empty(Gfx g, String icon, String line1, String line2) {
		int cy = (Phone.TOP + Phone.BOTTOM) / 2 - 16;
		Icons.drawC(g, icon, Phone.W / 2, cy, Theme.DIM);
		Draw.textC(g, line1, Phone.W / 2, cy + 14, Theme.SUB);
		if (line2 != null) {
			int y = cy + 26;
			for (String l : Draw.wrap(g, line2, Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
				y += 10;
			}
		}
	}
}

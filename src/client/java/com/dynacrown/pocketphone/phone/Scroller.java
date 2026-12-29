package com.dynacrown.pocketphone.phone;

/** Vertical scroll state for a list: supports dragging (touch style) and the mouse wheel. */
public final class Scroller {
	/**
	 * Whether lists glide: a turn of the wheel is travelled over a few pictures instead of in one
	 * jump, and a list that is let go while moving runs on and slows down. The phone sets this with
	 * every picture; it is off where a picture has to be the same every time.
	 */
	public static boolean live;
	/** Whether a finger (the mouse button) is down. A list does not run on under a finger. */
	public static boolean held;

	public int off;
	private int max;
	private int viewY;
	private int viewH;
	private boolean stickToEnd;
	/** Where the list is, finer than a pixel; where the wheel wants it; and how fast it runs on, in pixels a second. */
	private double pos, goal, speed;
	private int offSeen;
	private long at, draggedAt;

	public void view(int y, int h) {
		viewY = y;
		viewH = h;
	}

	/** Call once per frame with the total height of the content. */
	public void content(int contentH) {
		max = Math.max(0, contentH - viewH);
		if (stickToEnd) {
			off = max;
			stickToEnd = false;
		}
		if (live) glide();
		clamp();
		offSeen = off;
	}

	/** Moves the list on by the time that has passed since the last picture. */
	private void glide() {
		long now = System.nanoTime();
		double dt = Math.min(0.05, (now - at) / 1e9);
		at = now;
		// Somebody put the list somewhere by hand: that is where it is.
		if (off != offSeen) {
			pos = goal = off;
			speed = 0;
			return;
		}
		if (held) {
			// A finger on a list that runs stops it.
			if (running) speed = 0;
			goal = pos;
			return;
		}
		if (speed != 0) {
			// Just let go: it runs on only if it was still moving a moment ago.
			if (!running && now - draggedAt > 120_000_000L) speed = 0;
			running = true;
			pos += speed * dt;
			speed *= Math.exp(-dt * 4.5);
			if (Math.abs(speed) < 12 || pos <= 0 || pos >= max) speed = 0;
			goal = pos;
		} else if (goal != pos) {
			pos += (goal - pos) * (1 - Math.exp(-dt * 20));
			if (Math.abs(goal - pos) < 0.5) pos = goal;
		}
		off = (int) Math.round(pos);
	}

	private boolean running;

	public void drag(int dy) {
		off -= dy;
		clamp();
		if (!live) return;
		long now = System.nanoTime();
		double dt = Math.max(0.004, Math.min(0.1, (now - draggedAt) / 1e9));
		// The speed of the last few moves: what the list keeps when it is let go.
		speed = draggedAt == 0 || now - draggedAt > 100_000_000L ? -dy / dt * 0.5 : speed * 0.6 + -dy / dt * 0.4;
		draggedAt = now;
		running = false;
		pos = goal = offSeen = off;
	}

	public void wheel(double amount) {
		if (!live) {
			off -= (int) Math.round(amount * 16);
			clamp();
			return;
		}
		if (off != offSeen) pos = goal = off;
		speed = 0;
		goal = Math.max(0, Math.min(max, goal - amount * 16));
	}

	/** Jumps to the bottom the next time the content height is known. */
	public void toEnd() {
		stickToEnd = true;
	}

	public void toTop() {
		off = 0;
		pos = goal = speed = 0;
	}

	public boolean atEnd() {
		return off >= max - 2;
	}

	private void clamp() {
		if (off > max) off = max;
		if (off < 0) off = 0;
		if (pos > max) pos = max;
		if (pos < 0) pos = 0;
		if (goal > max) goal = max;
		if (goal < 0) goal = 0;
	}

	/** Thin position indicator on the right edge; drawn only when the content overflows. */
	public void bar(Gfx g, int right) {
		if (max <= 0 || viewH <= 0) return;
		int total = max + viewH;
		int len = Math.max(8, viewH * viewH / total);
		int pos = viewY + (viewH - len) * off / max;
		g.fill(right - 2, pos, 2, len, 0x66FFFFFF);
	}
}

package com.dynacrown.pocketphone.phone;

/** Vertical scroll state for a list: supports dragging (touch style) and the mouse wheel. */
public final class Scroller {
	public int off;
	private int max;
	private int viewY;
	private int viewH;
	private boolean stickToEnd;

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
		clamp();
	}

	public void drag(int dy) {
		off -= dy;
		clamp();
	}

	public void wheel(double amount) {
		off -= (int) Math.round(amount * 16);
		clamp();
	}

	/** Jumps to the bottom the next time the content height is known. */
	public void toEnd() {
		stickToEnd = true;
	}

	public void toTop() {
		off = 0;
	}

	public boolean atEnd() {
		return off >= max - 2;
	}

	private void clamp() {
		if (off > max) off = max;
		if (off < 0) off = 0;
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

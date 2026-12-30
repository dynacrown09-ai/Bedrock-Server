package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.phone.Gfx;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The phone's drawing surface in the game: every call becomes one of the game's own, at once.
 *
 * <p>The game sorts what a screen draws into layers, and for every new rectangle looks through
 * the ones already there for one it lies on. A phone screen is thousands of small rectangles, so
 * that search is cut short here: every few dozen, and whenever a rectangle follows text (which
 * the game would otherwise draw above it), a new stratum is begun. Strata are drawn in order.
 */
final class McGfx implements Gfx {
	private static final int PER_STRATUM = 48;

	private GuiGraphicsExtractor g;
	private Font font;
	/** Real pixels for each pixel the phone counts with: how fine a picture can be shown. */
	private int fine = 1;
	private int inStratum;
	private boolean afterText;
	/** Rectangles and texts of the picture being drawn, and of the one before. */
	private int count, lastCount;

	void begin(GuiGraphicsExtractor g, Font font, int fine) {
		this.g = g;
		this.font = font;
		this.fine = Math.max(1, fine);
		McTex.frame();
		inStratum = 0;
		afterText = false;
		count = 0;
		g.nextStratum();
	}

	int shapes() {
		return lastCount;
	}

	void end() {
		lastCount = count;
		g.nextStratum();
		g = null;
	}

	private void shape() {
		count++;
		if (afterText || ++inStratum > PER_STRATUM) {
			g.nextStratum();
			inStratum = 1;
			afterText = false;
		}
	}

	@Override
	public void fill(int x, int y, int w, int h, int argb) {
		if (w <= 0 || h <= 0 || argb >>> 24 == 0) return;
		shape();
		g.fill(x, y, x + w, y + h, argb);
	}

	@Override
	public void gradient(int x, int y, int w, int h, int topArgb, int bottomArgb) {
		if (w <= 0 || h <= 0) return;
		shape();
		g.fillGradient(x, y, x + w, y + h, topArgb, bottomArgb);
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty() || argb >>> 24 == 0) return;
		g.text(font, s, x, y, argb, false);
		count++;
		afterText = true;
	}

	@Override
	public void textScaled(String s, int x, int y, int scale, int argb) {
		if (s == null || s.isEmpty() || argb >>> 24 == 0) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.text(font, s, 0, 0, argb, false);
		g.pose().popMatrix();
		count++;
		afterText = true;
	}

	@Override
	public int textWidth(String s) {
		return s == null || s.isEmpty() ? 0 : font.width(s);
	}

	/**
	 * A large picture is handed to the graphics card whole, with every pixel it has ({@link McTex}).
	 * A small one, and any picture where that does not work, is drawn as runs of one colour: as many
	 * of its pixels as the screen has room for, and for a large picture at most two for each pixel
	 * the phone counts, each way, so that it stays a number of shapes the game can take.
	 */
	@Override
	public void image(int[] px, int w, int h, int x, int y, int dw, int dh) {
		if (px == null || w <= 0 || h <= 0 || px.length < w * h || dw <= 0 || dh <= 0) return;
		if (w * h >= McTex.MIN_PIXELS && McTex.on()) {
			shape();
			if (McTex.draw(g, px, w, h, x, y, dw, dh)) {
				// What comes next lies over the picture.
				afterText = true;
				return;
			}
		}
		int f = Math.max(1, Math.min(fine, Math.min(w / dw, h / dh)));
		if (dw * dh >= McTex.MIN_PIXELS) f = Math.min(f, 2);
		int cols = dw * f, rows = dh * f;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		if (dw > w || dh > h) {
			// Shown larger than it is (the dimmed picture behind a call that fills the window): coarse will do.
			cols = Math.min(w, 63);
			rows = Math.min(h, 112);
			g.pose().scale(dw / (float) cols, dh / (float) rows);
		} else if (f > 1) {
			g.pose().scale(1f / f, 1f / f);
		}
		for (int row = 0; row < rows; row++) {
			int from = (row * h / rows) * w;
			int start = 0, cur = px[from];
			for (int col = 1; col <= cols; col++) {
				boolean end = col == cols;
				int c = end ? 0 : px[from + col * w / cols];
				if (end || c != cur) {
					shape();
					g.fill(start, row, col, row + 1, cur | 0xFF000000);
					start = col;
					cur = c;
				}
			}
		}
		g.pose().popMatrix();
	}

	/** The game's own picture of an item. */
	@Override
	public boolean item(String item, int x, int y, int size) {
		try {
			net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(item);
			if (key == null || size <= 0) return false;
			net.minecraft.world.item.Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(key);
			net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(it);
			if (stack.isEmpty()) return false;
			shape();
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			if (size != 16) g.pose().scale(size / 16f, size / 16f);
			g.item(stack, 0, 0);
			g.pose().popMatrix();
			// What is drawn next goes over the item, not under it.
			afterText = true;
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	@Override
	public void pushClip(int x, int y, int w, int h) {
		g.enableScissor(x, y, x + Math.max(0, w), y + Math.max(0, h));
	}

	@Override
	public void popClip() {
		g.disableScissor();
	}
}

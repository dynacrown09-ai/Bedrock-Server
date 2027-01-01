package com.dynacrown.dynalaptop.client;

import com.dynacrown.dynalaptop.ui.Surface;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The laptop screen's drawing in the game: every call becomes one of the game's own.
 *
 * <p>The game draws the text of a layer above its rectangles whatever their order, so a rectangle
 * that follows text begins a new layer; and a layer holds only so many rectangles.
 */
final class McSurface implements Surface {
	private static final int PER_LAYER = 48;
	private GuiGraphicsExtractor g;
	private Font font;
	private boolean afterText;
	private int inLayer;

	void begin(GuiGraphicsExtractor g, Font font) {
		this.g = g;
		this.font = font;
		afterText = false;
		inLayer = 0;
		g.nextStratum();
	}

	void end() {
		g.nextStratum();
		g = null;
	}

	/** What the game gave to draw with, for a guest that draws with the game itself. */
	GuiGraphicsExtractor graphics() {
		return g;
	}

	/** A guest drew in layers of its own: what comes next lies above them. */
	void broke() {
		g.nextStratum();
		afterText = false;
		inLayer = 0;
	}

	@Override
	public void fill(int x, int y, int w, int h, int argb) {
		if (w <= 0 || h <= 0 || argb >>> 24 == 0) return;
		if (afterText || ++inLayer > PER_LAYER) {
			g.nextStratum();
			afterText = false;
			inLayer = 1;
		}
		g.fill(x, y, x + w, y + h, argb);
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty()) return;
		g.text(font, s, x, y, argb, false);
		afterText = true;
	}

	@Override
	public int textWidth(String s) {
		return s == null || s.isEmpty() ? 0 : font.width(s);
	}
}

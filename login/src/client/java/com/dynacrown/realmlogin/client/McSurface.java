package com.dynacrown.realmlogin.client;

import com.dynacrown.realmlogin.RealmLogin;
import com.dynacrown.realmlogin.ui.Surface;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * The sign-in screen's drawing in the game: every call becomes one of the game's own.
 *
 * <p>The game draws the text of a layer above its rectangles whatever their order, so a rectangle
 * that follows text begins a new layer; the picture has one to itself.
 */
final class McSurface implements Surface {
	static final Identifier ART = RealmLogin.id("textures/gui/background.png");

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

	@Override
	public void art(int w, int h) {
		float[] part = Surface.cover(w, h);
		g.blit(ART, 0, 0, w, h, part[0], part[2], part[1], part[3]);
		g.nextStratum();
		afterText = false;
		inLayer = 0;
	}

	@Override
	public void fill(int x, int y, int w, int h, int argb) {
		if (w <= 0 || h <= 0 || argb >>> 24 == 0) return;
		if (afterText || ++inLayer > 48) {
			g.nextStratum();
			afterText = false;
			inLayer = 1;
		}
		g.fill(x, y, x + w, y + h, argb);
	}

	@Override
	public void text(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty()) return;
		g.text(font, s, x, y, argb, true);
		afterText = true;
	}

	@Override
	public void plainText(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty()) return;
		g.text(font, s, x, y, argb, false);
		afterText = true;
	}

	@Override
	public void bigText(String s, int x, int y, int argb) {
		if (s == null || s.isEmpty()) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(2f, 2f);
		g.text(font, s, 0, 0, argb, true);
		g.pose().popMatrix();
		afterText = true;
	}

	@Override
	public int textWidth(String s) {
		return s == null || s.isEmpty() ? 0 : font.width(s);
	}
}

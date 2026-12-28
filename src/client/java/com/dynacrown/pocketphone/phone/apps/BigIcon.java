package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;

/** Draws an icon enlarged by a whole factor, centred on a point. */
final class BigIcon {
	private BigIcon() {
	}

	static void draw(Gfx g, String icon, int cx, int cy, int scale, int color) {
		int w = Icons.width(icon), h = Icons.height(icon);
		Gfx scaled = new Gfx() {
			@Override
			public void fill(int x, int y, int fw, int fh, int argb) {
				g.fill(cx - w * scale / 2 + x * scale, cy - h * scale / 2 + y * scale, fw * scale, fh * scale, argb);
			}

			@Override
			public void gradient(int x, int y, int gw, int gh, int a, int b) {
			}

			@Override
			public void text(String s, int x, int y, int argb) {
			}

			@Override
			public void textScaled(String s, int x, int y, int sc, int argb) {
			}

			@Override
			public int textWidth(String s) {
				return 0;
			}

			@Override
			public void pushClip(int x, int y, int cw, int ch) {
			}

			@Override
			public void popClip() {
			}
		};
		Icons.draw(scaled, icon, 0, 0, color);
	}
}

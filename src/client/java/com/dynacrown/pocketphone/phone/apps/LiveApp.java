package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Live;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Your own stream while it runs: what the camera sends, how many watch, what they write, and
 * the buttons for the microphone, the camera and the end. Leaving this screen, or putting the
 * phone away, does not end the stream.
 */
public final class LiveApp extends App {
	/** The row of round buttons: public for the checks. */
	public static final int BAR_Y = 196, MIC_X = 22, FLIP_X = 50, END_X = Phone.W - 24;

	@Override
	public String title() {
		return "Live";
	}

	@Override
	public String usageName() {
		return StreamApp.NAME;
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	/** The lines people wrote, the newest at the bottom, readable over any picture. */
	static void lines(Gfx g, List<Live.Said> said, int bottom, int max) {
		int y = bottom;
		for (int i = said.size() - 1; i >= 0 && max > 0; i--, max--) {
			Live.Said s = said.get(i);
			String name = Draw.fit(g, s.name(), 44) + " ";
			String text = Draw.fit(g, s.text(), Phone.W - 14 - g.textWidth(name));
			y -= 11;
			Draw.round(g, 4, y - 1, g.textWidth(name) + g.textWidth(text) + 6, 10, 3, 0x80000000);
			g.text(name, 7, y, 0xFFFFD27A);
			g.text(text, 7 + g.textWidth(name), y, Theme.WHITE);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Live l = phone.live;
		g.fill(0, 0, Phone.W, Phone.H, 0xFF000000);
		if (!l.live()) {
			g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
			overlayBar(g, mx, my);
			Icons.drawC(g, "stream", Phone.W / 2, 92, Theme.DIM);
			int y = StreamApp.wrapC(g, l.note().isEmpty() ? "Your stream has ended" : l.note(), 108, Theme.SUB);
			button(g, mx, my, 28, y + 8, Phone.W - 56, 17, "Back", Theme.CARD_HI, Theme.WHITE, phone::pop);
			return;
		}
		int[] px = l.myView();
		if (px != null) g.image(px, Calls.W, Calls.H, 0, 0, Phone.W, Phone.H);
		else g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
		overlayBar(g, mx, my);
		StreamApp.livePill(g, 24, Phone.STATUS_H + 4);
		g.text(Clip.time(l.seconds() * 1000L), 51, Phone.STATUS_H + 5, Theme.WHITE);
		Draw.round(g, Phone.W - 30, Phone.STATUS_H + 3, 26, 11, 4, 0x90000000);
		Icons.draw(g, "eye", Phone.W - 27, Phone.STATUS_H + 6, Theme.WHITE);
		Draw.textR(g, String.valueOf(l.viewers()), Phone.W - 7, Phone.STATUS_H + 5, Theme.WHITE);
		if (l.hearts() > 0) {
			Draw.round(g, Phone.W - 30, Phone.STATUS_H + 17, 26, 11, 4, 0x90000000);
			Icons.draw(g, "heart", Phone.W - 27, Phone.STATUS_H + 20, Theme.RED);
			Draw.textR(g, String.valueOf(l.hearts()), Phone.W - 7, Phone.STATUS_H + 19, Theme.WHITE);
		}
		if (!l.title().isEmpty()) {
			String t = Draw.fit(g, l.title(), Phone.W - 46);
			Draw.round(g, 4, Phone.TOP + 2, g.textWidth(t) + 7, 11, 4, 0x90000000);
			g.text(t, 7, Phone.TOP + 4, Theme.WHITE);
		}

		g.gradient(0, 120, Phone.W, Phone.H - 120, 0x00000000, 0xD0000000);
		lines(g, l.said(), BAR_Y - 28, 5);
		if (l.viewers() == 0 && l.said().isEmpty()) Draw.textC(g, "Waiting for viewers..", Phone.W / 2, BAR_Y - 40, 0xC0FFFFFF);
		Draw.textC(g, "Stays on with the phone away", Phone.W / 2, BAR_Y - 24, 0x90FFFFFF);

		boolean m = l.muted();
		if (!m && l.hasMic() && l.myLevel() > 0.02f) Draw.circle(g, MIC_X, BAR_Y, 11 + Math.round(l.myLevel() * 4), 0x503CCB7F);
		round(g, mx, my, MIC_X, BAR_Y, 11, m ? Theme.WHITE : 0xC0303644, "mic", m ? 0xFF14161B : Theme.WHITE, l::toggleMute);
		round(g, mx, my, FLIP_X, BAR_Y, 11, 0xC0303644, "flip", Theme.WHITE, l::flip);
		String state = !l.hasMic() ? "No mic" : m ? "Muted" : "";
		if (!state.isEmpty()) g.text(state, 66, BAR_Y - 4, Theme.SUB);
		boolean hot = over(mx, my, END_X - 18, BAR_Y - 9, 37, 19);
		Draw.round(g, END_X - 18, BAR_Y - 9, 37, 19, 9, hot ? Draw.lighten(Theme.RED, 0.14f) : Theme.RED);
		Draw.textC(g, "End", END_X, BAR_Y - 4, Theme.WHITE);
		hit(END_X - 19, BAR_Y - 11, 39, 23, () -> {
			phone.click();
			phone.live.stop();
			phone.pop();
		});
	}

	private void round(Gfx g, int mx, int my, int cx, int cy, int r, int bg, String icon, int fg, Runnable action) {
		boolean hot = over(mx, my, cx - r, cy - r, 2 * r + 1, 2 * r + 1);
		Draw.circle(g, cx, cy, r, hot ? Draw.lighten(bg, 0.14f) : bg);
		Icons.drawC(g, icon, cx, cy, fg);
		hit(cx - r - 2, cy - r - 2, 2 * r + 5, 2 * r + 5, () -> {
			phone.click();
			action.run();
		});
	}
}

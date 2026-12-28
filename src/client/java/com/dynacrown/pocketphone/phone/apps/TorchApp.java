package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Torch: turns the screen into a lamp. It lights the screen, not the world; the store says so too.
 * The beacon mode fades in and out slowly on purpose - no fast flashing.
 */
public final class TorchApp extends App {
	private static final String[] NAMES = {"White", "Warm", "Red", "Green", "Blue"};
	private static final int[] COLORS = {0xFFFFFFFF, 0xFFFFD9A0, 0xFFFF4A4A, 0xFF5CFF8A, 0xFF5CA8FF};

	private boolean on = true;
	private boolean beacon;
	private int color;

	@Override
	public String title() {
		return "Torch";
	}

	public boolean on() {
		return on;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		int panel = Phone.BOTTOM - 44;
		int lamp = COLORS[color];
		if (on) {
			float level = 1;
			if (beacon) {
				// One slow breath every two seconds.
				double t = phone.host.nowMillis() % 2000 / 2000.0;
				level = (float) (0.25 + 0.75 * (0.5 - 0.5 * Math.cos(t * Math.PI * 2)));
			}
			g.fill(0, top, Phone.W, panel - top, Draw.mix(0xFF101216, lamp, level));
			Draw.textC(g, "Tap to switch off", Phone.W / 2, top + (panel - top) / 2 - 4, 0x99000000);
		} else {
			g.fill(0, top, Phone.W, panel - top, 0xFF08090B);
			BigIcon.draw(g, "torch", Phone.W / 2, top + (panel - top) / 2 - 14, 2, Theme.DIM);
			Draw.textC(g, "Tap to switch on", Phone.W / 2, top + (panel - top) / 2 + 12, Theme.SUB);
		}
		hit(0, top, Phone.W, panel - top, () -> {
			phone.click();
			on = !on;
		});

		// Colours and the beacon switch.
		g.fill(0, panel, Phone.W, Phone.BOTTOM - panel, Theme.BG);
		g.fill(0, panel, Phone.W, 1, Theme.LINE);
		int gap = (Phone.W - NAMES.length * 16) / (NAMES.length + 1);
		for (int i = 0; i < NAMES.length; i++) {
			int cx = gap + 8 + i * (16 + gap), cy = panel + 13;
			if (i == color) Draw.circle(g, cx, cy, 9, accent());
			Draw.circle(g, cx, cy, 7, COLORS[i]);
			int idx = i;
			hit(cx - 10, cy - 10, 20, 20, () -> {
				phone.click();
				color = idx;
				on = true;
			});
		}
		boolean hot = over(mx, my, 5, panel + 25, Phone.W - 10, 16);
		Draw.round(g, 5, panel + 25, Phone.W - 10, 16, 5, hot ? Theme.CARD_HI : Theme.CARD);
		g.text(NAMES[color] + ", beacon", 11, panel + 29, Theme.TEXT);
		Ui.toggle(g, Phone.W - 30, panel + 28, beacon, accent());
		hit(5, panel + 25, Phone.W - 10, 16, () -> {
			phone.click();
			beacon = !beacon;
			on = true;
		});
	}
}

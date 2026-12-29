package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Torch: a lamp that lights the world around the player, like a lantern carried in the hand. It
 * stays on when the phone is put away, so that one can walk with it, until it is switched off
 * here. The server keeps the light, so it needs a server that runs the mod.
 */
public final class TorchApp extends App {
	private static final String[] NAMES = {"White", "Warm", "Red", "Green", "Blue"};
	private static final int[] COLORS = {0xFFFFFFFF, 0xFFFFD9A0, 0xFFFF4A4A, 0xFF5CFF8A, 0xFF5CA8FF};
	/** The middle of the big switch, for the checks. */
	public static final int SWITCH_Y = 86;

	/** The colour of the screen while the torch is on; the light in the world is always white. */
	private int color = 1;

	@Override
	public String title() {
		return "Torch";
	}

	public boolean on() {
		return phone.torch();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		int panel = Phone.BOTTOM - 54;
		boolean on = phone.torch();
		boolean world = phone.host.serverHasMod();
		int lamp = COLORS[color];
		g.fill(0, top, Phone.W, panel - top, on ? Draw.mix(0xFF101216, lamp, 0.92f) : 0xFF08090B);

		// The switch: a round button, as on a real phone.
		int cx = Phone.W / 2, cy = SWITCH_Y;
		boolean hot = over(mx, my, cx - 26, cy - 26, 52, 52);
		Draw.circle(g, cx, cy, 25, on ? 0x40000000 : hot ? 0xFF2A2F3A : 0xFF1B1F27);
		Draw.circle(g, cx, cy, 21, on ? 0xFFFFFFFF : 0xFF11141A);
		BigIcon.draw(g, "torch", cx, cy, 2, on ? 0xFFE06A1E : Theme.SUB);
		int ink = on ? 0xD0000000 : Theme.TEXT, soft = on ? 0x99000000 : Theme.SUB;
		Draw.textC(g, on ? "ON" : "OFF", cx, cy + 32, ink);
		if (!world) {
			Draw.textC(g, "No signal: this server", cx, cy + 46, soft);
			Draw.textC(g, "does not run the mod.", cx, cy + 56, soft);
		} else if (on) {
			Draw.textC(g, "Lights the world", cx, cy + 46, soft);
			Draw.textC(g, "around you.", cx, cy + 56, soft);
		} else {
			Draw.textC(g, "Tap to switch on", cx, cy + 46, soft);
		}
		hit(0, top, Phone.W, panel - top, () -> {
			phone.click();
			phone.torch(!phone.torch());
		});

		// The colour of the screen, and what the torch does when the phone is put away.
		g.fill(0, panel, Phone.W, Phone.BOTTOM - panel, Theme.BG);
		g.fill(0, panel, Phone.W, 1, Theme.LINE);
		int gap = (Phone.W - NAMES.length * 16) / (NAMES.length + 1);
		for (int i = 0; i < NAMES.length; i++) {
			int x = gap + 8 + i * (16 + gap), y = panel + 13;
			if (i == color) Draw.circle(g, x, y, 9, accent());
			Draw.circle(g, x, y, 7, COLORS[i]);
			int idx = i;
			hit(x - 10, y - 10, 20, 20, () -> {
				phone.click();
				color = idx;
			});
		}
		Draw.textC(g, "Stays on when you put", Phone.W / 2, panel + 28, Theme.SUB);
		Draw.textC(g, "the phone away.", Phone.W / 2, panel + 38, Theme.SUB);
	}
}

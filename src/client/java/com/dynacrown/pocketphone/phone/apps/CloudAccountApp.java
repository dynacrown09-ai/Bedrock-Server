package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Cloud;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Settings, Dyna Cloud: who is signed in on this phone, their picture, and signing out. */
public final class CloudAccountApp extends App {
	private boolean sure;

	@Override
	public String title() {
		return CloudApp.NAME;
	}

	@Override
	public boolean back() {
		if (!sure) return false;
		sure = false;
		return true;
	}

	/** Signs the phone out; it then asks for the password. */
	public void signOut() {
		phone.cloud.signOut();
		sure = false;
		phone.goHome();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Cloud c = phone.cloud;
		int y = Phone.TOP + 6;
		Draw.roundGradient(g, 5, y, Phone.W - 10, 40, 6, 0xFF1F58D0, 0xFF0B1F5A);
		String me = phone.host.playerId();
		Ui.avatar(g, phone, me, phone.host.playerName(), 25, y + 20, 13);
		g.text(Draw.fit(g, phone.host.playerName(), Phone.W - 56), 44, y + 9, Theme.WHITE);
		g.text(c.signedIn() ? "Signed in" : "Not signed in", 44, y + 21, c.signedIn() ? 0xFF9BF0C0 : 0xFFFFC0C0);
		y += 48;

		String about = c.signedIn()
				? "Your picture is the face of your skin. Friends see it in DynaBook, DynaTok and Messages."
				: "No signal: there is no Dyna Cloud to reach here.";
		for (String l : Draw.wrap(g, about, Phone.W - 16)) {
			g.text(l, 8, y, Theme.SUB);
			y += 10;
		}
		y += 8;
		if (!c.signedIn()) return;
		if (sure) {
			for (String l : Draw.wrap(g, "The phone will ask for your password again.", Phone.W - 16)) {
				g.text(l, 8, y, Theme.TEXT);
				y += 10;
			}
			y += 4;
			button(g, mx, my, 8, y, Phone.W - 16, 17, "Yes, sign out", Theme.RED, Theme.WHITE, this::signOut);
			button(g, mx, my, 8, y + 21, Phone.W - 16, 17, "Stay signed in", Theme.CARD_HI, Theme.TEXT, () -> sure = false);
		} else {
			button(g, mx, my, 8, y, Phone.W - 16, 17, "Sign out", Theme.CARD_HI, Theme.TEXT, () -> sure = true);
		}
	}
}

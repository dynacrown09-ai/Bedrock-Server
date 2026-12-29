package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Games;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** The games to play with one paired phone: a tap invites its owner. */
public final class BtGamesApp extends App {
	public static final int ROW = 34, FIRST = Phone.TOP + 20;
	private final String id;

	public BtGamesApp(String id) {
		this.id = id;
	}

	@Override
	public String title() {
		return "Games";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Draw.textC(g, Draw.fit(g, "Play with " + phone.bluetooth.nameOf(id), Phone.W - 12), Phone.W / 2, Phone.TOP + 6, Theme.SUB);
		int y = FIRST;
		for (String kind : Games.ALL) {
			boolean hot = over(mx, my, 6, y, Phone.W - 12, ROW - 4);
			Draw.round(g, 6, y, Phone.W - 12, ROW - 4, 5, hot ? Theme.CARD_HI : Theme.CARD);
			g.text(Games.name(kind), 13, y + 6, Theme.TEXT);
			g.text(Games.about(kind), 13, y + 17, Theme.DIM);
			hit(6, y, Phone.W - 12, ROW - 4, () -> {
				String problem = phone.bluetooth.invite(id, kind);
				if (problem != null) {
					phone.toast(problem);
					return;
				}
				phone.click();
				// The board takes this page's place: back from a game leads to the phone, not to this list.
				phone.pop();
				phone.launch(BoardGameApp.of(kind));
			});
			y += ROW;
		}
	}
}

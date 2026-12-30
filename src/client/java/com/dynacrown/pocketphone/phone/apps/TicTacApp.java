package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Games;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Three in a Row, played over Bluetooth against the owner of a paired phone. */
public final class TicTacApp extends App {
	@Override
	public boolean game() {
		return true;
	}

	private static final int CELL = 30, X0 = (Phone.W - 3 * CELL) / 2, Y0 = Phone.TOP + 38;

	@Override
	public String title() {
		return "Three in a Row";
	}

	@Override
	public String usageName() {
		return "Three in a Row";
	}

	/** Leaving the page leaves a game that is still on. */
	@Override
	public void closed() {
		Bluetooth.Game game = phone.bluetooth.game();
		if (game != null && Games.TTT.equals(game.kind)) phone.bluetooth.quitGame();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Bluetooth bt = phone.bluetooth;
		Bluetooth.Game game = bt.game();
		// Another game may have begun since: its board is not this one.
		if (game == null || !Games.TTT.equals(game.kind)) {
			empty(g, "x", "No game", "Invite a paired phone");
			return;
		}
		String who = game.peerName;
		String line1, line2 = "";
		int color = Theme.TEXT;
		switch (game.state) {
			case INVITING -> {
				line1 = "Waiting for " + who + dots();
				line2 = "You play X and start";
				color = Theme.SUB;
			}
			case INVITED -> {
				line1 = who + " invites you";
				line2 = who + " plays X and starts";
			}
			case PLAYING -> {
				line1 = game.myTurn ? "Your turn" : who + "'s turn" + dots();
				line2 = "You are " + (game.iAmX ? "X" : "O");
				color = game.myTurn ? Theme.TEXT : Theme.SUB;
			}
			case WON -> {
				line1 = "You won!";
				color = Theme.GREEN;
			}
			case LOST -> {
				line1 = who + " won";
				color = Theme.RED;
			}
			case DRAW -> line1 = "A draw";
			default -> {
				line1 = who + " left the game";
				color = Theme.SUB;
			}
		}
		Draw.textC(g, Draw.fit(g, line1, Phone.W - 12), Phone.W / 2, Phone.TOP + 8, color);
		Draw.textC(g, Draw.fit(g, line2, Phone.W - 12), Phone.W / 2, Phone.TOP + 20, Theme.DIM);

		int mine = game.iAmX ? 1 : 2;
		for (int i = 0; i < 9; i++) {
			int x = X0 + (i % 3) * CELL, y = Y0 + (i / 3) * CELL;
			boolean inLine = game.line != null && (game.line[0] == i || game.line[1] == i || game.line[2] == i);
			boolean free = game.state == Bluetooth.GameState.PLAYING && game.myTurn && game.cells[i] == 0;
			Draw.round(g, x + 1, y + 1, CELL - 2, CELL - 2, 4, inLine ? Draw.darken(accent(), 0.45f) : free && over(mx, my, x, y, CELL, CELL) ? Theme.CARD_HI : Theme.CARD);
			if (game.cells[i] != 0) {
				// Cell value 1 is mine; X belongs to whoever invited.
				boolean x_ = (game.cells[i] == 1) == game.iAmX;
				String mark = x_ ? "X" : "O";
				g.textScaled(mark, x + (CELL - g.textWidth(mark) * 2) / 2 + 1, y + (CELL - Gfx.FONT_H * 2) / 2 + 1, 2, x_ ? 0xFF6FB7FF : 0xFFFFB454);
			}
			int cell = i;
			if (free) hit(x, y, CELL, CELL, () -> {
				if (bt.move(cell)) phone.click();
			});
		}

		int by = Y0 + 3 * CELL + 10;
		if (game.state == Bluetooth.GameState.INVITED) {
			button(g, mx, my, 6, by, 55, 18, "Play", accent(), Theme.WHITE, bt::acceptGame);
			button(g, mx, my, 65, by, 55, 18, "No thanks", Theme.CARD_HI, Theme.TEXT, () -> {
				bt.quitGame();
				phone.pop();
			});
		} else if (game.over()) {
			button(g, mx, my, 6, by, Phone.W - 12, 18, "Play again", accent(), Theme.WHITE, () -> {
				String problem = bt.invite(game.peer);
				if (problem != null) phone.toast(problem);
			});
		}
	}

	private String dots() {
		return ".".repeat(1 + (int) (phone.ticks / 10 % 3));
	}
}

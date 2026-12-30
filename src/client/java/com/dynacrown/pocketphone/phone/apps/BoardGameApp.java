package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Games;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Four in a Row and Sea Battle, played over Bluetooth against the owner of a paired phone. */
public final class BoardGameApp extends App {
	@Override
	public boolean game() {
		return true;
	}

	/** Four in a Row: the board. */
	public static final int CELL = 16, X0 = (Phone.W - Games.FOUR_W * CELL) / 2, Y0 = Phone.TOP + 34;
	/** Sea Battle: their sea, large, and ours, small, under it. */
	public static final int SEA = 15, SEA_X = (Phone.W - Games.SEA_N * SEA) / 2, SEA_Y = Phone.TOP + 30;
	public static final int OWN = 7, OWN_X = 6, OWN_Y = SEA_Y + Games.SEA_N * SEA + 5;
	private static final int RED = 0xFFE5484D, YELLOW = 0xFFF5C542, WATER = 0xFF1D3557, HULL = 0xFF9AA5B8;

	private final String kind;

	public BoardGameApp(String kind) {
		this.kind = kind;
	}

	/** The page a game is played on. */
	public static App of(String kind) {
		return Games.TTT.equals(kind) ? new TicTacApp() : Games.PONG.equals(kind) ? new PongApp() : new BoardGameApp(kind);
	}

	@Override
	public String title() {
		return Games.name(kind);
	}

	@Override
	public String usageName() {
		return Games.name(kind);
	}

	/** Leaving the page leaves a game that is still on. */
	@Override
	public void closed() {
		Bluetooth.Game game = phone.bluetooth.game();
		if (game != null && game.kind.equals(kind)) phone.bluetooth.quitGame();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Bluetooth bt = phone.bluetooth;
		Bluetooth.Game game = bt.game();
		if (game == null || !game.kind.equals(kind)) {
			empty(g, "x", "No game", "Invite a paired phone");
			return;
		}
		boolean sea = kind.equals(Games.SEA);
		String who = game.peerName;
		String line1, line2 = "";
		int color = Theme.TEXT;
		switch (game.state) {
			case INVITING -> {
				line1 = "Waiting for " + who + dots();
				line2 = sea ? "You shoot first" : "You are red and start";
				color = Theme.SUB;
			}
			case INVITED -> {
				line1 = who + " invites you";
				line2 = sea ? who + " shoots first" : who + " is red and starts";
			}
			case PLAYING -> {
				line1 = game.myTurn ? "Your turn" : who + "'s turn" + dots();
				line2 = sea ? "Hits: you " + count(game.cells, 2) + ", " + who + " " + count(game.own, 3) : "You are " + (game.iAmX ? "red" : "yellow");
				color = game.myTurn ? Theme.TEXT : Theme.SUB;
			}
			case WON -> {
				line1 = "You won!";
				line2 = sea ? "Their fleet is sunk" : "";
				color = Theme.GREEN;
			}
			case LOST -> {
				line1 = who + " won";
				line2 = sea ? "Your fleet is sunk" : "";
				color = Theme.RED;
			}
			case DRAW -> line1 = "A draw";
			default -> {
				line1 = who + " left the game";
				color = Theme.SUB;
			}
		}
		Draw.textC(g, Draw.fit(g, line1, Phone.W - 12), Phone.W / 2, Phone.TOP + 6, color);
		Draw.textC(g, Draw.fit(g, line2, Phone.W - 12), Phone.W / 2, Phone.TOP + 17, Theme.DIM);
		boolean free = game.state == Bluetooth.GameState.PLAYING && game.myTurn;
		if (sea) seas(g, mx, my, bt, game, free);
		else discs(g, mx, my, bt, game, free);
	}

	private void discs(Gfx g, int mx, int my, Bluetooth bt, Bluetooth.Game game, boolean free) {
		int w = Games.FOUR_W * CELL, h = Games.FOUR_H * CELL;
		Draw.round(g, X0 - 3, Y0 - 3, w + 6, h + 6, 5, 0xFF2456B8);
		for (int col = 0; col < Games.FOUR_W; col++) {
			boolean open = free && Games.fourDrop(game.cells, col) >= 0;
			if (open && over(mx, my, X0 + col * CELL, Y0, CELL, h)) g.fill(X0 + col * CELL, Y0, CELL, h, 0x30FFFFFF);
			int column = col;
			if (open) hit(X0 + col * CELL, Y0, CELL, h, () -> {
				if (bt.move(column)) phone.click();
			});
		}
		for (int i = 0; i < game.cells.length; i++) {
			int cx = X0 + (i % Games.FOUR_W) * CELL + CELL / 2, cy = Y0 + (i / Games.FOUR_W) * CELL + CELL / 2;
			boolean inLine = false;
			for (int k = 0; game.line != null && k < game.line.length; k++) inLine |= game.line[k] == i;
			if (inLine) Draw.circle(g, cx, cy, 7, Theme.WHITE);
			// Red belongs to whoever invited.
			int v = game.cells[i];
			Draw.circle(g, cx, cy, inLine ? 5 : 6, v == 0 ? 0xFF10141C : (v == 1) == game.iAmX ? RED : YELLOW);
		}
		buttons(g, mx, my, bt, game, 6, Y0 + h + 9, Phone.W - 12, false);
	}

	private void seas(Gfx g, int mx, int my, Bluetooth bt, Bluetooth.Game game, boolean free) {
		int n = Games.SEA_N;
		for (int i = 0; i < n * n; i++) {
			int x = SEA_X + (i % n) * SEA, y = SEA_Y + (i / n) * SEA;
			int v = game.cells[i];
			boolean open = free && v == 0;
			int bg = v == 2 ? RED : v == 1 ? WATER : i == game.shot ? Draw.darken(accent(), 0.3f) : open && over(mx, my, x, y, SEA, SEA) ? Theme.CARD_HI : Theme.CARD;
			Draw.round(g, x + 1, y + 1, SEA - 2, SEA - 2, 2, bg);
			if (v == 2) Draw.textC(g, "x", x + SEA / 2 + 1, y + 4, Theme.WHITE);
			else if (v == 1) g.fill(x + SEA / 2 - 1, y + SEA / 2 - 1, 2, 2, 0xFF6C8FC7);
			int cell = i;
			if (open) hit(x, y, SEA, SEA, () -> {
				if (bt.move(cell)) phone.click();
			});
		}
		// Our own sea: where the ships lie, and where they have shot.
		for (int i = 0; i < n * n; i++) {
			int x = OWN_X + (i % n) * OWN, y = OWN_Y + (i / n) * OWN;
			int v = game.own[i];
			g.fill(x, y, OWN - 1, OWN - 1, v == 3 ? RED : v == 1 ? HULL : WATER);
			if (v == 2) g.fill(x + 2, y + 2, 2, 2, Theme.WHITE);
		}
		int tx = OWN_X + n * OWN + 6;
		if (game.state == Bluetooth.GameState.INVITED || game.over()) {
			buttons(g, mx, my, bt, game, tx, OWN_Y + 2, Phone.W - 6 - tx, true);
		} else {
			g.text("Your fleet", tx, OWN_Y + 6, Theme.SUB);
			g.text(count(game.own, 3) + " of " + Games.FLEET_CELLS + " hit", tx, OWN_Y + 18, Theme.DIM);
		}
	}

	/** Play or not when invited, and another round when it is over. */
	private void buttons(Gfx g, int mx, int my, Bluetooth bt, Bluetooth.Game game, int x, int y, int w, boolean stacked) {
		if (game.state == Bluetooth.GameState.INVITED) {
			int bw = stacked ? w : (w - 4) / 2;
			button(g, mx, my, x, y, bw, 18, "Play", accent(), Theme.WHITE, bt::acceptGame);
			button(g, mx, my, stacked ? x : x + bw + 4, stacked ? y + 21 : y, bw, 18, "No thanks", Theme.CARD_HI, Theme.TEXT, () -> {
				bt.quitGame();
				phone.pop();
			});
		} else if (game.over()) {
			button(g, mx, my, x, stacked ? y + 10 : y, w, 18, "Play again", accent(), Theme.WHITE, () -> {
				String problem = bt.invite(game.peer, kind);
				if (problem != null) phone.toast(problem);
			});
		}
	}

	private static int count(int[] cells, int what) {
		int n = 0;
		for (int c : cells) n += c == what ? 1 : 0;
		return n;
	}

	private String dots() {
		return ".".repeat(1 + (int) (phone.ticks / 10 % 3));
	}
}

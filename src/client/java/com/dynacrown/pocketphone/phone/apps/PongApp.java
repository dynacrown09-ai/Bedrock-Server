package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Games;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Pong;
import com.dynacrown.pocketphone.phone.Theme;

/** Phone Pong over Bluetooth: your paddle at the bottom, the other phone's at the top. */
public final class PongApp extends App {
	@Override
	public boolean game() {
		return true;
	}

	/** The table on the screen: a tenth larger than {@link Pong} counts. */
	public static final int X0 = 8, Y0 = Phone.TOP + 18, TW = 110, TH = 165;
	private static final double S = TW / Pong.W;
	/** Table units a second that the arrow keys move the paddle. */
	private static final double KEY_SPEED = 130;

	private boolean left, right;
	private int lastMx = Integer.MIN_VALUE;
	private long lastAt;

	@Override
	public String title() {
		return Games.name(Games.PONG);
	}

	@Override
	public String usageName() {
		return Games.name(Games.PONG);
	}

	/** Leaving the page leaves a game that is still on. */
	@Override
	public void closed() {
		Bluetooth.Game game = phone.bluetooth.game();
		if (game != null && Games.PONG.equals(game.kind)) phone.bluetooth.quitGame();
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.LEFT || k == Key.A) left = true;
		else if (k == Key.RIGHT || k == Key.D) right = true;
		else return false;
		return true;
	}

	@Override
	public void keyUp(Key k) {
		if (k == Key.LEFT || k == Key.A) left = false;
		if (k == Key.RIGHT || k == Key.D) right = false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Bluetooth bt = phone.bluetooth;
		Bluetooth.Game game = bt.game();
		if (game == null || !Games.PONG.equals(game.kind)) {
			empty(g, "x", "No game", "Invite a paired phone");
			return;
		}
		long now = phone.host.nowMillis();
		Pong pong = game.pong;
		boolean playing = game.state == Bluetooth.GameState.PLAYING && pong != null;
		if (playing) {
			// The paddle follows the pointer while it moves, and the arrow keys while they are held.
			if (left != right) pong.movePad(pong.myPad() + (right ? 1 : -1) * KEY_SPEED * Math.min(100, now - lastAt) / 1000.0);
			else if (mx != lastMx && mx >= 0 && mx < Phone.W && my >= Phone.TOP) pong.movePad((mx - X0) / S);
			bt.pongStep();
		}
		lastMx = mx;
		lastAt = now;

		String who = game.peerName;
		int you = pong == null ? 0 : pong.mine(), they = pong == null ? 0 : pong.their();
		Draw.textC(g, Draw.fit(g, "You " + you + " : " + they + " " + who, Phone.W - 12), Phone.W / 2, Phone.TOP + 5, Theme.TEXT);

		Draw.round(g, X0 - 2, Y0 - 2, TW + 4, TH + 4, 4, 0xFF0B1A14);
		g.fill(X0, Y0, TW, TH, 0xFF10261D);
		for (int x = X0 + 2; x < X0 + TW - 4; x += 8) g.fill(x, Y0 + TH / 2, 4, 1, 0x50FFFFFF);
		if (pong != null) {
			int pw = (int) Math.round(Pong.PAD_W * S), ph = Math.max(2, (int) Math.round(Pong.PAD_H * S));
			int theirY = Y0 + (int) Math.round((Pong.INSET - Pong.PAD_H) * S), myY = Y0 + (int) Math.round((Pong.H - Pong.INSET) * S);
			Draw.round(g, X0 + (int) Math.round(pong.theirPad() * S) - pw / 2, theirY, pw, ph, 1, 0xFFE5484D);
			Draw.round(g, X0 + (int) Math.round(pong.myPad() * S) - pw / 2, myY, pw, ph, 1, accent());
			if (playing) {
				int bx = X0 + (int) Math.round(pong.ballX(now) * S), by = Y0 + (int) Math.round(pong.ballY(now) * S);
				clip(g, X0, Y0, TW, TH);
				Draw.circle(g, bx, by, 3, Theme.WHITE);
				unclip(g);
			}
		}

		String line1 = "", line2 = "";
		int color = Theme.TEXT;
		switch (game.state) {
			case INVITING -> {
				line1 = "Waiting for " + who + dots();
				line2 = "You serve first";
				color = Theme.SUB;
			}
			case INVITED -> {
				line1 = who + " invites you";
				line2 = "They serve first";
			}
			case PLAYING -> {
				if (pong != null && pong.waiting()) {
					line1 = pong.myServe() ? "You serve" : who + " serves";
					line2 = "First to " + Pong.WIN;
					color = Theme.SUB;
				}
			}
			case WON -> {
				line1 = "You won!";
				color = Theme.GREEN;
			}
			case LOST -> {
				line1 = who + " won";
				color = Theme.RED;
			}
			default -> {
				line1 = who + " left the game";
				color = Theme.SUB;
			}
		}
		int mid = Y0 + TH / 2;
		if (!line1.isEmpty()) Draw.textC(g, Draw.fit(g, line1, TW - 8), Phone.W / 2, mid - 26, color);
		if (!line2.isEmpty()) Draw.textC(g, Draw.fit(g, line2, TW - 8), Phone.W / 2, mid - 15, Theme.DIM);
		int x = X0 + 6, w = TW - 12, y = mid + 8;
		if (game.state == Bluetooth.GameState.INVITED) {
			button(g, mx, my, x, y, w, 18, "Play", accent(), Theme.WHITE, bt::acceptGame);
			button(g, mx, my, x, y + 22, w, 18, "No thanks", Theme.CARD_HI, Theme.TEXT, () -> {
				bt.quitGame();
				phone.pop();
			});
		} else if (game.over()) {
			button(g, mx, my, x, y, w, 18, "Play again", accent(), Theme.WHITE, () -> {
				String problem = bt.invite(game.peer, Games.PONG);
				if (problem != null) phone.toast(problem);
			});
		}
	}

	private String dots() {
		return ".".repeat(1 + (int) (phone.ticks / 10 % 3));
	}
}

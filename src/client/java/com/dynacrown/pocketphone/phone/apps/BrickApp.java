package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Brick Breaker: Left/Right (or A/D, or dragging) moves the paddle, Space launches the ball. */
public final class BrickApp extends GameApp {
	public static final String SCORE_KEY = "bricks";

	private static final int FX = 3;
	private static final int FW = Phone.W - 6;
	private static final int FY = Phone.TOP + 13;
	private static final int FH = Phone.BOTTOM - FY - 2;
	private static final int COLS = 8;
	private static final int ROWS = 7;
	private static final int BW = 14;
	private static final int BH = 6;
	private static final int PITCH_X = 15;
	private static final int PITCH_Y = 7;
	private static final int BRICK_Y = FY + 10;
	private static final int PADDLE_W = 24;
	private static final int PADDLE_H = 3;
	private static final int PADDLE_Y = FY + FH - 10;
	private static final int BALL = 3;
	private static final double PADDLE_SPEED = 140;
	private static final int[] ROW_COLORS = {0xFFE5484D, 0xFFFF8B3D, 0xFFFFC83D, 0xFF3CCB7F, 0xFF3D8BFF, 0xFF9B6BFF, 0xFFF0508F};

	private enum State { READY, PLAYING, OVER }

	private final int[] bricks = new int[COLS * ROWS];
	private State state = State.READY;
	private double paddleX = FX + (FW - PADDLE_W) / 2.0;
	private double bx, by, vx, vy;
	private boolean left, right;
	private int score;
	private int lives = 3;
	private int level = 1;
	private int remaining;
	private boolean newBest;

	public BrickApp() {
		layout();
		parkBall();
	}

	@Override
	public String title() {
		return "Brick Breaker";
	}

	public int score() {
		return score;
	}

	public int lives() {
		return lives;
	}

	public int level() {
		return level;
	}

	public int bricksLeft() {
		return remaining;
	}

	public boolean gameOver() {
		return state == State.OVER;
	}

	public boolean ballInPlay() {
		return state == State.PLAYING;
	}

	public double paddleX() {
		return paddleX;
	}

	public double ballX() {
		return bx;
	}

	@Override
	double stepSeconds() {
		return 1 / 120.0;
	}

	private double speed() {
		return Math.min(150, 90 + 9 * (level - 1));
	}

	/** Fills the brick grid for the current level. 1 = one hit, 2 = two hits. */
	private void layout() {
		remaining = 0;
		int pattern = (level - 1) % 5;
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				int hp = switch (pattern) {
					case 0 -> r >= 1 && r <= 5 ? 1 : 0;
					case 1 -> (r + c) % 2 == 0 && r < 6 ? 1 : 0;
					case 2 -> Math.abs(c * 2 - (COLS - 1)) <= r * 2 + 1 && r < 6 ? (r == 0 ? 2 : 1) : 0;
					case 3 -> c % 3 != 2 ? (r == 3 ? 2 : 1) : 0;
					default -> r == 0 ? 2 : 1;
				};
				bricks[r * COLS + c] = hp;
				if (hp > 0) remaining++;
			}
		}
	}

	private void parkBall() {
		bx = paddleX + (PADDLE_W - BALL) / 2.0;
		by = PADDLE_Y - BALL;
		vx = 0;
		vy = 0;
	}

	private void launch() {
		if (state != State.READY) return;
		state = State.PLAYING;
		paused = false;
		double s = speed();
		// Slightly off vertical, towards the side the paddle is on, so the first bounce is not straight back.
		double a = Math.toRadians(paddleX + PADDLE_W / 2.0 < Phone.W / 2.0 ? 20 : -20);
		vx = s * Math.sin(a);
		vy = -s * Math.cos(a);
	}

	private void restart() {
		score = 0;
		lives = 3;
		level = 1;
		newBest = false;
		layout();
		paddleX = FX + (FW - PADDLE_W) / 2.0;
		parkBall();
		state = State.READY;
		paused = false;
	}

	@Override
	void step() {
		double h = stepSeconds();
		double move = ((right ? 1 : 0) - (left ? 1 : 0)) * PADDLE_SPEED * h;
		paddleX = Math.max(FX, Math.min(FX + FW - PADDLE_W, paddleX + move));
		if (state == State.READY) {
			parkBall();
			return;
		}
		if (state != State.PLAYING) return;

		// Horizontal move, then vertical: each can bounce off a wall or one brick.
		bx += vx * h;
		if (bx < FX) {
			bx = FX;
			vx = Math.abs(vx);
		} else if (bx > FX + FW - BALL) {
			bx = FX + FW - BALL;
			vx = -Math.abs(vx);
		} else if (hitBrick()) {
			bx -= vx * h;
			vx = -vx;
		}
		by += vy * h;
		if (by < FY) {
			by = FY;
			vy = Math.abs(vy);
		} else if (hitBrick()) {
			by -= vy * h;
			vy = -vy;
		}

		// Paddle: the bounce angle depends on where the ball lands.
		if (vy > 0 && by + BALL >= PADDLE_Y && by + BALL <= PADDLE_Y + PADDLE_H + 3 && bx + BALL > paddleX && bx < paddleX + PADDLE_W) {
			double rel = (bx + BALL / 2.0 - (paddleX + PADDLE_W / 2.0)) / (PADDLE_W / 2.0);
			double a = Math.toRadians(Math.max(-1, Math.min(1, rel)) * 60);
			double s = speed();
			vx = s * Math.sin(a);
			vy = -s * Math.cos(a);
			by = PADDLE_Y - BALL;
			phone.click();
		}

		if (by > FY + FH) {
			lives--;
			phone.sound(Host.Sound.ERROR);
			if (lives <= 0) {
				state = State.OVER;
				newBest = phone.store.submitScore(SCORE_KEY, score);
				if (newBest) phone.save();
			} else {
				state = State.READY;
				parkBall();
			}
		} else if (remaining == 0) {
			level++;
			score += 50;
			layout();
			state = State.READY;
			parkBall();
			phone.sound(Host.Sound.NOTIFY);
		}
	}

	/** Damages the brick the ball overlaps, if any. */
	private boolean hitBrick() {
		int c0 = (int) Math.floor((bx - FX) / PITCH_X), c1 = (int) Math.floor((bx + BALL - 0.001 - FX) / PITCH_X);
		int r0 = (int) Math.floor((by - BRICK_Y) / PITCH_Y), r1 = (int) Math.floor((by + BALL - 0.001 - BRICK_Y) / PITCH_Y);
		for (int r = Math.max(0, r0); r <= Math.min(ROWS - 1, r1); r++) {
			for (int c = Math.max(0, c0); c <= Math.min(COLS - 1, c1); c++) {
				if (bricks[r * COLS + c] <= 0) continue;
				int x = FX + c * PITCH_X, y = BRICK_Y + r * PITCH_Y;
				if (bx + BALL <= x || bx >= x + BW || by + BALL <= y || by >= y + BH) continue;
				if (--bricks[r * COLS + c] == 0) {
					remaining--;
					score += 10;
				}
				return true;
			}
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		advance();
		hud(g, score, level, lives);

		g.fill(FX - 1, FY - 1, FW + 2, FH + 1, Theme.LINE);
		g.fill(FX, FY, FW, FH, 0xFF0A0C10);
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				int hp = bricks[r * COLS + c];
				if (hp <= 0) continue;
				int x = FX + c * PITCH_X, y = BRICK_Y + r * PITCH_Y;
				int col = hp >= 2 ? 0xFF9AA3B2 : ROW_COLORS[r % ROW_COLORS.length];
				g.fill(x, y, BW, BH, col);
				g.fill(x, y + BH - 1, BW, 1, Draw.darken(col, 0.35f));
				g.fill(x, y, BW, 1, Draw.lighten(col, 0.3f));
			}
		}
		int px = (int) Math.round(paddleX);
		Draw.round(g, px, PADDLE_Y, PADDLE_W, PADDLE_H, 1, accent());
		g.fill((int) Math.round(bx), (int) Math.round(by), BALL, BALL, Theme.WHITE);

		// Registered before the button below, so the button wins where they overlap.
		hit(FX, FY, FW, FH, () -> {
			if (paused) paused = false;
			else launch();
		});
		int cy = FY + FH / 2 + 16;
		if (state == State.OVER) {
			overlay(g, cy - 8, "Game over", "Score " + score + (newBest ? " - new best!" : ""), "Best " + phone.store.score(SCORE_KEY));
			button(g, mx, my, 30, cy + 16, Phone.W - 60, 16, "Play again", accent(), Theme.WHITE, this::restart);
		} else if (paused) {
			overlay(g, cy, "Paused", "Tap or press P", null);
		} else if (state == State.READY) {
			overlay(g, cy, level > 1 ? "Level " + level : "Ready", "Left / Right: move", "Space or tap: launch");
		}
	}

	@Override
	public boolean key(Key k) {
		switch (k) {
			case LEFT, A -> left = true;
			case RIGHT, D -> right = true;
			case SPACE, UP, W, ENTER -> {
				if (state == State.OVER) restart();
				else if (paused) paused = false;
				else launch();
			}
			case P -> {
				if (state == State.PLAYING) paused = !paused;
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	public void keyUp(Key k) {
		if (k == Key.LEFT || k == Key.A) left = false;
		if (k == Key.RIGHT || k == Key.D) right = false;
	}

	/** Dragging on the screen moves the paddle under the finger or pointer. */
	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (state == State.OVER) return;
		paddleX = Math.max(FX, Math.min(FX + FW - PADDLE_W, x - PADDLE_W / 2.0));
	}

	@Override
	public void closed() {
		super.closed();
		left = false;
		right = false;
		if (state != State.PLAYING) paused = false;
	}
}

package com.dynacrown.pocketphone.phone;

import com.dynacrown.pocketphone.core.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Phone Pong as one phone sees it. Each phone looks at the table from its own end: its paddle is
 * at the bottom, the other one at the top, and everything that travels is turned around on the way.
 *
 * <p>There is no referee. The phone the ball flies towards decides, with its own paddle, whether
 * it is hit, and tells the other: "hit" with the ball's new course, or "miss". Until that word
 * comes, the other phone lets the ball fly on along the course it knows and holds it at the far
 * paddle. So your own paddle never lags, and a slow line costs a short wait at the far end only.
 */
public final class Pong {
	/** The table, in its own units; the page scales it to the screen. */
	public static final double W = 100, H = 150;
	public static final double BALL = 2.5, PAD_W = 24, PAD_H = 3, INSET = 8;
	/** Units a second: at the serve, at most, and how much a hit adds. */
	public static final double SPEED = 80, MAX_SPEED = 185, FASTER = 1.06;
	public static final int WIN = 7;
	public static final long SERVE_MS = 1200;
	/** The paddle is told to the other phone this often at most. */
	private static final long PAD_MS = 60;

	/** Where the two paddle faces are. */
	private static final double MY_LINE = H - INSET - BALL, THEIR_LINE = INSET + BALL;

	private final Random luck;
	private double bx = W / 2, by = H / 2, vx, vy;
	private long t0;
	/** The ball is on its way to them, or they are about to serve: the next word is theirs. */
	private boolean theirs;
	/** Nothing flies; someone serves at {@link #serveAt}. */
	private boolean waiting = true;
	private long serveAt;
	private double myPad = W / 2, theirPad = W / 2, sentPad = W / 2;
	private long padSentAt;
	private int mine, their;
	private int hits;

	public Pong(boolean iServe, long now, Random luck) {
		this.luck = luck;
		theirs = !iServe;
		serveAt = now + SERVE_MS;
		t0 = now;
	}

	public int mine() {
		return mine;
	}

	public int their() {
		return their;
	}

	public boolean won() {
		return mine >= WIN;
	}

	public boolean lost() {
		return their >= WIN;
	}

	/** True while nothing flies and a serve is awaited. */
	public boolean waiting() {
		return waiting;
	}

	/** Whether the next serve is ours. */
	public boolean myServe() {
		return waiting && !theirs;
	}

	public double myPad() {
		return myPad;
	}

	public double theirPad() {
		return theirPad;
	}

	/** How often the ball was hit since the serve. */
	public int rally() {
		return hits;
	}

	public void movePad(double x) {
		if (Double.isNaN(x)) return;
		myPad = Math.max(PAD_W / 2, Math.min(W - PAD_W / 2, x));
	}

	/** A straight flight between the side walls, folded back at each. */
	private static double fold(double x) {
		double lo = BALL, span = W - 2 * BALL;
		double m = (x - lo) % (2 * span);
		if (m < 0) m += 2 * span;
		return lo + (m <= span ? m : 2 * span - m);
	}

	/** Which way the ball flies sideways after {@code x} was folded. */
	private static double foldedWay(double x, double v) {
		double span = W - 2 * BALL;
		double m = (x - BALL) % (2 * span);
		if (m < 0) m += 2 * span;
		return m <= span ? v : -v;
	}

	public double ballX(long now) {
		if (waiting) return theirs ? theirPad : myPad;
		return fold(bx + vx * seconds(now));
	}

	public double ballY(long now) {
		if (waiting) return theirs ? THEIR_LINE : MY_LINE;
		double y = by + vy * seconds(now);
		// Past their paddle we know nothing until they say so.
		return theirs ? Math.max(THEIR_LINE, y) : Math.min(H + BALL * 2, y);
	}

	private double seconds(long now) {
		double dt = (now - t0) / 1000.0;
		if (theirs && vy < 0) dt = Math.min(dt, (THEIR_LINE - by) / vy);
		return Math.max(0, dt);
	}

	/**
	 * Moves the game on to {@code now} and returns what the other phone must hear: each entry is
	 * the fields of one "pong" packet.
	 */
	public List<Map<String, Object>> step(long now) {
		List<Map<String, Object>> out = new ArrayList<>(2);
		if (won() || lost()) return out;
		if (waiting) {
			if (!theirs && now >= serveAt) {
				// The serve leaves our paddle, a little to one side.
				double side = (luck.nextDouble() - 0.5) * SPEED;
				launch(myPad, side, -Math.sqrt(SPEED * SPEED - side * side), now);
				hits = 0;
				out.add(course("serve"));
			}
		} else if (!theirs && vy > 0) {
			double at = t0 + (MY_LINE - by) / vy * 1000;
			if (now >= at) {
				double x = fold(bx + vx * (at - t0) / 1000), reach = PAD_W / 2 + BALL;
				double off = (x - myPad) / reach;
				if (Math.abs(off) <= 1) {
					// Where it meets the paddle steers it; every hit makes it a little faster.
					double speed = Math.min(MAX_SPEED, Math.hypot(vx, vy) * FASTER);
					double nvx = Math.max(-0.8, Math.min(0.8, off * 0.75 + foldedWay(bx + vx * (at - t0) / 1000, vx) / speed * 0.25)) * speed;
					launch(x, nvx, -Math.sqrt(speed * speed - nvx * nvx), (long) at);
					hits++;
					out.add(course("hit"));
				} else {
					their++;
					waiting = true;
					theirs = false;
					serveAt = now + SERVE_MS;
					out.add(Json.map("e", "miss"));
				}
			}
		}
		if (Math.abs(myPad - sentPad) > 0.4 && now - padSentAt >= PAD_MS) {
			sentPad = myPad;
			padSentAt = now;
			out.add(Json.map("e", "pad", "x", round(W - myPad)));
		}
		return out;
	}

	private void launch(double x, double nvx, double nvy, long now) {
		bx = x;
		by = MY_LINE;
		vx = nvx;
		vy = nvy;
		t0 = now;
		waiting = false;
		theirs = true;
	}

	/** Our ball as they see it: the table turned around. */
	private Map<String, Object> course(String what) {
		return Json.map("e", what, "x", round(W - bx), "vx", round(-vx), "vy", round(-vy));
	}

	private static double round(double v) {
		return Math.round(v * 100) / 100.0;
	}

	/** What the other phone says. Anything that cannot be, or is not its turn to say, is ignored. */
	public void hear(Map<String, Object> p, long now) {
		if (won() || lost()) return;
		String e = Json.str(p.get("e"), "");
		switch (e) {
			case "pad" -> {
				double x = Json.dbl(p.get("x"), Double.NaN);
				if (x >= 0 && x <= W) theirPad = Math.max(PAD_W / 2, Math.min(W - PAD_W / 2, x));
			}
			case "hit", "serve" -> {
				if (!theirs || waiting != e.equals("serve")) return;
				double x = Json.dbl(p.get("x"), Double.NaN), nvx = Json.dbl(p.get("vx"), Double.NaN), nvy = Json.dbl(p.get("vy"), Double.NaN);
				double speed = Math.hypot(nvx, nvy);
				// Towards us, inside the table, no faster than the game allows and not along the net.
				if (!(x >= BALL && x <= W - BALL) || !(speed >= SPEED * 0.9 && speed <= MAX_SPEED * 1.01) || !(nvy >= speed * 0.55)) return;
				bx = x;
				by = THEIR_LINE;
				vx = nvx;
				vy = nvy;
				t0 = now;
				waiting = false;
				theirs = false;
				hits = e.equals("serve") ? 0 : hits + 1;
			}
			case "miss" -> {
				if (!theirs || waiting) return;
				mine++;
				waiting = true;
				theirs = true;
				serveAt = now + SERVE_MS;
			}
			default -> {
			}
		}
	}
}

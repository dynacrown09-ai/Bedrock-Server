package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.MessageBook;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Usage;
import com.dynacrown.pocketphone.phone.Wallpaper;
import com.dynacrown.pocketphone.phone.apps.BrickApp;
import com.dynacrown.pocketphone.phone.apps.CalcApp;
import com.dynacrown.pocketphone.phone.apps.MunchApp;
import com.dynacrown.pocketphone.phone.apps.ScreenTimeApp;

/** Checks of the logic that does not need the game. Run: java -cp preview/out/classes ...SelfTest */
public final class SelfTest {
	private static int failed;
	private static int passed;

	private static void eq(String what, Object expected, Object actual) {
		if (String.valueOf(expected).equals(String.valueOf(actual))) {
			passed++;
		} else {
			failed++;
			System.out.println("FAIL " + what + ": expected <" + expected + "> but got <" + actual + ">");
		}
	}

	private static int[] fill(int n, int value) {
		int[] a = new int[n];
		java.util.Arrays.fill(a, value);
		return a;
	}

	private static byte[] deflate(byte[] raw) {
		java.util.zip.Deflater d = new java.util.zip.Deflater();
		d.setInput(raw);
		d.finish();
		byte[] buf = new byte[raw.length + 64];
		int n = d.deflate(buf);
		d.end();
		return java.util.Arrays.copyOf(buf, n);
	}

	private static String calc(String... keys) {
		CalcApp c = new CalcApp();
		for (String k : keys) c.press(k);
		return c.display();
	}

	/** Both games, played with a controlled clock. */
	private static void games(Path tmp) throws Exception {
		// --- The maze itself: every crumb can be reached and the mobs can leave their den.
		String[] maze = MunchApp.maze();
		eq("maze rows", MunchApp.ROWS, maze.length);
		int startX = -1, startY = -1, crumbs = 0, starts = 0;
		for (int y = 0; y < maze.length; y++) {
			eq("maze row " + y + " width", MunchApp.COLS, maze[y].length());
			for (int x = 0; x < maze[y].length(); x++) {
				char c = maze[y].charAt(x);
				if (c == 'P') {
					startX = x;
					startY = y;
					starts++;
				}
				if (c == '.' || c == 'o') crumbs++;
				boolean edge = x == 0 || y == 0 || x == maze[y].length() - 1 || y == maze.length - 1;
				if (edge && c != '#') eq("maze edge closed at " + x + "," + y, '#', c);
			}
		}
		eq("maze has one start", 1, starts);
		boolean[][] seen = new boolean[maze.length][maze[0].length()];
		java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
		todo.add(new int[] {startX, startY});
		seen[startY][startX] = true;
		int found = 0;
		boolean denReached = false;
		while (!todo.isEmpty()) {
			int[] t = todo.poll();
			char c = maze[t[1]].charAt(t[0]);
			if (c == '.' || c == 'o') found++;
			if (c == 'G') denReached = true;
			int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
			for (int[] dd : d) {
				int nx = t[0] + dd[0], ny = t[1] + dd[1];
				if (maze[ny].charAt(nx) == '#' || seen[ny][nx]) continue;
				seen[ny][nx] = true;
				todo.add(new int[] {nx, ny});
			}
		}
		eq("every crumb can be reached", crumbs, found);
		eq("den connects to the maze", true, denReached);

		Sim sim = new Sim(tmp.resolve("games"), 1);
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		sim.host.manualNow = 5_000_000;

		// --- Munch
		MunchApp munch = new MunchApp(42);
		p.launch(munch);
		GameBot.run(sim, 1);
		eq("munch waits for a key", false, munch.playing());
		eq("munch start tile", startX + "," + startY, munch.playerX() + "," + munch.playerY());
		eq("munch crumbs at start", crumbs, munch.crumbsLeft());
		p.key(Key.D);
		eq("munch starts on D", true, munch.playing());
		GameBot.run(sim, 0.8);
		eq("munch D moves right", true, munch.playerX() > startX && munch.playerY() == startY);
		eq("munch eats crumbs", true, munch.score() >= 30 && munch.crumbsLeft() < crumbs);
		int x1 = munch.playerX();
		p.key(Key.A);
		GameBot.run(sim, 0.5);
		eq("munch A turns back left", true, munch.playerX() < x1);
		p.key(Key.P);
		int sx = munch.playerX(), sc = munch.score();
		GameBot.run(sim, 1);
		eq("munch P pauses", sx + " " + sc, munch.playerX() + " " + munch.score());
		p.key(Key.P);
		p.key(Key.S);
		GameBot.run(sim, 0.2);
		eq("munch resumes", true, munch.playing());
		p.pop();
		munch = new MunchApp(42);
		p.launch(munch);
		p.key(Key.W);
		GameBot.run(sim, 1);
		eq("munch W into a wall stays put", startX + "," + startY, munch.playerX() + "," + munch.playerY());
		// A long game with random steering: must end in "game over" without anything going wrong.
		java.util.Random r = new java.util.Random(3);
		Key[] dirs = {Key.W, Key.A, Key.S, Key.D};
		int best = 0;
		for (int i = 0; i < 4000 && !munch.gameOver(); i++) {
			p.key(dirs[r.nextInt(4)]);
			GameBot.run(sim, 0.25);
			best = Math.max(best, munch.score());
			if (munch.lives() < 0 || munch.lives() > 3) eq("munch lives in range", "0..3", munch.lives());
		}
		eq("munch ends in game over", true, munch.gameOver());
		eq("munch best score saved", best, p.store.score(MunchApp.SCORE_KEY));
		eq("munch scored something", true, best > 100);
		p.key(Key.SPACE);
		eq("munch restarts on Space", "false 0 3", munch.gameOver() + " " + munch.score() + " " + munch.lives());
		p.pop();

		// --- Brick Breaker
		BrickApp bricks = new BrickApp();
		p.launch(bricks);
		GameBot.run(sim, 0.5);
		int all = bricks.bricksLeft();
		eq("bricks waits for launch", false, bricks.ballInPlay());
		double x0 = bricks.paddleX();
		p.key(Key.RIGHT);
		GameBot.run(sim, 0.25);
		p.keyUp(Key.RIGHT);
		double moved = bricks.paddleX() - x0;
		eq("right arrow moves the paddle right", true, moved > 25 && moved < 45);
		GameBot.run(sim, 0.25);
		eq("paddle stops when the key is let go", x0 + moved, bricks.paddleX());
		p.key(Key.LEFT);
		GameBot.run(sim, 5);
		p.keyUp(Key.LEFT);
		eq("left arrow moves the paddle to the wall and no further", 3.0, bricks.paddleX());
		p.key(Key.SPACE);
		eq("space launches the ball", true, bricks.ballInPlay());
		GameBot.run(sim, 30);
		eq("an unattended ball is lost", true, bricks.lives() < 3 || bricks.gameOver());
		p.pop();
		bricks = new BrickApp();
		p.launch(bricks);
		GameBot.playBricks(sim, bricks, 600, 3);
		eq("bricks: keeping the paddle under the ball clears levels", true, bricks.level() >= 3);
		eq("bricks: score counts bricks", true, bricks.score() >= all * 10);
		eq("bricks: no life lost while following the ball", 3, bricks.lives());
		p.pop();
		// Lose on purpose and check the score is kept.
		bricks = new BrickApp();
		p.launch(bricks);
		GameBot.playBricks(sim, bricks, 6, 2);
		int got = bricks.score();
		for (int i = 0; i < 40 && !bricks.gameOver(); i++) {
			if (!bricks.ballInPlay()) p.key(Key.SPACE);
			GameBot.run(sim, 3);
		}
		eq("bricks ends in game over", true, bricks.gameOver());
		eq("bricks best score saved", true, p.store.score(BrickApp.SCORE_KEY) >= got && got > 0);
		p.close();
		eq("scores survive a restart", p.store.score(BrickApp.SCORE_KEY) + " " + best,
				Store.load(tmp.resolve("games")).score(BrickApp.SCORE_KEY) + " " + Store.load(tmp.resolve("games")).score(MunchApp.SCORE_KEY));

		// Letters typed into a text field must not reach a game or anything else as keys.
		eq("W is a typing key", true, Key.W.typing());
		eq("arrow is not a typing key", false, Key.LEFT.typing());
	}

	/** Screen time records, the home pages and the reminder. */
	private static void screenTime(Path tmp) throws Exception {
		long day = 86_400_000L;
		long t0 = 1_800_000_000_000L;
		Usage u = new Usage();
		u.add(t0, "Notes", 90_000);
		u.add(t0 + 1000, "Notes", 30_000);
		u.add(t0 + 2000, "GPS", 200_000);
		u.add(t0, "", 5000);
		u.add(t0, "Clock", -5);
		u.pickup(t0);
		u.pickup(t0);
		u.alert(t0);
		Usage.Day d = u.today(t0);
		eq("usage adds up per app", "120000 200000", d.apps.get("Notes") + " " + d.apps.get("GPS"));
		eq("usage total", 320_000L, d.total());
		eq("usage most used first", "[GPS, Notes]", d.ranked());
		eq("usage pickups and alerts", "2 1", d.pickups + " " + d.alerts);
		eq("usage: next day starts empty", 0L, u.today(t0 + day).total());
		eq("usage: yesterday is kept", 320_000L, u.day(u.lastDays(t0 + day, 2).get(0)).total());
		eq("usage: seven days listed, today last", "7 " + u.dayKey(t0), u.lastDays(t0, 7).size() + " " + u.lastDays(t0, 7).get(6));
		eq("usage: a day that was never recorded is empty, not null", 0L, u.day("2001-01-01").total());
		u.add(t0 + 2 * day, "GPS", 100_000);
		eq("usage average skips empty days", 210_000L, u.average(u.lastDays(t0 + 2 * day, 7)));
		eq("duration seconds", "45s", ScreenTimeApp.duration(45_999));
		eq("duration minutes", "24m", ScreenTimeApp.duration(24 * 60_000L + 5000));
		eq("duration hours", "1h 05m", ScreenTimeApp.duration(65 * 60_000L));
		eq("limit text", "Off 30 min 2 h", ScreenTimeApp.limitText(0) + " " + ScreenTimeApp.limitText(30) + " " + ScreenTimeApp.limitText(120));

		// The reminder comes once a day, and again after the choice is changed.
		Usage r = new Usage();
		r.add(t0, "Notes", 14 * 60_000L);
		eq("no reminder when off", false, r.limitReached(t0));
		r.nextLimit();
		eq("first choice is 15 minutes", 15, r.limitMinutes);
		eq("no reminder below the limit", false, r.limitReached(t0));
		r.add(t0, "Notes", 61_000);
		eq("reminder when the limit is passed", true, r.limitReached(t0));
		eq("reminder only once a day", false, r.limitReached(t0 + 1000));
		r.add(t0 + day, "Notes", 16 * 60_000L);
		eq("reminder again the next day", true, r.limitReached(t0 + day));
		for (int i = 0; i < Usage.LIMITS.length - 1; i++) r.nextLimit();
		eq("choices come round to off", 0, r.limitMinutes);

		// Only two weeks are kept.
		Usage old = new Usage();
		for (int i = 0; i < 30; i++) old.add(t0 + i * day, "Notes", 1000);
		eq("old days are dropped", "0 1000", old.day(old.dayKey(t0)).total() + " " + old.day(old.dayKey(t0 + 29 * day)).total());

		// In the phone: time counts while it is out, for the app on screen.
		Path dir = tmp.resolve("usage");
		Sim sim = new Sim(dir, 1);
		long now = t0 + 5 * day + 3_600_000L;
		sim.host.manualNow = now;
		Phone p = sim.phone;
		Usage pu = p.store.usage;
		eq("new phone has the moving wallpaper", true, Wallpaper.live(p.store.wallpaper));
		sim.openPhone();
		p.unlock();
		for (int i = 0; i < 100; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
		eq("home screen time", 5000L, pu.today(sim.host.manualNow).apps.get("Home screen"));
		p.launch(new ScreenTimeApp());
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 50;
			sim.renderPixels(-100, -100);
			sim.tick();
		}
		eq("app time", 3000L, pu.today(sim.host.manualNow).apps.get("Screen Time"));
		p.launch(new com.dynacrown.pocketphone.phone.apps.ChatApp(FakeHost.ALEX));
		for (int i = 0; i < 20; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
		eq("a chat counts as Messages", 1000L, pu.today(sim.host.manualNow).apps.get("Messages"));
		sim.host.manualNow += 600_000;
		sim.tick();
		eq("a long standstill counts as one second at most", 2000L, pu.today(sim.host.manualNow).apps.get("Messages"));
		eq("one pickup so far", 1, pu.today(sim.host.manualNow).pickups);
		long before = pu.today(sim.host.manualNow).total();
		sim.closePhone();
		for (int i = 0; i < 100; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
		eq("no time counts while the phone is put away", before, pu.today(sim.host.manualNow).total());
		sim.openPhone();
		eq("taking it out again is a second pickup", 2, pu.today(sim.host.manualNow).pickups);
		int alerts = pu.today(sim.host.manualNow).alerts;
		sim.host.incoming(FakeHost.STEVE, "hello");
		for (int i = 0; i < 5; i++) sim.tick();
		eq("a message counts as an alert", alerts + 1, pu.today(sim.host.manualNow).alerts);

		// The daily limit shows a notice.
		p.unlock();
		p.goHome();
		pu.limitMinutes = 15;
		pu.add(sim.host.manualNow, "Munch", 15 * 60_000L);
		int notices = p.notices.size();
		sim.host.manualNow += 50;
		sim.tick();
		eq("limit notice", "Screen Time", p.notices.size() > notices ? p.notices.get(0).title() : "none");
		sim.host.manualNow += 50;
		sim.tick();
		eq("limit notice only once", "Screen Time", p.notices.size() > 1 && p.notices.get(1).title().equals("Screen Time") ? "twice" : p.notices.get(0).title());

		// Saved and read back.
		p.close();
		Usage back = Store.load(dir).usage;
		eq("usage survives a restart", pu.today(sim.host.manualNow).total() + " " + pu.today(sim.host.manualNow).pickups + " 15",
				back.today(sim.host.manualNow).total() + " " + back.today(sim.host.manualNow).pickups + " " + back.limitMinutes);
		eq("reminder is not repeated after a restart", false, back.limitReached(sim.host.manualNow));
		Files.writeString(dir.resolve("phone.json"), "{\"usage\":{\"limit\":17,\"days\":{\"nonsense\":{},\"2026-01-05\":{\"apps\":{\"Notes\":\"x\",\"GPS\":-4,\"Clock\":5000}}}}}");
		Usage odd = Store.load(dir).usage;
		eq("odd saved usage is cleaned up", "0 5000", odd.limitMinutes + " " + odd.day("2026-01-05").total());

		// Home pages: the games are on the second page.
		sim.openPhone();
		p.unlock();
		p.goHome();
		eq("home has two pages", 2, com.dynacrown.pocketphone.phone.apps.HomeScreen.pages());
		p.key(Key.RIGHT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		p.mouseDown(25, 64);
		p.mouseUp(25, 64);
		eq("first icon on the second page is Brick Breaker", "Brick Breaker", p.current().title());
		p.goHome();
		p.mouseDown(100, 100);
		p.mouseMove(80, 100);
		p.mouseMove(60, 100);
		p.mouseUp(60, 100);
		p.key(Key.LEFT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		p.mouseDown(25, 64);
		p.mouseUp(25, 64);
		eq("first icon on the first page is DynaBook", "DynaBook", p.current().title());
		p.goHome();
		p.mouseDown(100, 100);
		p.mouseMove(80, 100);
		p.mouseMove(60, 100);
		p.mouseUp(60, 100);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		p.mouseDown(63, 64);
		p.mouseUp(63, 64);
		eq("a swipe to the left shows the games page", "Munch", p.current().title());
	}

	/** Every wallpaper draws at any size and time; the moving ones move and repeat after a minute. */
	private static void wallpapers() {
		int most = 0;
		for (int i = 0; i < Wallpaper.NAMES.length; i++) {
			ImageGfx a = new ImageGfx(Phone.W, Phone.H, 1);
			ImageGfx b = new ImageGfx(Phone.W, Phone.H, 1);
			ImageGfx c = new ImageGfx(Phone.W, Phone.H, 1);
			Wallpaper.draw(a, i, 0, 0, Phone.W, Phone.H, 0);
			Wallpaper.draw(b, i, 0, 0, Phone.W, Phone.H, 0.4);
			Wallpaper.draw(c, i, 0, 0, Phone.W, Phone.H, 60);
			boolean moves = !java.util.Arrays.equals(a.px, b.px);
			eq("wallpaper " + Wallpaper.NAMES[i] + " moves", Wallpaper.live(i), moves);
			eq("wallpaper " + Wallpaper.NAMES[i] + " repeats after a minute", true, java.util.Arrays.equals(a.px, c.px));
			for (double t = 0; t < 60; t += 0.37) {
				ImageGfx g = new ImageGfx(Phone.W, Phone.H, 1);
				Wallpaper.draw(g, i, 0, 0, Phone.W, Phone.H, t);
				most = Math.max(most, g.rects);
				Wallpaper.draw(g, i, 3, 5, 32, 44, t);
				Wallpaper.draw(g, i, 0, 0, 1, 1, t);
			}
		}
		eq("wallpapers stay cheap to draw", true, most < 900);
		System.out.println("most rectangles in a wallpaper: " + most);
	}

	/** The picture sent to the browser must decode to exactly what was drawn. */
	private static void frames(Path tmp) throws Exception {
		Sim sim = new Sim(tmp.resolve("frames"), 1);
		sim.demoData();
		sim.host.moving = false;
		sim.openPhone();
		int n = Sim.VW * Sim.VH;
		int[] browser = new int[n];
		int[] has = null;
		java.util.Random r = new java.util.Random(11);
		int whole = 0, total = 0, count = 0;
		boolean same = true;
		for (int i = 0; i < 1500; i++) {
			int x = r.nextInt(Phone.W), y = r.nextInt(Phone.H);
			if (!sim.open) sim.openPhone();
			int[] px = sim.renderPixels(x, y);
			byte[] f = FrameCodec.encode(px, has, Sim.VW, Sim.VH, i % 7 == 0 ? "click,notify" : "");
			if (has == null) {
				has = new int[n];
				whole = f.length;
			} else {
				total += f.length;
				count++;
			}
			System.arraycopy(px, 0, has, 0, n);
			FrameCodec.decode(f, browser);
			if (!java.util.Arrays.equals(browser, px)) same = false;
			if (r.nextInt(3) == 0) {
				sim.phone.mouseDown(x, y);
				sim.phone.mouseUp(x, y);
			}
			if (r.nextInt(40) == 0) sim.phone.goHome();
			sim.tick();
		}
		eq("frames decode to what was drawn", true, same);
		eq("a whole picture is small", true, whole < 60_000);
		eq("changes are much smaller than a whole picture", true, total / count < whole / 4);
		System.out.println("frame sizes: whole picture " + whole + " bytes, average change " + total / count + " bytes");
	}

	public static void main(String[] args) throws Exception {
		// --- JSON
		String tricky = "a\"b\\c\n\t\u00e9\u4e2d \ud83d\ude00";
		Map<String, Object> m = Json.readObject(Json.write(Json.map("s", tricky, "n", 12345678901L, "neg", -7, "b", true, "l", List.of(1, "x"), "o", Json.map("k", "v"))));
		eq("json string", tricky, Json.str(m.get("s"), ""));
		eq("json long", 12345678901L, Json.num(m.get("n"), 0));
		eq("json negative", -7L, Json.num(m.get("neg"), 0));
		eq("json bool", true, Json.bool(m.get("b"), false));
		eq("json list", 2, Json.list(m.get("l")).size());
		eq("json nested", "v", Json.str(Json.obj(m.get("o")).get("k"), ""));
		eq("json garbage gives empty object", 0, Json.readObject("{not json").size());
		eq("json wrong type default", "d", Json.str(m.get("n"), "d"));

		// --- Messages on the server
		List<String> sent = new ArrayList<>();
		long[] now = {1_000_000};
		MessageBook book = new MessageBook((id, json) -> sent.add(id + " " + json), () -> now[0]);
		book.join("A", "Ann");
		book.join("B", "Bob");
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "  hi \u00a7cthere\n ")));
		eq("message delivered to both", 2, sent.size());
		Map<String, Object> toB = Json.readObject(sent.get(0).substring(2));
		eq("message type", Protocol.MSG, Json.str(toB.get("t"), ""));
		eq("message text cleaned", "hi cthere", Json.str(toB.get("x"), ""));
		eq("message sender from connection", "A", Json.str(toB.get("f"), ""));
		eq("message time", 1_000_000L, Json.num(toB.get("ts"), 0));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "x", "f", "B")));
		eq("sender cannot be forged", "A", Json.str(Json.readObject(sent.get(0).substring(2)).get("f"), ""));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "Z", "text", "x")));
		eq("unknown recipient gives error", Protocol.ERROR, Json.str(Json.readObject(sent.get(0).substring(2)).get("t"), ""));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "x")));
		eq("cannot message yourself", Protocol.ERROR, Json.str(Json.readObject(sent.get(0).substring(2)).get("t"), ""));
		sent.clear();
		book.handle("Q", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "x")));
		eq("unknown sender ignored", 0, sent.size());
		book.handle("A", "x".repeat(Protocol.MAX_C2S_CHARS + 1));
		book.handle("A", "[1,2]");
		book.handle("A", null);
		eq("bad packets ignored", 0, sent.size());
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "y".repeat(1000))));
		eq("long text cut", Protocol.MAX_TEXT, Json.str(Json.readObject(sent.get(0).substring(2)).get("x"), "").length());
		sent.clear();
		for (int i = 0; i < 10; i++) book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "spam" + i)));
		long errors = sent.stream().filter(s -> s.contains("\"error\"")).count();
		eq("rate limit kicks in", true, errors > 0 && errors < 10);
		now[0] += 10_000;
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "later")));
		eq("rate limit recovers", 2, sent.size());
		for (int i = 0; i < Protocol.HISTORY_KEPT + 50; i++) {
			now[0] += 5000;
			book.handle("B", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "m" + i)));
		}
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.HELLO)));
		Map<String, Object> sync = Json.readObject(sent.get(0).substring(2));
		eq("sync type", Protocol.SYNC, Json.str(sync.get("t"), ""));
		eq("sync sends recent history only", Protocol.HISTORY_SYNCED, Json.list(Json.obj(Json.list(sync.get("convs")).get(0)).get("msgs")).size());
		eq("sync fits packet limit", true, sent.get(0).length() < Protocol.MAX_S2C_CHARS);
		Path tmp = Files.createTempDirectory("pp-test");
		book.save(tmp.resolve("messages.json"));
		MessageBook again = new MessageBook((id, json) -> sent.add(id + " " + json), () -> now[0]);
		again.load(tmp.resolve("messages.json"));
		eq("saved messages reload identically", book.toJson(), again.toJson());
		again.join("C", "Cy");
		sent.clear();
		again.handle("C", Json.write(Json.map("t", Protocol.HELLO)));
		eq("stranger sees no conversations", 0, Json.list(Json.readObject(sent.get(0).substring(2)).get("convs")).size());
		Files.writeString(tmp.resolve("bad.json"), "{{{");
		boolean threw = false;
		try {
			new MessageBook((a, b) -> { }, () -> 0).load(tmp.resolve("bad.json"));
		} catch (java.io.IOException e) {
			threw = true;
		}
		eq("damaged save reported", true, threw);
		eq("damaged save set aside", true, Files.exists(tmp.resolve("bad.json.broken")));

		// --- DynaBook on the server
		List<String> ds = new ArrayList<>();
		long[] dnow = {5_000_000};
		com.dynacrown.pocketphone.core.PhoneServer srv = new com.dynacrown.pocketphone.core.PhoneServer((id, json) -> ds.add(id + " " + json), () -> dnow[0]);
		srv.join("A", "Ann");
		srv.join("B", "Bob");
		srv.join("C", "Cy");
		int[] pic = new int[Protocol.IMG_W * Protocol.IMG_H];
		java.util.Random noise = new java.util.Random(1);
		for (int i = 0; i < pic.length; i++) pic[i] = 0xFF000000 | noise.nextInt(0x1000000);
		String worst = com.dynacrown.pocketphone.phone.Social.encode(pic);
		eq("noisy photo still fits the limit", true, worst.length() <= Protocol.IMG_MAX_CHARS);
		int[] round = com.dynacrown.pocketphone.phone.Social.decode(worst);
		eq("photo survives the round trip (4 bits per channel)", true, round != null && (round[7] & 0xF0F0F0) == (pic[7] & 0xF0F0F0) && (round[999] & 0xF0F0F0) == (pic[999] & 0xF0F0F0));
		eq("white stays white", 0xFFFFFFFF, com.dynacrown.pocketphone.phone.Social.decode(com.dynacrown.pocketphone.phone.Social.encode(fill(pic.length, 0xFFFFFFFF)))[0]);
		eq("garbage photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode("AAAA"));
		eq("non-base64 photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode("<script>"));
		String shortPic = java.util.Base64.getEncoder().encodeToString(deflate(new byte[100]));
		eq("too-short photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode(shortPic));
		String longPic = java.util.Base64.getEncoder().encodeToString(deflate(new byte[Protocol.IMG_W * Protocol.IMG_H * 3 + 50]));
		eq("too-long photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode(longPic));

		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", " hello\nworld \u00a7k ", "img", worst, "a", "B", "id", 99)));
		eq("post reaches everyone online", 3, ds.size());
		Map<String, Object> np = Json.readObject(ds.get(1).substring(2));
		eq("post type", Protocol.DB_NEW, Json.str(np.get("t"), ""));
		eq("post author from connection", "A", Json.str(np.get("a"), ""));
		eq("post id from server", 1L, Json.num(np.get("id"), 0));
		eq("post keeps line break, drops formatting code", "hello\nworld k", Json.str(np.get("x"), ""));
		eq("post announces photo without sending it", true, np.get("img"));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "again")));
		eq("second post too soon is refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		dnow[0] += 60_000;
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "x", "img", "not base64 !!")));
		eq("bad photo refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "x", "img", "A".repeat(Protocol.IMG_MAX_CHARS + 4))));
		eq("oversized photo refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "   ")));
		eq("empty post ignored", 0, ds.size());
		srv.handle("B", "z".repeat(Protocol.MAX_C2S_CHARS + 1));
		eq("oversized packet ignored", 0, ds.size());

		dnow[0] += 60_000;
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("like tells everyone and notifies the author", 4, ds.size());
		eq("like count", 1L, Json.num(Json.readObject(ds.get(0).substring(2)).get("likes"), 0));
		eq("author is told who liked", true, ds.get(3).startsWith("A ") && ds.get(3).contains("\"like\"") && ds.get(3).contains("\"from\":\"B\""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("second tap removes the like", 0L, Json.num(Json.readObject(ds.get(0).substring(2)).get("likes"), -1));
		eq("unlike does not notify", 3, ds.size());
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("liking your own post does not notify you", 3, ds.size());
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 12345)));
		eq("like on missing post ignored", 0, ds.size());
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_COMMENT, "id", 1, "text", "  nice\nplace  ")));
		eq("comment text cleaned", "nice place", Json.str(Json.readObject(ds.get(0).substring(2)).get("x"), ""));
		ds.clear();
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_OPEN, "id", 1)));
		Map<String, Object> det = Json.readObject(ds.get(0).substring(2));
		eq("detail carries the photo", worst, Json.str(det.get("img"), ""));
		eq("detail carries the comments", 1, Json.list(det.get("comments")).size());
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_DELETE, "id", 1)));
		eq("cannot delete someone else's post", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));

		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "add")));
		eq("request notifies the other player", true, ds.stream().anyMatch(x -> x.startsWith("B ") && x.contains("\"request\"")));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "accept")));
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_SYNC)));
		Map<String, Object> stA = Json.readObject(ds.get(ds.size() - 1).substring(2));
		eq("you cannot accept your own request", 0, Json.list(stA.get("friends")).size());
		eq("request shows as sent", "[B]", Json.list(stA.get("out")).toString());
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "accept")));
		ds.clear();
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_SYNC)));
		eq("accepting without a request does nothing", 0, Json.list(Json.readObject(ds.get(0).substring(2)).get("friends")).size());
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "A", "op", "accept")));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_SYNC)));
		Map<String, Object> stB = Json.readObject(ds.get(0).substring(2));
		eq("accepted request makes friends", "[A]", Json.list(stB.get("friends")).toString());
		eq("request list cleared", 0, Json.list(stB.get("in")).size());
		eq("state lists the post with my like state", false, Json.obj(Json.list(stB.get("posts")).get(0)).get("liked"));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "A", "op", "add")));
		eq("cannot befriend yourself", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));

		dnow[0] += 60_000;
		ds.clear();
		for (int i = 0; i < 30; i++) srv.handle("C", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("spamming likes is rate limited", true, ds.stream().anyMatch(x -> x.contains("Slow down")));
		Path sdir = Files.createTempDirectory("pp-social");
		srv.save(sdir);
		eq("nothing left to save afterwards", false, srv.dirty());
		com.dynacrown.pocketphone.core.PhoneServer srv2 = new com.dynacrown.pocketphone.core.PhoneServer((id, json) -> ds.add(id + " " + json), () -> dnow[0]);
		srv2.load(sdir);
		eq("DynaBook reloads identically", srv.social.toJson(), srv2.social.toJson());
		srv2.join("A", "Ann");
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_DELETE, "id", 1)));
		eq("author can delete after a restart", true, ds.get(0).contains(Protocol.DB_GONE));
		dnow[0] += 60_000;
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "new")));
		eq("ids are not reused after a restart", 2L, Json.num(Json.readObject(ds.get(0).substring(2)).get("id"), 0));
		for (int i = 0; i < Protocol.POSTS_KEPT + 20; i++) {
			dnow[0] += 60_000;
			srv2.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "p" + i)));
		}
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_SYNC)));
		eq("feed sync is limited", Protocol.POSTS_SYNCED, Json.list(Json.readObject(ds.get(0).substring(2)).get("posts")).size());
		Files.writeString(sdir.resolve("dynabook.json"), "][");
		boolean dthrew = false;
		try {
			new com.dynacrown.pocketphone.core.PhoneServer((a, b) -> { }, () -> 0).load(sdir);
		} catch (java.io.IOException e) {
			dthrew = true;
		}
		eq("damaged DynaBook save reported and set aside", true, dthrew && Files.exists(sdir.resolve("dynabook.json.broken")));

		// --- Calculator
		eq("calc add", "5", calc("2", "+", "3", "="));
		eq("calc chain", "20", calc("2", "+", "3", "x", "4", "="));
		eq("calc decimals", "0.3", calc("0", ".", "1", "+", "0", ".", "2", "="));
		eq("calc divide", "2.5", calc("5", "/", "2", "="));
		eq("calc divide by zero", "Error", calc("5", "/", "0", "="));
		eq("calc recovers after error", "7", calc("5", "/", "0", "=", "7"));
		eq("calc negate", "-12", calc("1", "2", "+/-"));
		eq("calc percent", "0.5", calc("5", "0", "%"));
		eq("calc backspace", "1", calc("1", "2", "<"));
		eq("calc operator change", "6", calc("2", "+", "x", "3", "="));
		// Results longer than the display are shortened to 8 significant digits.
		eq("calc thirds", "0.33333333", calc("1", "/", "3", "="));
		// Entry stops at 12 digits, so the 13th zero is ignored on both sides.
		eq("calc big", "1E+22", calc("1", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "x", "1", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "="));
		eq("calc equals alone", "42", calc("4", "2", "="));
		eq("calc clear", "0", calc("9", "+", "9", "C"));

		// --- Text field
		TextField f = new TextField(10, false);
		f.typed("hello");
		f.key(Key.LEFT, null);
		f.key(Key.BACKSPACE, null);
		eq("field backspace mid-text", "helo", f.text());
		f.key(Key.HOME, null);
		f.key(Key.DELETE, null);
		eq("field delete at start", "elo", f.text());
		f.key(Key.END, null);
		f.typed("1234567890");
		eq("field length limit", 10, f.text().length());
		f.clear();
		f.typed("a\nb\u00a7c\u0007");
		eq("field filters control characters", "a bc", f.text());
		f.clear();
		f.key(Key.PASTE, "pasted");
		eq("field paste", "pasted", f.text());
		f.clear();
		f.typed("\ud83d\ude00");
		f.key(Key.BACKSPACE, null);
		eq("field removes whole emoji", "", f.text());
		eq("field enter not used on one line", false, f.key(Key.ENTER, null));

		// --- Storage
		Store st = Store.load(tmp);
		st.wallpaper = 3;
		st.clock24 = false;
		Store.Note n = new Store.Note();
		n.text = "line1\nline \"2\"";
		n.time = 77;
		st.notes.add(n);
		Store.Waypoint w = new Store.Waypoint();
		w.name = "Base";
		w.x = -5;
		w.y = 64;
		w.z = 900;
		w.dim = "minecraft:the_nether";
		st.waypoints("world one").add(w);
		eq("store saves", true, st.save());
		Store back = Store.load(tmp);
		eq("store wallpaper", 3, back.wallpaper);
		eq("store toggle", false, back.clock24);
		eq("store note", n.text, back.notes.get(0).text);
		eq("store waypoint", "Base -5 64 900 minecraft:the_nether", back.waypoints("world one").stream().map(x -> x.name + " " + x.x + " " + x.y + " " + x.z + " " + x.dim).findFirst().orElse(""));
		eq("store other world empty", 0, back.waypoints("elsewhere").size());
		Files.writeString(tmp.resolve("phone.json"), "garbage");
		Store broken = Store.load(tmp);
		eq("damaged store starts fresh", 0, broken.notes.size());
		eq("damaged store reported", true, broken.lastError != null);

		// --- Layout helpers and a full walk through the phone
		ImageGfx g = new ImageGfx(10, 10, 1);
		eq("wrap splits long word", true, Draw.wrap(g, "x".repeat(80), 40).size() > 5);
		for (String l : Draw.wrap(g, "the quick brown fox jumps over the lazy dog " + "y".repeat(40), 50)) {
			if (g.textWidth(l) > 50) eq("wrapped line fits", "<=50", g.textWidth(l));
		}
		eq("fit shortens", true, g.textWidth(Draw.fit(g, "a very long label indeed", 40)) <= 40);
		Sim sim = new Sim(tmp.resolve("sim"), 1);
		sim.demoData();
		sim.openPhone();
		Phone p = sim.phone;
		// Tap everywhere on every screen reachable from home: nothing may throw.
		java.util.Random r = new java.util.Random(7);
		for (int i = 0; i < 12000; i++) {
			int x = r.nextInt(Phone.W), y = r.nextInt(Phone.H);
			if (!sim.open) sim.openPhone();
			sim.render(x, y);
			switch (r.nextInt(12)) {
				case 0 -> p.typed(String.valueOf((char) (32 + r.nextInt(95))));
				case 1 -> p.key(Key.values()[r.nextInt(Key.values().length)]);
				case 2 -> p.scroll(x, y, r.nextInt(7) - 3);
				case 3 -> {
					p.mouseDown(x, y);
					p.mouseMove(x, y + r.nextInt(120) - 60);
					p.mouseUp(x, y);
				}
				case 4 -> {
					if (r.nextBoolean()) sim.host.incoming(FakeHost.ALEX, "ping " + i);
					else sim.host.friendPosts();
				}
				default -> {
					p.mouseDown(x, y);
					p.mouseUp(x, y);
				}
			}
			sim.tick();
		}
		passed++;
		games(tmp);
		frames(tmp);
		screenTime(tmp);
		wallpapers();
		System.out.println("random walk finished; open=" + sim.open + ", notes=" + p.store.notes.size() + ", waypoints=" + p.store.waypoints("preview").size());

		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}

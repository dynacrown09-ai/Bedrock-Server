package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.MessageBook;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Assistant;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Installer;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Usage;
import com.dynacrown.pocketphone.phone.Wallpaper;
import com.dynacrown.pocketphone.phone.apps.BrickApp;
import com.dynacrown.pocketphone.phone.apps.CalcApp;
import com.dynacrown.pocketphone.phone.apps.CameraApp;
import com.dynacrown.pocketphone.phone.apps.Catalog;
import com.dynacrown.pocketphone.phone.apps.DashApp;
import com.dynacrown.pocketphone.phone.apps.GalleryApp;
import com.dynacrown.pocketphone.phone.apps.GptApp;
import com.dynacrown.pocketphone.phone.apps.GptChatsApp;
import com.dynacrown.pocketphone.phone.apps.GptSetupApp;
import com.dynacrown.pocketphone.phone.apps.LightApp;
import com.dynacrown.pocketphone.phone.apps.MergeApp;
import com.dynacrown.pocketphone.phone.apps.RadarApp;
import com.dynacrown.pocketphone.phone.apps.SnakeApp;
import com.dynacrown.pocketphone.phone.apps.StoreApp;
import com.dynacrown.pocketphone.phone.apps.TrackerApp;
import com.dynacrown.pocketphone.phone.apps.VideoApp;
import com.dynacrown.pocketphone.phone.apps.MunchApp;
import com.dynacrown.pocketphone.phone.apps.ScreenTimeApp;

/** Checks of the logic that does not need the game. Run: java -cp preview/out/classes ...SelfTest */
public final class SelfTest {
	private static int failed;
	private static int passed;

	static void check(String what, Object expected, Object actual) {
		eq(what, expected, actual);
	}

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
		p.key(Key.DOWN);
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
		Key[] dirs = {Key.W, Key.A, Key.DOWN, Key.D};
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
		eq("new phone has a still wallpaper", false, Wallpaper.live(p.store.wallpaper));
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
		eq("home has two pages", 2, p.home().pages());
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
	/** The DynaAPP Store and the apps that come from it. */
	private static void store(Path tmp) throws Exception {
		eq("store has twenty-one apps", 21, Catalog.ITEMS.size());
		java.util.Set<String> ids = new java.util.HashSet<>(), names = new java.util.HashSet<>();
		for (Catalog.Item i : Catalog.ITEMS) {
			ids.add(i.id());
			names.add(i.name());
			eq(i.name() + " can be opened", true, i.make().get() != null);
			eq(i.name() + " label fits under an icon", true, i.label().length() <= 7);
		}
		eq("store ids and names are all different", "21 21", ids.size() + " " + names.size());
		eq("unknown app is not in the store", null, Catalog.find("nope"));
		eq("size text", "860 KB|1.2 MB", Catalog.sizeText(860) + "|" + Catalog.sizeText(1200));

		Installer in = new Installer();
		eq("download time grows with size", "1200 2040", Installer.duration(0) + " " + Installer.duration(420));
		eq("download starts", true, in.start("radar", 420, 10_000));
		eq("download does not start twice", false, in.start("radar", 420, 10_500));
		eq("half way", 0.5, in.progress("radar", 11_020));
		eq("nothing finished yet", 0, in.finished(11_020).size());
		eq("finished", "[radar]", in.finished(12_040));
		eq("finished only once", false, in.busy());
		in.start("snake", 240, 0);
		in.cancel("snake");
		eq("cancelled", -1.0, in.progress("snake", 5));

		Path dir = Files.createTempDirectory(tmp, "store");
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		eq("new phone has no store apps", 0, p.store.apps().size());
		Catalog.Item radar = Catalog.find(Catalog.RADAR);
		p.installer.start(radar.id(), radar.sizeKb(), sim.host.manualNow);
		sim.tick();
		eq("not installed while downloading", false, p.store.installed(Catalog.RADAR));
		sim.host.manualNow += Installer.duration(radar.sizeKb());
		sim.tick();
		eq("installed when the download ends", true, p.store.installed(Catalog.RADAR));
		eq("installed apps are saved", "[radar]", Store.load(dir).apps().toString());
		for (Catalog.Item i : Catalog.ITEMS) p.store.install(i.id());
		eq("an app cannot be installed twice", Catalog.ITEMS.size(), p.store.apps().size());
		eq("twenty store apps, two games and the phone's own nine fill four more pages", 5, p.home().pages());
		p.goHome();
		p.key(Key.RIGHT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		p.mouseDown(101, 64);
		p.mouseUp(101, 64);
		eq("third icon on the second page is the first store app", "Mob Checker", p.current().title());
		p.goHome();
		eq("removing an app", true, p.store.uninstall(Catalog.TORCH));
		eq("removed app is gone", false, p.store.installed(Catalog.TORCH));
		Files.writeString(dir.resolve("phone.json"), "{\"apps\":[\"snake\",\"snake\",7,\"\",\"from-a-newer-version\"]}");
		Store odd = Store.load(dir);
		eq("odd saved app list is cleaned up", "[snake, from-a-newer-version]", odd.apps().toString());

		// Monster alarm: needs the app, a monster within 10 blocks, and stays quiet afterwards.
		sim.host.events.clear();
		for (int i = 0; i < 40; i++) sim.tick();
		eq("no alarm in an empty world", false, sim.host.events.contains("sound:alarm"));
		sim.closePhone();
		sim.host.lurk();
		int alarms = 0;
		for (int i = 0; i < 200; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			alarms += java.util.Collections.frequency(sim.host.events, "sound:alarm");
			sim.host.events.clear();
		}
		eq("one alarm when a monster comes close, with the phone put away", 1, alarms);
		eq("the alarm is shown outside the phone", "Monster nearby", sim.host.alertTitle);
		p.store.uninstall(Catalog.RADAR);
		for (int i = 0; i < 400; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
		sim.host.events.clear();
		sim.host.lurk();
		for (int i = 0; i < 200; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
		eq("no alarm without the app", false, sim.host.events.contains("sound:alarm"));
		sim.host.emptyWorld = false;

		eq("radar levels", RadarApp.SAFE + " " + RadarApp.DANGER + " " + RadarApp.DANGER + " " + RadarApp.CAUTION + " " + RadarApp.SAFE,
				RadarApp.level(-1) + " " + RadarApp.level(3) + " " + RadarApp.level(10) + " " + RadarApp.level(24) + " " + RadarApp.level(24.5));
		Sim fresh = new Sim(Files.createTempDirectory(tmp, "mobs"), 1);
		List<TrackerApp.Kind> kinds = TrackerApp.kinds(fresh.host, TrackerApp.RANGE);
		int sheep = 0, total = 0;
		double before = -1;
		boolean ordered = true;
		for (TrackerApp.Kind k : kinds) {
			if (k.name().equals("Sheep")) sheep = k.count();
			total += k.count();
			double d = k.nearest().distance(fresh.host.x(), fresh.host.y(), fresh.host.z());
			if (d < before) ordered = false;
			before = d;
		}
		eq("tracker counts the sheep", 3, sheep);
		eq("tracker lists every creature once", fresh.host.nearbyMobs(TrackerApp.RANGE).size(), total);
		eq("tracker lists the closest kind first", true, ordered);
		eq("height text", "On your level|3 blocks above you|1 block below you",
				TrackerApp.heightText(0.3) + "|" + TrackerApp.heightText(3.2) + "|" + TrackerApp.heightText(-1));
		String ow = "minecraft:overworld";
		eq("light: a torch makes it safe", LightApp.SAFE, LightApp.verdict(9, 0, true, false, ow));
		eq("light: open sky by day", LightApp.SAFE_BY_DAY, LightApp.verdict(0, 15, false, false, ow));
		eq("light: open sky at night", LightApp.SPAWNS, LightApp.verdict(0, 15, true, false, ow));
		eq("light: a dark cave", LightApp.SPAWNS, LightApp.verdict(0, 0, false, false, ow));
		eq("light: thunder", LightApp.SPAWNS, LightApp.verdict(0, 15, false, true, ow));
		eq("light: no verdict in the Nether", LightApp.UNKNOWN, LightApp.verdict(0, 0, false, false, "minecraft:the_nether"));
		eq("light: no verdict without a reading", LightApp.UNKNOWN, LightApp.verdict(-1, 15, false, false, ow));

		// Ore Merge: the sliding rules.
		sim.openPhone();
		p.unlock();
		MergeApp m = new MergeApp(5);
		p.launch(m);
		m.set(1, 1, 1, 1,  2, 0, 2, 0,  0, 0, 0, 3,  4, 5, 4, 5);
		eq("merge: slide left", true, m.move(MergeApp.LEFT));
		eq("merge: pairs fuse once each", "2 2", m.cell(0, 0) + " " + m.cell(1, 0));
		eq("merge: gaps close before fusing", 3, m.cell(0, 1));
		eq("merge: a single ore slides", 3, m.cell(0, 2));
		eq("merge: different neighbours stay", "4 5 4 5", m.cell(0, 3) + " " + m.cell(1, 3) + " " + m.cell(2, 3) + " " + m.cell(3, 3));
		eq("merge: score is 2^rank for each fusion", 4 + 4 + 8, m.score());
		m.set(1, 2, 1, 2,  2, 1, 2, 1,  1, 2, 1, 2,  2, 1, 2, 1);
		eq("merge: a full board without pairs is over", true, m.gameOver());
		eq("merge: no move when over", false, m.move(MergeApp.UP));
		MergeApp last = new MergeApp(5);
		p.launch(last);
		// One fusion is left; the ore that appears afterwards fills the board.
		last.set(3, 3, 5, 4,  5, 4, 5, 4,  4, 5, 4, 5,  5, 4, 5, 4);
		eq("merge: the last move", "true true 16", last.move(MergeApp.LEFT) + " " + last.gameOver() + " " + last.score());
		eq("merge: best score is kept", 16, p.store.score(MergeApp.SCORE_KEY));
		p.pop();
		eq("merge: ore names", "Coal Netherite", MergeApp.oreName(1) + " " + MergeApp.oreName(MergeApp.GOAL));
		p.pop();

		// Snake: straight on into the wall.
		SnakeApp sn = new SnakeApp(3);
		p.launch(sn);
		sim.renderPixels(-100, -100);
		eq("snake waits for a key", false, sn.playing());
		p.key(Key.SPACE);
		eq("snake starts", true, sn.playing());
		int x0 = sn.headX();
		for (int i = 0; i < 40 && !sn.gameOver(); i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		eq("snake moves right", true, sn.headX() > x0);
		p.key(Key.LEFT);
		for (int i = 0; i < 30; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		eq("snake cannot turn back on itself", false, sn.gameOver());
		for (int i = 0; i < 400 && !sn.gameOver(); i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		eq("snake ends at the wall", true, sn.gameOver());
		p.pop();

		// Danger Dash: standing still in the middle lane does not last.
		DashApp d = new DashApp(4);
		p.launch(d);
		sim.renderPixels(-100, -100);
		eq("dash starts with three hearts", 3, d.lives());
		p.key(Key.SPACE);
		eq("dash runs", true, d.playing());
		p.key(Key.A);
		eq("dash changes lane", -1, d.lane());
		p.key(Key.A);
		eq("dash stays on the road", -1, d.lane());
		p.key(Key.D);
		eq("dash comes back to the middle", 0, d.lane());
		p.key(Key.SPACE);
		sim.host.manualNow += 32;
		sim.renderPixels(-100, -100);
		eq("dash jumps", true, d.inAir());
		for (int i = 0; i < 6000 && !d.gameOver(); i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		eq("dash ends when the hearts are gone", "true 0", d.gameOver() + " " + d.lives());
		eq("dash keeps the best score", true, p.store.score(DashApp.SCORE_KEY) > 0 && p.store.score(DashApp.SCORE_KEY) == d.score());
		p.pop();
		sim.host.manualNow = -1;
	}

	/** The world behind the phone, the camera that films it, and the videos. */
	/** Lets the ChatGPT app's requests come back: waits for the worker threads, then ticks the phone. */
	private static void answer(Sim sim) throws InterruptedException {
		long until = System.nanoTime() + 5_000_000_000L;
		do {
			while (sim.phone.assistant.busy() && System.nanoTime() < until) {
				Thread.sleep(1);
				sim.tick();
			}
			sim.tick();
		} while (sim.phone.assistant.busy() && System.nanoTime() < until);
		sim.renderPixels(-100, -100);
	}

	/** Taps down the left edge of the screen until something is copied; true when something was. */
	private static boolean tapCopy(Sim sim) {
		long before = sim.host.copies;
		for (int y = Phone.TOP + 2; y < Phone.BOTTOM - 20 && sim.host.copies == before; y += 3) {
			sim.renderPixels(-100, -100);
			sim.phone.mouseDown(20, y);
			sim.phone.mouseUp(20, y);
		}
		return sim.host.copies > before;
	}

	private static void gpt(Path tmp) throws Exception {
		// --- text for a small screen
		eq("markdown: bold and code marks go", "Use a pickaxe and TNT.", Assistant.plain("Use a **pickaxe** and `TNT`."));
		eq("markdown: headings and bullets", "Steps\n- one\n- two", Assistant.plain("## Steps\n* one\n+ two"));
		eq("markdown: code keeps its stars", "int a = b ** 2;", Assistant.plain("```java\nint a = b ** 2;\n```"));
		eq("typographic characters become plain", "\"it's\" - 3 x 4 -> 12...", Assistant.plain("\u201cit\u2019s\u201d \u2014 3 \u00d7 4 \u2192 12\u2026"));
		eq("emoji and colour codes are dropped", "Done!", Assistant.plain("Done! \ud83c\udf89\u00a7"));
		eq("blank lines are limited", "a\n\nb", Assistant.plain("a\n\n\n\n\nb\n\n"));
		eq("address gets a scheme", "http://play.example:8000", Assistant.tidyUrl(" play.example:8000// "));
		eq("address must be http", "The address must start with http:// or https://", Assistant.urlProblem("ftp://x"));
		eq("address must name a server", "That is not a server address", Assistant.urlProblem("http://"));
		eq("good address", null, Assistant.urlProblem("https://chat.example.org"));

		// --- installing from the store and opening from the home screen
		Catalog.Item item = Catalog.find(Catalog.CHATGPT);
		eq("ChatGPT is in the store", "ChatGPT", item.name());
		Path dir = Files.createTempDirectory(tmp, "gpt");
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		GptTestServer server = new GptTestServer();
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		Assistant ai = p.assistant;
		ai.transport(server);
		eq("ChatGPT is not on a new phone", false, p.store.installed(Catalog.CHATGPT));
		p.launch(new StoreApp());
		sim.renderPixels(-100, -100);
		eq("the store lists it", true, sim.textDrawn("ChatGPT"));
		p.installer.start(item.id(), item.sizeKb(), sim.host.manualNow);
		sim.host.manualNow += Installer.duration(item.sizeKb());
		sim.tick();
		eq("downloaded", true, p.store.installed(Catalog.CHATGPT));
		p.goHome();
		p.key(Key.RIGHT);
		for (int i = 0; i < 60; i++) {
			sim.host.manualNow += 16;
			sim.renderPixels(-100, -100);
		}
		p.mouseDown(101, 64);
		p.mouseUp(101, 64);
		eq("tapping its icon opens it", "ChatGPT", p.current().title());
		eq("it is the chat screen", true, p.current() instanceof GptApp);

		// --- no server yet: the app says so and asks nothing
		boolean preset = ai.configured();
		if (preset) {
			System.out.println("skipping the unconfigured checks: POCKETPHONE_AI_URL is set on this computer");
		} else {
			sim.renderPixels(-100, -100);
			eq("unconfigured: asks to connect", true, sim.textDrawn("Connect to a server"));
			eq("unconfigured: nothing was requested", 0, server.calls.size());
			eq("unconfigured: cannot send", false, ai.send("hello"));
			p.typed("stray");
			eq("unconfigured: typing goes nowhere", "", p.focusedText());
			eq("unconfigured: no New Chat button yet", null, p.current().action());
			// The button "Set up" opens the server settings.
			boolean opened = false;
			for (int y = Phone.TOP + 60; y < Phone.BOTTOM && !opened; y += 4) {
				sim.renderPixels(-100, -100);
				p.mouseDown(Phone.W / 2, y);
				p.mouseUp(Phone.W / 2, y);
				opened = p.current() instanceof GptSetupApp;
			}
			eq("unconfigured: Set up opens the server settings", true, opened);
			p.pop();
		}
		GptSetupApp setup = new GptSetupApp();
		p.launch(setup);
		p.typed("chat.test:8000");
		p.key(Key.ENTER);
		p.typed("wrong");
		p.key(Key.ENTER);
		eq("setup: connecting", Assistant.Link.CHECKING, ai.link());
		answer(sim);
		eq("setup: wrong code is refused", Assistant.Link.FAILED, ai.link());
		eq("setup: says why", "Wrong access code.", ai.linkError());
		eq("setup: stays open", "Server", p.current().title());
		eq("setup: the reason is on screen", true, sim.textDrawn("Wrong access code."));
		setup.code().set(GptTestServer.CODE);
		setup.connect();
		answer(sim);
		eq("setup: right code connects", Assistant.Link.OK, ai.link());
		eq("setup: back in the chat", true, p.current() instanceof GptApp);
		sim.tick();
		p.typed("x");
		eq("connected: typing goes to the question", "x", p.focusedText());
		p.key(Key.BACKSPACE);
		eq("connected: New Chat button is there", "edit", p.current().action());
		eq("setup: address was tidied and saved", GptTestServer.URL, Store.load(dir).aiUrl);
		eq("setup: code saved", GptTestServer.CODE, Store.load(dir).aiCode);
		eq("model comes from the server", "test-model", ai.model());
		eq("player is named to the server", "Dynacrown", server.lastHeaders.get("X-Player-Name"));
		eq("the OpenAI key is nowhere in the phone's file", false, Files.readString(dir.resolve("phone.json")).toLowerCase().contains("sk-"));

		// --- a question and its answer
		GptApp app = (GptApp) p.current();
		eq("empty chat greets", true, sim.textDrawn("How can I help?"));
		p.key(Key.ENTER);
		eq("Enter with nothing typed sends nothing", 0, server.asked.size());
		server.hold = true;
		p.typed("How do I find diamonds?");
		p.key(Key.ENTER);
		eq("Enter sends", true, ai.waiting());
		sim.renderPixels(-100, -100);
		eq("the question shows at once", true, sim.textDrawn("How do I find"));
		eq("input is emptied", "", p.focusedText());
		p.typed("second");
		p.key(Key.ENTER);
		eq("no second question while one is out", "second", p.focusedText());
		for (int i = 0; i < 8; i++) p.key(Key.BACKSPACE);
		server.hold = false;
		answer(sim);
		eq("answered", false, ai.waiting());
		eq("question and answer are in the chat", 2, ai.current().msgs.size());
		eq("the answer is the server's", "TEST REPLY to: How do I find diamonds?", ai.current().msgs.get(1).text);
		eq("answer on screen", true, sim.textDrawn("TEST REPLY to:"));
		eq("first question starts a chat", 1, ai.chats().size());
		eq("chat is titled from the question", "How do I find diamonds?", ai.current().title);
		eq("no chat id on a first question", null, server.asked.get(0).get("chat_id"));
		Map<String, Object> ctx = Json.obj(server.asked.get(0).get("context"));
		eq("game info goes along", "Overworld", ctx.get("dimension"));
		eq("game info has health", true, ctx.containsKey("health"));
		eq("game info has no coordinates", false, ctx.containsKey("x") || ctx.containsKey("z"));
		eq("answer with the app open is not a notification", 0, p.notices.size());

		// --- the conversation goes on in the same chat
		p.typed("and emeralds?");
		p.key(Key.ENTER);
		answer(sim);
		eq("second turn uses the chat", ai.current().id, server.asked.get(1).get("chat_id"));
		eq("four messages", 4, ai.current().msgs.size());
		eq("still one chat", 1, server.chatCount());

		// --- copy
		eq("an answer can be copied", true, tapCopy(sim));
		eq("the copy is the answer", true, sim.host.copied.startsWith("TEST REPLY to: "));
		server.answer = q -> "Use **TNT** \u2014 carefully.";
		p.typed("markdown");
		p.key(Key.ENTER);
		answer(sim);
		Assistant.Msg md = ai.current().msgs.get(5);
		eq("shown without marks", "Use TNT - carefully.", md.shown);
		eq("kept as written for copying", "Use **TNT** \u2014 carefully.", md.text);
		server.answer = q -> "TEST REPLY to: " + q;

		// --- game info can be switched off
		p.store.aiShare = false;
		p.typed("private");
		p.key(Key.ENTER);
		answer(sim);
		eq("no game info when switched off", false, server.asked.get(server.asked.size() - 1).containsKey("context"));
		p.store.aiShare = true;

		// --- failures: said plainly, nothing made up, and the question is not lost
		int before = ai.current().msgs.size();
		server.failCode = "rate_limited";
		server.failStatus = 429;
		server.failMessage = "Slow down: 6 messages a minute. Try again in 20 s.";
		p.typed("too fast");
		p.key(Key.ENTER);
		answer(sim);
		eq("refused: says why", "Slow down: 6 messages a minute. Try again in 20 s.", ai.failure(ai.current()));
		eq("refused: no answer was invented", before, ai.current().msgs.size());
		eq("refused: the question is kept", "too fast", ai.asked(ai.current()));
		eq("refused: shown", true, sim.textDrawn("Retry") && sim.textDrawn("Dismiss"));
		eq("retry sends it again", true, ai.retry());
		answer(sim);
		eq("retry: answered", before + 2, ai.current().msgs.size());
		eq("retry: failure gone", null, ai.failure(ai.current()));

		before = ai.current().msgs.size();
		server.trouble = "slow";
		p.typed("slow one");
		p.key(Key.ENTER);
		answer(sim);
		eq("timeout: said", "The ChatGPT server did not answer in time. Try again.", ai.failure(ai.current()));
		eq("timeout: nothing added", before, ai.current().msgs.size());
		ai.dismissFailure();
		eq("dismiss drops the question", null, ai.asked(ai.current()));
		server.trouble = "down";
		eq("can ask again", true, ai.send("anyone there"));
		answer(sim);
		eq("server down: said", "Cannot reach the ChatGPT server. Is it running, and is the address right?", ai.failure(ai.current()));
		ai.dismissFailure();
		server.trouble = "junk";
		ai.send("what is this");
		answer(sim);
		eq("not a ChatGPT server: said", "That address is not a ChatGPT server.", ai.failure(ai.current()));
		ai.dismissFailure();
		server.trouble = "";
		server.failCode = "openai_timeout";
		server.failStatus = 504;
		server.failMessage = "ChatGPT took too long to answer. Try again.";
		ai.send("think hard");
		answer(sim);
		eq("OpenAI timeout is passed on", "ChatGPT took too long to answer. Try again.", ai.failure(ai.current()));
		ai.dismissFailure();
		eq("nothing was added by any failure", before, ai.current().msgs.size());

		// --- a failure below a long conversation is brought into view whole, buttons included
		server.answer = q -> "A long answer that fills the screen. ".repeat(12);
		ai.send("fill the screen");
		answer(sim);
		server.answer = q -> "TEST REPLY to: " + q;
		server.failCode = "rate_limited";
		server.failStatus = 429;
		server.failMessage = "That was today's 10 questions. Try again in 24 h.";
		p.typed("eleven");
		p.key(Key.ENTER);
		sim.renderPixels(-100, -100);                      // the waiting dots are on screen first
		answer(sim);
		for (int i = 0; i < 40; i++) {
			sim.tick();
			sim.renderPixels(-100, -100);
		}
		eq("failure below a long chat: said", "That was today's 10 questions. Try again in 24 h.", ai.failure(ai.current()));
		eq("failure below a long chat: whole notice in view", true, sim.textDrawn("Retry") && sim.textDrawn("Dismiss"));
		ai.dismissFailure();
		before += 2;

		// --- several chats
		Assistant.Chat first = ai.current();
		app.onAction();
		eq("New chat is empty", true, ai.current().isNew() && ai.current().msgs.isEmpty());
		sim.renderPixels(-100, -100);
		eq("New chat greets again", true, sim.textDrawn("How can I help?"));
		p.typed("Explain redstone");
		p.key(Key.ENTER);
		answer(sim);
		eq("two chats", 2, ai.chats().size());
		eq("newest first", "Explain redstone", ai.chats().get(0).title);
		eq("the second chat has its own id", false, first.id.equals(ai.current().id));
		eq("second chat starts without history", null, server.asked.get(server.asked.size() - 1).get("chat_id"));
		p.launch(new GptChatsApp());
		answer(sim);
		eq("chat list shows both", true, sim.textDrawn("Explain redstone") && sim.textDrawn("How do I find"));
		ai.open(first);
		p.pop();
		eq("opening the first brings its messages", before, ai.current().msgs.size());
		eq("the open chat is remembered", first.id, p.store.aiChat);

		// --- an answer that arrives while the phone shows something else
		server.hold = true;
		ai.send("while away");
		p.goHome();
		server.hold = false;
		answer(sim);
		eq("answer elsewhere becomes a notification", 1, p.notices.size());
		eq("notification is from ChatGPT", "ChatGPT", p.notices.get(0).title());
		p.notices.get(0).open().run();
		eq("the notification opens the app", true, p.current() instanceof GptApp);
		p.notices.clear();

		// --- the phone remembers; the chats live on the server
		p.save();
		Sim again = new Sim(dir, 1);
		again.host.manualNow = sim.host.manualNow;
		again.phone.assistant.transport(server);
		again.openPhone();
		again.phone.unlock();
		again.phone.launch(new GptApp());
		answer(again);
		answer(again);
		eq("after a restart: connected without typing", Assistant.Link.OK, again.phone.assistant.link());
		eq("after a restart: both chats", 2, again.phone.assistant.chats().size());
		eq("after a restart: the last chat is open", first.id, again.phone.assistant.current().id);
		eq("after a restart: with its messages", before + 2, again.phone.assistant.current().msgs.size());
		eq("after a restart: on screen", true, again.textDrawn("TEST REPLY to:"));

		// --- clear and delete
		String[] cleared = {"-"};
		ai.clear(e -> cleared[0] = e);
		answer(sim);
		eq("clear: no error", null, cleared[0]);
		eq("clear: empty here", 0, ai.current().msgs.size());
		eq("clear: the chat stays", 2, ai.chats().size());
		ai.delete(first, e -> cleared[0] = e == null ? "deleted" : e);
		answer(sim);
		eq("delete: done", "deleted", cleared[0]);
		eq("delete: one chat left", 1, ai.chats().size());
		eq("delete: gone on the server", 1, server.chatCount());
		eq("delete: a new chat is open", true, ai.current().isNew());

		// --- a server without its OpenAI key says so instead of answering
		server.ready = false;
		ai.reset();
		ai.connect();
		answer(sim);
		p.goHome();
		p.launch(new GptApp());
		answer(sim);
		eq("no key on the server: connected but not ready", false, ai.serverReady());
		eq("no key on the server: warned on screen", true, sim.textDrawn("OpenAI key"));
		ai.send("hello?");
		answer(sim);
		eq("no key on the server: the question fails, with the reason", "The server has no OpenAI key yet.", ai.failure(ai.current()));
		eq("no key on the server: no answer appears", 0, ai.current().msgs.size());
		ai.dismissFailure();
		server.ready = true;

		// --- a shorter limit set by the server is respected
		server.maxChars = 10;
		ai.reset();
		ai.connect();
		answer(sim);
		int questions = server.asked.size();
		p.typed("this is longer than ten");
		p.key(Key.ENTER);
		answer(sim);
		eq("too long for this server: not sent", questions, server.asked.size());
		server.maxChars = 1000;

		// --- the phone's own HTTP code, against a real socket
		String address = server.listen();
		Path dir2 = Files.createTempDirectory(tmp, "gpt-http");
		Sim net = new Sim(dir2, 1);
		net.host.emptyWorld = true;
		net.openPhone();
		net.phone.unlock();
		Assistant real = net.phone.assistant;
		real.configure(address, GptTestServer.CODE);
		real.connect();
		answer(net);
		eq("http: connected", Assistant.Link.OK, real.link());
		real.send("over the wire \u00e9\u4e2d");
		answer(net);
		eq("http: answered, letters intact", "TEST REPLY to: over the wire \u00e9\u4e2d", real.current().msgs.get(1).text);
		server.failCode = "openai_quota";
		server.failStatus = 502;
		server.failMessage = "The server's OpenAI account is out of credit.";
		real.send("again");
		answer(net);
		eq("http: an error's message is read", "The server's OpenAI account is out of credit.", real.failure(real.current()));
		real.dismissFailure();
		real.configure(address, "nope");
		real.connect();
		answer(net);
		eq("http: wrong code", "Wrong access code.", real.linkError());
		server.stop();
		real.configure(address, GptTestServer.CODE);
		real.connect();
		answer(net);
		eq("http: server stopped", "Cannot reach the ChatGPT server. Is it running, and is the address right?", real.linkError());
	}

	/** The list of a hundred apps in the store, and the apps added for it. */
	private static void hundred(Path tmp) throws Exception {
		AppsTest.run(tmp);
	}

	private static void video(Path tmp) throws Exception {
		// The world: the same numbers always give the same picture.
		World a = new World(), b = new World();
		int w = 96, h = 54;
		int[] p1 = new int[w * h], p2 = new int[w * h], p3 = new int[w * h];
		a.render(p1, w, h, 128.5, -342.5, 205, World.OVERWORLD, 6000, false);
		a.render(p3, w, h, 131.5, -340.5, 215, World.OVERWORLD, 6000, false);
		b.render(p2, w, h, 128.5, -342.5, 205, World.OVERWORLD, 6000, false);
		eq("world: same place, same picture", true, java.util.Arrays.equals(p1, p2));
		eq("world: another place, another picture", false, java.util.Arrays.equals(p1, p3));
		for (int dim = 0; dim < 3; dim++) {
			java.util.Set<Integer> colors = new java.util.HashSet<>();
			int[] px = new int[w * h];
			java.util.Arrays.fill(px, -5);
			a.render(px, w, h, 128.5, -342.5, 205, dim, 18000, dim == 0);
			boolean all = true;
			for (int c : px) {
				if (c == -5) all = false;
				colors.add(c);
			}
			eq("world " + dim + ": every pixel is drawn", true, all);
			eq("world " + dim + ": it is a picture, not a flat colour", true, colors.size() > 12);
		}
		boolean above = true;
		for (int i = 0; i < 400; i++) {
			double x = 128.5 + i * 1.7, z = -342.5 - i * 0.9;
			for (int dim = 0; dim < 3; dim++) {
				if (World.eye(x, z, dim) < Math.floor(World.smooth(x, z, dim)) + 1.5) above = false;
			}
		}
		eq("world: the eyes are above the ground", true, above);

		Path dir = Files.createTempDirectory(tmp, "video");
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		int[] frame = sim.renderPixels(-100, -100);
		eq("around the phone nothing is drawn, so the world shows", ImageGfx.KEY, frame[0]);
		eq("the phone itself is drawn", true, frame[(Sim.VH / 2) * Sim.VW + Sim.VW / 2] != ImageGfx.KEY);
		int[] staged = sim.stage(frame.clone(), 448);
		boolean holes = false;
		for (int c : staged) {
			if (c == ImageGfx.KEY) holes = true;
		}
		eq("the stage has the world in every gap", "112896 false", staged.length + " " + holes);
		eq("world state for the page has nine numbers", 9, sim.host.worldState().split(" ").length);
		int[] view = sim.host.viewPixels(Clip.PW, Clip.PH, false), self = sim.host.viewPixels(Clip.PW, Clip.PH, true);
		eq("the camera sees a picture of the right size", Clip.PW * Clip.PH, view.length);
		eq("the camera picture is solid", 0xFF, view[0] >>> 24);
		eq("a selfie is another picture", false, java.util.Arrays.equals(view, self));

		// Filming.
		CameraApp cam = new CameraApp();
		p.launch(cam);
		sim.renderPixels(-100, -100);
		cam.videoMode(true);
		eq("no videos yet", 0, Clip.list(Clip.dir(sim.host)).size());
		cam.shutter();
		eq("the red button starts filming", true, cam.recording());
		for (int i = 0; i < 30; i++) {
			sim.tick();
			sim.renderPixels(-100, -100);
		}
		eq("twenty pictures a second", 1500, cam.filmedMillis());
		cam.videoMode(false);
		cam.shutter();
		eq("the mode cannot change while filming, and the button stops it", false, cam.recording());
		List<String> names = Clip.list(Clip.dir(sim.host));
		eq("the video is saved", 1, names.size());
		Clip clip = Clip.load(Clip.dir(sim.host), names.get(0));
		eq("the saved video", "252x448, 30 pictures, 20 a second, 1500 ms", clip.w + "x" + clip.h + ", " + clip.frames.size() + " pictures, " + clip.fps + " a second, " + clip.millis() + " ms");
		eq("the world moved while filming", false, java.util.Arrays.equals(clip.frames.get(0), clip.frames.get(29)));
		Clip poster = Clip.load(Clip.dir(sim.host), names.get(0), 1);
		eq("the first picture alone can be read, with the full length", "1 1500 true",
				poster.frames.size() + " " + poster.totalMillis() + " " + java.util.Arrays.equals(poster.frames.get(0), clip.frames.get(0)));
		// A video handed on (by Bluetooth, from DynaTok) is the same file: nothing is packed a second time.
		Path copy = Files.createTempDirectory(tmp, "copy");
		String again = Clip.keep(copy, 5, Files.readAllBytes(Clip.dir(sim.host).resolve(names.get(0))));
		Clip second = again == null ? null : Clip.load(copy, again);
		boolean same = second != null && second.frames.size() == clip.frames.size();
		for (int i = 0; same && i < clip.frames.size(); i++) same = java.util.Arrays.equals(second.frames.get(i), clip.frames.get(i));
		eq("a video handed on is the same video, picture for picture", true, same);
		// Packing loses a little: measured here against what the camera saw.
		int[] live = sim.host.viewPixels(Clip.PW, Clip.PH, false);
		Clip.save(copy, 6, List.of(live));
		int[] back = Clip.load(copy, Clip.list(copy).get(0)).frames.get(0);
		long off = 0;
		for (int i = 0; i < live.length; i++) {
			for (int sh = 0; sh <= 16; sh += 8) off += Math.abs((live[i] >> sh & 255) - (back[i] >> sh & 255));
		}
		double mean = off / (live.length * 3.0);
		System.out.printf("   (a filmed picture differs from what the camera saw by %.2f of 255 on average)%n", mean);
		eq("a filmed picture stays close to what the camera saw", true, mean < 4);
		// A video filmed before 0.5.0, as fine as the screen counts, still plays.
		List<int[]> smallFrames = new ArrayList<>();
		for (int i = 0; i < 3; i++) smallFrames.add(sim.host.viewPixels(Clip.W, Clip.H, false));
		Clip small = Clip.read(Clip.bytes(7, smallFrames));
		eq("a video as fine as the screen counts keeps its size", "126x224 3", small == null ? null : small.w + "x" + small.h + " " + small.frames.size());
		eq("a video file is small", true, Clip.size(Clip.dir(sim.host), names.get(0)) < 15 * Clip.PW * Clip.PH);

		cam.videoMode(true);
		cam.shutter();
		for (int i = 0; i < 6; i++) sim.tick();
		cam.shutter();
		eq("a slip of the finger is not saved", 1, Clip.list(Clip.dir(sim.host)).size());
		sim.host.manualNow += 5000;
		cam.shutter();
		for (int i = 0; i < 450; i++) sim.tick();
		eq("filming stops by itself after twenty seconds", false, cam.recording());
		names = Clip.list(Clip.dir(sim.host));
		eq("the long video is saved, newest first", "2 20000", names.size() + " " + Clip.load(Clip.dir(sim.host), names.get(0)).millis());
		sim.host.manualNow += 5000;
		cam.shutter();
		for (int i = 0; i < 20; i++) sim.tick();
		sim.closePhone();
		eq("putting the phone away saves what was filmed", 3, Clip.list(Clip.dir(sim.host)).size());
		sim.openPhone();
		p.unlock();
		Files.writeString(Clip.dir(sim.host).resolve("video-9999999999999.ppv"), "not a video");
		eq("a damaged file does not load", null, Clip.load(Clip.dir(sim.host), "video-9999999999999.ppv"));

		// Photos show what the camera saw.
		int photos = sim.host.photos().size();
		cam.videoMode(false);
		cam.shutter();
		for (int i = 0; i < 30; i++) sim.tick();
		eq("a photo is taken and the phone comes back", (photos + 1) + " true", sim.host.photos().size() + " " + sim.open);
		eq("the photo has a picture", Clip.PW * Clip.PH, sim.host.photoPixels(sim.host.photos().get(0), Clip.PW, Clip.PH).length);

		// Watching.
		p.goHome();
		p.launch(new GalleryApp(true));
		sim.renderPixels(-100, -100);
		names = Clip.list(Clip.dir(sim.host));
		VideoApp player = new VideoApp(names.get(names.size() - 1));
		p.launch(player);
		sim.renderPixels(-100, -100);
		eq("the video starts at the beginning", 0, player.frame());
		sim.host.manualNow += 520;
		sim.renderPixels(-100, -100);
		eq("half a second later it shows the eleventh picture", 10, player.frame());
		p.key(Key.SPACE);
		sim.host.manualNow += 700;
		sim.renderPixels(-100, -100);
		eq("space pauses", "true 10", player.paused() + " " + player.frame());
		p.key(Key.SPACE);
		for (int i = 0; i < 4; i++) {
			sim.host.manualNow += 500;
			sim.renderPixels(-100, -100);
		}
		eq("the video starts again at its end", 20, player.frame());
		VideoApp broken = new VideoApp("video-9999999999999.ppv");
		p.launch(broken);
		sim.renderPixels(-100, -100);
		p.pop();
		player.onAction();
		eq("the bin asks first", "Delete video?", player.title());
		player.onAction();
		eq("the video is deleted and the player closes", (names.size() - 1) + " Photos", Clip.list(Clip.dir(sim.host)).size() + " " + p.current().title());
		sim.host.manualNow = -1;
	}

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
		{
			// A picture drawn at twice its size travels at half of it, and arrives the same.
			java.util.Random rr = new java.util.Random(5);
			int w2 = 40, h2 = 24;
			int[] big = new int[w2 * h2], before = new int[w2 * h2], at = new int[w2 * h2];
			for (int y = 0; y < h2; y += 2) {
				for (int x = 0; x < w2; x += 2) {
					int c = 0xFF000000 | rr.nextInt(4) * 0x503010, c0 = rr.nextInt(5) == 0 ? c ^ 0x00FF00 : c;
					for (int k = 0; k < 4; k++) {
						big[(y + k / 2) * w2 + x + k % 2] = c;
						before[(y + k / 2) * w2 + x + k % 2] = c0;
					}
				}
			}
			eq("a picture of squares of four is known as one", true, FrameCodec.doubled(big, w2, h2) && FrameCodec.doubled(before, w2, h2));
			byte[] whole2 = FrameCodec.encodeDoubled(big, null, w2, h2, ""), plain = FrameCodec.encode(big, null, w2, h2, "");
			FrameCodec.decode(whole2, at);
			eq("and arrives whole at about a quarter of the bytes", true, java.util.Arrays.equals(at, big) && whole2.length * 3 < plain.length);
			System.arraycopy(before, 0, at, 0, at.length);
			FrameCodec.decode(FrameCodec.encodeDoubled(big, before, w2, h2, "click"), at);
			eq("and as changes only", true, java.util.Arrays.equals(at, big));
			big[w2 + 1] ^= 0x010101;
			eq("one pixel of its own, and it is no such picture", false, FrameCodec.doubled(big, w2, h2));
		}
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
		// "SelfTest new": only the checks of DynaTok, the laptop's pages and the newest apps, for a quick look while working on them.
		if (args.length > 0 && args[0].equals("new")) {
			Path tmp = Files.createTempDirectory("pocketphone-new");
			TokTest.run(tmp);
			SoundTest.run(tmp);
			LiveTest.run(tmp);
			LockTest.run(tmp);
			System.out.println(passed + " passed, " + failed + " failed");
			if (failed > 0) System.exit(1);
			return;
		}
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
		// They count as signed in to Dyna Cloud; signing in itself is checked in CloudTest.
		for (String who : new String[] {"A", "B", "C"}) srv.cloud.admit(who);
		int[] pic = new int[Protocol.IMG_W * Protocol.IMG_H];
		java.util.Random noise = new java.util.Random(1);
		for (int i = 0; i < pic.length; i++) pic[i] = 0xFF000000 | noise.nextInt(0x1000000);
		String worst = com.dynacrown.pocketphone.phone.Social.encode(pic);
		// Since 0.5.0 a post's photo is four times as wide and as high, and still fits.
		int[] big = new int[Protocol.IMG_HD_W * Protocol.IMG_HD_H];
		for (int i = 0; i < big.length; i++) big[i] = 0xFF000000 | noise.nextInt(0x1000000);
		String worstBig = com.dynacrown.pocketphone.phone.Social.pack(big);
		int[] bigBack = com.dynacrown.pocketphone.phone.Social.decode(worstBig);
		eq("a post's photo of nothing but noise still fits the limit, in one of the two sizes", true, worstBig.length() <= Protocol.IMG_MAX_CHARS && bigBack != null);
		int[] scene = new int[big.length];
		for (int i = 0; i < scene.length; i++) {
			int x = i % Protocol.IMG_HD_W, y = i / Protocol.IMG_HD_W;
			scene[i] = y < 70 ? 0xFF000000 | (100 + y) << 16 | (160 + y / 2) << 8 | 240 : (x / 12 + y / 12) % 2 == 0 ? 0xFF4C9A2A : 0xFF3E7F22;
		}
		String fine = com.dynacrown.pocketphone.phone.Social.pack(scene);
		int[] sceneBack = com.dynacrown.pocketphone.phone.Social.decode(fine);
		eq("a post's photo travels at 216 by 120, sixteen times the pixels of before", "216 25920 true", com.dynacrown.pocketphone.phone.Social.width(sceneBack) + " " + (sceneBack == null ? 0 : sceneBack.length) + " " + (fine.length() <= Protocol.IMG_MAX_CHARS));
		eq("a small photo from an older phone is still read", Protocol.IMG_W, com.dynacrown.pocketphone.phone.Social.width(com.dynacrown.pocketphone.phone.Social.decode(worst)));
		eq("what begins like a picture but is none is no photo", null, com.dynacrown.pocketphone.phone.Social.decode("/9j/AAAAAAAAAAAAAAAAAAAAAAAAAAAA"));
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
		srv2.cloud.admit("A");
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
		store(tmp);
		hundred(tmp);
		LinkTest.run(tmp);
		TokTest.run(tmp);
		BankTest.run(tmp);
		SoundTest.run(tmp);
		LiveTest.run(tmp);
		LockTest.run(tmp);
		ViewTest.run(tmp);
		CloudTest.run(tmp);
		DriveTest.run(tmp);
		CallTest.run(tmp);
		FilmTest.run(tmp);
		video(tmp);
		// The store holds ChatGPT back for now. The app itself is checked as before, released for the time of its checks.
		Catalog.soon(Catalog.CHATGPT, false);
		gpt(tmp);
		Catalog.soon(Catalog.CHATGPT, true);
		System.out.println("random walk finished; open=" + sim.open + ", notes=" + p.store.notes.size() + ", waypoints=" + p.store.waypoints("preview").size());

		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}

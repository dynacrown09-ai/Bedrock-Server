package com.dynacrown.realmlogin.test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.dynacrown.realmlogin.core.Accounts;
import com.dynacrown.realmlogin.core.Door;
import com.dynacrown.realmlogin.core.Gate;
import com.dynacrown.realmlogin.core.Settings;
import com.dynacrown.realmlogin.core.Wire;
import com.dynacrown.realmlogin.ui.LoginForm;
import com.dynacrown.realmlogin.ui.Surface;

/** The gate and the screen, tried without the game. Ends with a count; a failure is an exit code of 1. */
public final class CoreTest {
	private static int passed, failed;

	private static void check(String what, boolean ok) {
		if (ok) passed++;
		else {
			failed++;
			System.out.println("FAIL " + what);
		}
	}

	private static void same(String what, Object expected, Object actual) {
		boolean ok = expected == null ? actual == null : expected.equals(actual);
		if (!ok) System.out.println("     expected <" + expected + "> but was <" + actual + ">");
		check(what, ok);
	}

	/** A surface that draws nothing and remembers the text. Every letter is six wide, as most of the game's are. */
	private static final class Paper implements Surface {
		final List<String> texts = new ArrayList<>();
		int fills, arts;

		@Override
		public void art(int w, int h) {
			arts++;
		}

		@Override
		public void fill(int x, int y, int w, int h, int argb) {
			fills++;
		}

		@Override
		public void text(String s, int x, int y, int argb) {
			texts.add(s);
		}

		@Override
		public void plainText(String s, int x, int y, int argb) {
			texts.add(s);
		}

		@Override
		public void bigText(String s, int x, int y, int argb) {
			texts.add(s);
		}

		@Override
		public int textWidth(String s) {
			return s.length() * 6;
		}

		boolean says(String part) {
			for (String t : texts) if (t.contains(part)) return true;
			return false;
		}
	}

	private static final String GOOD = "lava-bucket9";

	private static void accounts() throws Exception {
		Path dir = Files.createTempDirectory("realmlogin-test");
		Path file = dir.resolve("deep").resolve("passwords.txt");
		Accounts a = new Accounts();
		same("a missing file is an empty server", 0, a.load(file));
		UUID id = UUID.randomUUID();
		byte[] salt = a.salt();
		check("a player is written down", a.put(id, "Alex", salt, Accounts.stir(GOOD, salt, Accounts.ROUNDS), 1000, false));
		check("and is there", a.has(id));
		check("not written twice", !a.put(id, "Alex", salt, Accounts.stir("another-one", salt, Accounts.ROUNDS), 2000, false));
		check("the password matches", Accounts.matches(a.get(id), GOOD));
		check("another does not", !Accounts.matches(a.get(id), GOOD + "x"));
		check("nor one in other capitals", !Accounts.matches(a.get(id), "Lava-bucket9"));
		same("no problem writing", null, a.problem());
		String written = Files.readString(file, StandardCharsets.UTF_8);
		check("the file does not hold the password", !written.contains(GOOD));
		check("the file holds the name", written.contains("Alex"));
		check("no half-written file is left", !Files.exists(file.resolveSibling("passwords.txt.tmp")));

		Accounts b = new Accounts();
		same("the file is read again", 0, b.load(file));
		check("with the player", b.has(id) && Accounts.matches(b.get(id), GOOD));
		same("found by name in any capitals", id, b.byName("aLEX").id());
		same("since when is kept", 1000L, b.get(id).since());

		byte[] s1 = a.salt(), s2 = a.salt();
		check("every salt is new", !java.util.Arrays.equals(s1, s2));
		check("the same password is kept differently each time", !java.util.Arrays.equals(Accounts.stir(GOOD, s1, 1000), Accounts.stir(GOOD, s2, 1000)));

		Files.writeString(file, written + "this is not a line\n" + UUID.randomUUID() + "\tBob\t0\t\t\t5\n", StandardCharsets.UTF_8);
		Accounts c = new Accounts();
		same("lines that cannot be read are counted", 2, c.load(file));
		same("and the good ones kept", 1, c.size());
		check("a player can be taken out", c.remove(id) && !c.has(id));
		check("and is out of the file", !Files.readString(file).contains("Alex"));
	}

	private static void settings() throws Exception {
		Path dir = Files.createTempDirectory("realmlogin-test");
		Path file = dir.resolve("dynarealm-login").resolve("settings.properties");
		Settings s = Settings.load(file);
		same("the server's name", "Dyna\uD83D\uDC51Realm", s.serverName);
		same("shortest", 6, s.minLength);
		same("longest", 32, s.maxLength);
		same("seconds", 120, s.seconds);
		same("tries", 5, s.tries);
		check("the file is made for the owner to change", Files.isRegularFile(file));
		Files.writeString(file, "server-name=My Realm\nshortest-password=1\nlongest-password=999\nseconds-to-sign-in=abc\nwrong-passwords-allowed=3\n");
		Settings t = Settings.load(file);
		same("a changed name", "My Realm", t.serverName);
		same("never shorter than four", 4, t.minLength);
		same("never longer than 64", 64, t.maxLength);
		same("a value that is no number is left as it was", 120, t.seconds);
		same("changed tries", 3, t.tries);
	}

	private static void gate() {
		Accounts a = new Accounts();
		Settings s = new Settings();
		Gate g = new Gate(a, s);
		UUID id = UUID.randomUUID();
		long t = 1_000_000;
		check("nobody is held at first", !g.held(id));
		same("nothing to say to somebody not at the gate", Gate.Kind.NONE, g.submit(id, true, GOOD, t).kind());
		g.hold(id);
		check("held from the connection on", g.held(id));
		check("not late before entering", g.late(t + 999_999_999L).isEmpty());
		Gate.Need need = g.enter(id, "Alex", t);
		check("a new player must register", need.register());
		same("with two minutes", 120, need.secondsLeft());
		same("and five tries", 5, need.triesLeft());

		same("signing in when new", Gate.Kind.ERROR, g.submit(id, false, GOOD, t += 2000).kind());
		same("an empty password", "Type a password.", g.submit(id, true, "", t += 2000).text());
		check("too short", g.submit(id, true, "abc12", t += 2000).text().startsWith("Too short"));
		check("too long", g.submit(id, true, "a".repeat(33), t += 2000).text().startsWith("Too long"));
		same("with a space", "No spaces in a password.", g.submit(id, true, "lava bucket", t += 2000).text());
		same("the own name", "Not your own name.", g.refuse("DYNACROWN", "Dynacrown"));
		check("a short name is too short first", g.submit(id, true, "ALEX", t += 2000).text().startsWith("Too short"));
		check("an easy one", g.submit(id, true, "Password", t += 2000).text().startsWith("Too easy"));
		check("still held after all that", g.held(id) && !a.has(id));
		same("refused passwords cost no tries", 5, g.need(id, t).triesLeft());
		Gate.Outcome fast = g.submit(id, true, GOOD, t + 10);
		check("not twice within a second", fast.kind() == Gate.Kind.ERROR && fast.text().startsWith("Not so fast") && !a.has(id));
		Gate.Outcome in = g.submit(id, true, GOOD, t += 2000);
		same("a good password registers", Gate.Kind.REGISTERED, in.kind());
		check("the player is in", in.in() && !g.held(id) && a.has(id));
		same("nothing more to say once in", Gate.Kind.NONE, g.submit(id, false, GOOD, t += 2000).kind());

		// The player comes again.
		g.hold(id);
		need = g.enter(id, "Alex", t += 5000);
		check("a known player signs in", !need.register());
		Gate.Outcome over = g.submit(id, true, "another-pass7", t += 2000);
		check("registering again does not replace the password", over.kind() == Gate.Kind.ERROR && Accounts.matches(a.get(id), GOOD));
		Gate.Outcome wrong = g.submit(id, false, "lava-bucket8", t += 2000);
		check("a wrong password", wrong.kind() == Gate.Kind.ERROR && wrong.triesLeft() == 4 && wrong.text().equals("Wrong password. 4 tries left."));
		check("still held", g.held(id));
		same("a too fast try costs nothing", 4, g.submit(id, false, GOOD, t + 500).triesLeft());
		check("and does not let in", g.held(id));
		same("the right one", Gate.Kind.SIGNED_IN, g.submit(id, false, GOOD, t += 2000).kind());
		check("in again", !g.held(id));

		// Five wrong ones.
		g.hold(id);
		g.enter(id, "Alex", t += 5000);
		Gate.Outcome o = null;
		for (int i = 0; i < 5; i++) o = g.submit(id, false, "wrong-" + i, t += 2000);
		same("the fifth wrong password sends away", Gate.Kind.KICK, o.kind());
		same("with the reason", "Too many wrong passwords.", o.text());
		check("and never lets in", g.held(id));
		same("one try was left before", "Wrong password. 1 try left.", new Object() {
			String text() {
				Gate g2 = new Gate(a, s);
				g2.hold(id);
				g2.enter(id, "Alex", 0);
				String last = "";
				for (int i = 0; i < 4; i++) last = g2.submit(id, false, "w" + i, 5000 + i * 2000L).text();
				return last;
			}
		}.text());
		g.leave(id);
		check("gone on leaving", !g.held(id));

		// Time.
		g.hold(id);
		g.enter(id, "Alex", t);
		check("not late after 119 seconds", g.late(t + 119_000).isEmpty());
		check("late after 120", g.late(t + 120_000).contains(id));
		same("no time left", 0, g.need(id, t + 500_000).secondsLeft());
		same("59 seconds left after 61", 59, g.need(id, t + 61_000).secondsLeft());
		g.leave(id);

		// Changing.
		same("the old one must be right", "The old password is wrong.", g.change(id, "Alex", "nope", "new-pass-77", t));
		check("the new one must be allowed", g.change(id, "Alex", GOOD, "abc", t).startsWith("Too short"));
		same("and another", "That is the password you have.", g.change(id, "Alex", GOOD, GOOD, t));
		same("changed", null, g.change(id, "Alex", GOOD, "new-pass-77", t));
		check("the new one counts, the old one not", Accounts.matches(a.get(id), "new-pass-77") && !Accounts.matches(a.get(id), GOOD));
		g.hold(id);
		same("not while at the gate", "Sign in first.", g.change(id, "Alex", "new-pass-77", GOOD, t));
		same("nothing to change for a stranger", "You have no password here yet.", g.change(UUID.randomUUID(), "Bob", "a", "b", t));

		// Two players do not get in each other's way.
		UUID other = UUID.randomUUID();
		g.hold(other);
		g.enter(other, "Bob", t);
		same("another player registers", Gate.Kind.REGISTERED, g.submit(other, true, "bobs-secret-1", t + 2000).kind());
		check("the first is still held", g.held(id) && !g.held(other));
		same("one waits", 1, g.waiting());
		check("with their own password only", !Accounts.matches(a.get(other), "new-pass-77") && !Accounts.matches(a.get(id), "bobs-secret-1"));
	}

	private static void wire() {
		String text = Wire.join(Wire.NEED, Wire.REGISTER, "Dyna\uD83D\uDC51Realm", "Alex", 120, 5, 6, 32);
		String[] p = Wire.split(text);
		same("eight parts", 8, p.length);
		same("the name", "Dyna\uD83D\uDC51Realm", p[2]);
		same("a number", 120, Wire.number(p, 4, -1));
		same("no number", -1, Wire.number(p, 3, -1));
		same("past the end", -1, Wire.number(p, 20, -1));
		same("a tab cannot split a part", 2, Wire.split(Wire.join("error", "a\tb\nc")).length);
		same("nothing", 1, Wire.split(null).length);
		check("short enough for a packet", text.length() < Wire.MAX_CHARS);
	}

	private static String need(boolean register, int seconds, int tries) {
		return Wire.join(Wire.NEED, register ? Wire.REGISTER : Wire.LOGIN, "Dyna\uD83D\uDC51Realm", "Alex", seconds, tries, 6, 32);
	}

	private static void click(LoginForm f, String part) {
		int[] box = f.place(part);
		f.click(box[0] + box[2] / 2, box[1] + box[3] / 2);
	}

	private static void form() {
		List<String> sent = new ArrayList<>();
		LoginForm f = new LoginForm(sent::add);
		long now = System.currentTimeMillis();
		check("not a text for the screen", !f.receive("hello", now));
		check("a short one neither", !f.receive("need\tregister", now));
		check("what is needed", f.receive(need(true, 120, 5), now));
		check("register", f.register());
		same("time", 120, f.secondsLeft(now));
		same("time runs", 100, f.secondsLeft(now + 20_000));

		for (int[] size : new int[][] {{427, 240}, {320, 240}, {480, 270}, {640, 360}, {854, 480}, {200, 240}}) {
			Paper p = new Paper();
			f.render(p, size[0], size[1], 50, 50, now);
			check("drawn at " + size[0] + "x" + size[1], p.arts == 1 && p.fills > 20 && p.says("Welcome, Alex!") && p.says("Create my password") && p.says("Time left 2:00") && p.says("Dyna") && p.says("Realm") && p.says("The same again"));
			for (String part : new String[] {"password", "again", "show", "go", "leave"}) {
				int[] box = f.place(part);
				check(part + " is on the screen at " + size[0] + "x" + size[1], box != null && box[0] >= 0 && box[1] >= 0 && box[0] + box[2] <= size[0] && box[1] + box[3] <= size[1]);
			}
			check("the crown is drawn, not written, at " + size[0], !p.says("\uD83D\uDC51"));
		}

		f.submit();
		check("nothing typed, nothing sent", sent.isEmpty() && f.messageIsError() && f.message().equals("Type a password."));
		f.typed("la va\t\n");
		same("spaces are not typed", 4, f.typed());
		f.submit();
		check("too short is said here already", sent.isEmpty() && f.message().startsWith("Too short"));
		f.typed("-bucket9");
		check("typing clears the complaint", f.message().isEmpty());
		f.key(LoginForm.Key.ENTER);
		check("Enter goes to the second box", f.focus() == 1 && sent.isEmpty());
		f.typed("lava-bucket8");
		f.key(LoginForm.Key.ENTER);
		check("two that differ are not sent", sent.isEmpty() && f.messageIsError() && f.typedAgain() == 0 && f.focus() == 1);
		f.typed(GOOD + "x");
		f.key(LoginForm.Key.BACKSPACE);
		same("Backspace takes one away", GOOD.length(), f.typedAgain());
		f.key(LoginForm.Key.TAB);
		same("Tab changes the box", 0, f.focus());
		f.key(LoginForm.Key.TAB);
		f.key(LoginForm.Key.ESCAPE);
		check("Escape does not get past the screen", !f.done() && sent.isEmpty() && f.message().startsWith("Sign in to play"));
		click(f, "go");
		same("sent to the server", List.of("register\t" + GOOD), sent);
		check("waiting for the answer", f.busy());
		f.typed("zzz");
		f.submit();
		same("nothing more while waiting", 1, sent.size());
		check("the server asks again every few seconds: what is typed stays", f.receive(need(true, 100, 5), now) && f.typed() == GOOD.length());
		Paper waiting = new Paper();
		f.render(waiting, 427, 240, 0, 0, now);
		check("it says so", waiting.says("One moment..."));
		f.receive(Wire.join(Wire.ERROR, "Too easy to guess. Choose another.", 5), now);
		check("the server's complaint shows", !f.busy() && f.messageIsError() && f.message().startsWith("Too easy"));
		check("what was typed is still there when registering", f.typed() == GOOD.length());
		f.submit();
		f.receive(Wire.join(Wire.OK, Wire.REGISTER), now);
		check("in", f.done() && f.typed() == 0);
		f.typed("abc");
		check("nothing is typed after that", f.typed() == 0);

		// No answer.
		sent.clear();
		LoginForm silent = new LoginForm(sent::add);
		silent.receive(need(false, 120, 5), now);
		silent.typed(GOOD);
		silent.submit();
		Paper late = new Paper();
		silent.render(late, 427, 240, 0, 0, System.currentTimeMillis() + 9000);
		check("a server that does not answer is not waited for for ever", !silent.busy() && silent.message().startsWith("No answer"));

		// A known player.
		sent.clear();
		LoginForm k = new LoginForm(sent::add);
		k.receive(need(false, 30, 2), now);
		check("sign in", !k.register());
		Paper p = new Paper();
		k.render(p, 427, 240, 0, 0, now);
		check("it asks for the password once", p.says("Welcome back, Alex!") && p.says("Enter the realm") && !p.says("The same again") && k.place("again") == null);
		check("few tries are said", p.says("2 tries left."));
		check("and the time", p.says("Time left 0:30"));
		k.key(LoginForm.Key.TAB);
		same("Tab has nowhere to go", 0, k.focus());
		k.typed("lava-bucket8");
		k.key(LoginForm.Key.ENTER);
		same("sent", List.of("login\tlava-bucket8"), sent);
		k.receive(Wire.join(Wire.ERROR, "Wrong password. 1 try left.", 1), now);
		check("a wrong password is wiped", k.typed() == 0 && k.triesLeft() == 1 && !k.busy());
		click(k, "show");
		check("the box to see the typing", k.shown());
		k.typed("abc");
		Paper seen = new Paper();
		k.render(seen, 427, 240, 0, 0, now);
		check("shows it", seen.says("abc"));
		click(k, "show");
		Paper hidden = new Paper();
		k.render(hidden, 427, 240, 0, 0, now);
		check("or hides it", !hidden.says("abc") && hidden.says("***"));
		k.typed("x".repeat(60));
		same("no longer than the server allows", 32, k.typed());
		click(k, "leave");
		click(k, "leave");
		same("leaving is said once", List.of("login\tlava-bucket8", "quit"), sent);
		k.submit();
		same("and nothing after", 2, sent.size());
		check("the question can change", k.receive(need(true, 120, 5), now) && k.register() && k.typed() == 0);

		float[] wide = Surface.cover(427, 240), narrow = Surface.cover(320, 240), flat = Surface.cover(800, 240);
		check("a window of the picture's shape shows nearly all of it", wide[2] - wide[0] > 0.98f && wide[3] - wide[1] > 0.98f);
		check("a narrow window cuts the sides and keeps the hero", narrow[0] > 0.1f && narrow[2] < 1f && narrow[1] == 0 && narrow[3] == 1 && narrow[2] > 0.8f);
		check("a flat window cuts above and below", flat[0] == 0 && flat[2] == 1 && flat[1] > 0 && flat[3] < 1);
	}

	/** A server for the door, for the test: it remembers what it was asked to do. */
	private static final class FakeHost implements Door.Host {
		final List<String> did = new ArrayList<>(), log = new ArrayList<>(), warnings = new ArrayList<>();
		final java.util.Set<UUID> online = new java.util.HashSet<>(), screens = new java.util.HashSet<>(), heldBack = new java.util.HashSet<>(), kept = new java.util.HashSet<>();
		final java.util.Map<UUID, String> who = new java.util.HashMap<>();
		final List<Runnable> soon = new ArrayList<>();
		boolean dialogs = true;
		long now = 1_000_000;
		Door door;

		UUID join(String name, boolean screen) {
			UUID id = UUID.nameUUIDFromBytes(("door:" + name).getBytes(StandardCharsets.UTF_8));
			online.add(id);
			who.put(id, name);
			if (screen) screens.add(id);
			door.joined(id, name);
			return id;
		}

		void leave(UUID id) {
			online.remove(id);
			screens.remove(id);
			door.left(id);
		}

		/** So many ticks of the server; a tick is a twentieth of a second on the clock as well. */
		void ticks(int n) {
			for (int i = 0; i < n; i++) {
				now += 50;
				List<Runnable> run = new ArrayList<>(soon);
				soon.clear();
				for (Runnable r : run) r.run();
				door.tick();
			}
		}

		/** What was done since the last look, and forgets it. */
		String done() {
			String all = String.join(" | ", did);
			did.clear();
			return all;
		}

		private void note(UUID player, String what) {
			did.add(who.getOrDefault(player, "?") + " " + what);
		}

		@Override
		public boolean online(UUID player) {
			return online.contains(player);
		}

		@Override
		public boolean hasScreen(UUID player) {
			return screens.contains(player);
		}

		@Override
		public void toScreen(UUID player, String text) {
			note(player, "screen:" + text.replace('\t', ','));
		}

		@Override
		public boolean dialog(UUID player, String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error) {
			if (!dialogs) return false;
			note(player, "dialog:" + (register ? "register" : "login") + (error == null ? "" : ":" + error));
			return true;
		}

		@Override
		public void closeDialog(UUID player) {
			note(player, "dialog closed");
		}

		@Override
		public void say(UUID player, String text, Door.Tone tone) {
			note(player, "chat " + tone + ":" + text);
		}

		@Override
		public void bar(UUID player, String text) {
			note(player, "bar:" + text);
		}

		@Override
		public void title(UUID player, String title, String below) {
			note(player, "title:" + below);
		}

		@Override
		public void kick(UUID player, String why) {
			note(player, "kicked:" + why);
			leave(player);
		}

		@Override
		public void keep(UUID player) {
			kept.add(player);
		}

		@Override
		public void back(UUID player) {
		}

		@Override
		public void release(UUID player) {
			kept.remove(player);
		}

		@Override
		public void hold(UUID player, boolean held) {
			if (held) heldBack.add(player);
			else heldBack.remove(player);
		}

		@Override
		public void work(Runnable slow) {
			slow.run();
		}

		@Override
		public void soon(Runnable task) {
			soon.add(task);
		}

		@Override
		public void log(String text) {
			log.add(text);
		}

		@Override
		public void warn(String text) {
			warnings.add(text);
		}

		boolean logged(String part) {
			for (String l : log) if (l.contains(part)) return true;
			return false;
		}
	}

	private static FakeHost host(Path dir) {
		FakeHost h = new FakeHost();
		h.door = new Door(h, () -> h.now);
		h.door.start(dir);
		return h;
	}

	/** The door: the sign-in as a Paper server runs it through Dyna's Core. */
	private static void door() throws Exception {
		Path dir = Files.createTempDirectory("door");
		FakeHost h = host(dir);
		Door door = h.door;
		check("door: the first start writes the settings", Files.isRegularFile(dir.resolve("settings.properties")));
		check("door: and says in the log that everybody is asked", h.logged("asks everybody for their password: 0 player(s) known; 120 seconds, 5 tries"));

		// A new player whose game does not have the mod.
		UUID ann = h.join("Ann", false);
		check("door: a player is held from the moment they join", door.held(ann) && h.heldBack.contains(ann) && h.kept.contains(ann));
		same("door: nothing is shown in the first moment (a game with the mod may still say so)", "", h.done());
		h.ticks(20);
		String told = h.done();
		check("door: after a second, chat tells a new player what to type (" + told + ")", told.startsWith("Ann chat GOLD:Welcome to ") && told.contains("/register <password> <password>") && !told.contains("dialog"));
		h.ticks(60);
		same("door: the dialog waits for the game to have loaded the world", "", h.done());
		door.loaded(ann);
		h.ticks(1);
		same("door: then it is shown, with two boxes for a new player", "Ann dialog:register", h.done());
		h.ticks(200);
		same("door: and not again while it stands", "", h.done());
		door.nudged(ann);
		h.ticks(1);
		same("door: a click or a line of chat means the dialog is gone: it is shown again", "Ann dialog:register", h.done());
		door.nudged(ann);
		h.ticks(30);
		same("door: but not twice within two seconds", "", h.done());
		h.ticks(20);
		door.pressed(ann, "submit", GOOD, "other-pass7");
		h.ticks(1);
		same("door: two passwords that differ: said in chat, and the dialog comes back with it in red",
				"Ann chat RED:The two are not the same. Type it again. | Ann dialog:register:The two are not the same. Type it again.", h.done());
		check("door: still held", door.held(ann));
		check("door: the console's list names who stands at the door, how they are asked and what they were told",
				door.status().toString().contains("1 at the door; dialogs work") && door.status().toString().contains("Ann: asked by the dialog to choose a password")
						&& door.status().toString().contains("told: The two are not the same"));
		h.ticks(25);
		door.pressed(ann, "submit", "abc", "abc");
		h.ticks(1);
		check("door: a password that is too short is refused the same way (" + h.did + ")", h.done().contains("Ann dialog:register:Too short") && door.held(ann));
		h.ticks(25);
		door.pressed(ann, "submit", GOOD, GOOD);
		h.ticks(1);
		String in = h.done();
		check("door: the same twice opens the gate: the dialog goes, and the other mods hear the player again (" + in + ")",
				!door.held(ann) && !h.heldBack.contains(ann) && !h.kept.contains(ann) && in.contains("Ann dialog closed") && in.contains("Ann bar:Your password is kept. Welcome to "));
		check("door: the log says so, without the password", h.logged("Ann chose a password and is in") && !String.join(" ", h.log).contains(GOOD));
		String file = Files.readString(dir.resolve("passwords.txt"));
		check("door: the password is written down, and not as it was typed", file.contains("\tAnn\t") && !file.contains(GOOD));
		h.ticks(300);
		same("door: a player who is in is left alone", "", h.done());
		same("door: the console's list of players", "1 player(s) have a password: Ann", door.list());

		// The same player again: /logout, a wrong password in the dialog, the right one typed.
		same("door: /logout puts a player back before the gate", null, door.logout(ann, "Ann"));
		check("door: held again", door.held(ann) && h.heldBack.contains(ann));
		h.ticks(3);
		String again = h.done();
		check("door: a known player is told to type /login, and gets the dialog with one box at once (" + again + ")",
				again.contains("Ann chat GOLD:Welcome back to ") && again.contains("/login <password>") && again.endsWith("Ann dialog:login"));
		h.ticks(25);
		door.pressed(ann, "submit", "wrong-pass1", "");
		h.ticks(1);
		same("door: a wrong password stays out, and the dialog says how many tries are left",
				"Ann chat RED:Wrong password. 4 tries left. | Ann dialog:login:Wrong password. 4 tries left.", h.done());
		h.ticks(25);
		same("door: /login without a password", "Type: /login <password>", door.typed(ann, false, "  "));
		same("door: /login with the password is looked at", null, door.typed(ann, false, GOOD));
		h.ticks(1);
		String typed = h.done();
		check("door: and opens the gate; the dialog that still stood goes (" + typed + ")", !door.held(ann) && typed.contains("Ann dialog closed") && typed.contains("Ann bar:Welcome back to "));
		same("door: /login when in already", "You are signed in already.", door.typed(ann, false, GOOD));
		check("door: the log says who signed in", h.logged("Ann signed in"));

		// Changing the password.
		same("door: /changepassword wants two words", "Type: /changepassword <old> <new>", door.change(ann, "Ann", "one"));
		same("door: /changepassword with the old and a new one", null, door.change(ann, "Ann", GOOD + " magma-cube77"));
		h.ticks(1);
		same("door: is done and said", "Ann chat GREEN:Your password is changed.", h.done());
		check("door: the log says so, without either password", h.logged("Ann changed their password") && !String.join(" ", h.log).contains("magma-cube77"));
		same("door: with a wrong old one it is not", null, door.change(ann, "Ann", GOOD + " other-pass77"));
		h.ticks(1);
		same("door: and that is said", "Ann chat RED:The old password is wrong.", h.done());
		h.leave(ann);

		// A player whose game has the mod: its own screen, no dialog, no chat.
		UUID bob = h.join("Bob", true);
		same("door: a game with the mod is told at once what its screen is to ask", "Bob screen:need,register,Dyna\uD83D\uDC51Realm,Bob,120,5,6,32", h.done());
		h.ticks(100);
		String reminded = h.done();
		check("door: no dialog and no chat for it; it is told again every five seconds, with the time that is left (" + reminded + ")",
				reminded.matches("Bob screen:need,register,Dyna\uD83D\uDC51Realm,Bob,11[5-9],5,6,32"));
		door.fromScreen(bob, Wire.join(Wire.LOGIN, GOOD));
		h.ticks(1);
		same("door: signing in without a password chosen is answered on the screen", "Bob screen:error,You are new here. Choose a password first.,5", h.done());
		h.ticks(25);
		door.fromScreen(bob, "x".repeat(Wire.MAX_CHARS + 1));
		door.fromScreen(bob, "nonsense");
		h.ticks(1);
		same("door: what is no word of the screen's is not answered", "", h.done());
		door.fromScreen(bob, Wire.join(Wire.REGISTER, "bobs-password1"));
		h.ticks(1);
		String bobIn = h.done();
		check("door: a password from the screen opens the gate, and the screen is told (" + bobIn + ")", !door.held(bob) && bobIn.startsWith("Bob screen:ok,register") && !bobIn.contains("dialog"));
		door.fromScreen(bob, Wire.join(Wire.QUIT));
		same("door: the screen's words count for nothing once a player is in", "", h.done());
		h.leave(bob);

		// A game that says a moment after joining that it has the mod.
		UUID cy = h.join("Cy", false);
		h.ticks(5);
		h.screens.add(cy);
		door.ready(cy);
		same("door: a game that says a moment later that it has the mod gets the screen, and never the line in chat", "Cy screen:need,register,Dyna\uD83D\uDC51Realm,Cy,120,5,6,32", h.done());
		h.ticks(150);
		check("door: nor the dialog (" + h.did + ")", !h.done().contains("dialog") && door.status().toString().contains("Cy: asked by the mod's screen"));
		door.fromScreen(cy, Wire.join(Wire.QUIT));
		same("door: the screen's way out", "Cy kicked:See you soon!", h.done());
		check("door: who leaves is not at the door any more", !door.held(cy) && !h.kept.contains(cy));
		UUID di = h.join("Di", false);
		door.loaded(di);
		h.ticks(2);
		h.done();
		h.screens.add(di);
		door.ready(di);
		same("door: a dialog that was shown already is taken away for the screen", "Di dialog closed | Di screen:need,register,Dyna\uD83D\uDC51Realm,Di,120,5,6,32", h.done());
		door.pressed(di, "leave", "", "");
		same("door: the dialog's way out", "Di kicked:See you soon!", h.done());

		// Too slow, and too many wrong passwords.
		UUID eve = h.join("Eve", false);
		h.ticks(120 * 20 - 21);
		check("door: within the time a player stays", h.online.contains(eve) && door.held(eve));
		h.done();
		h.ticks(40);
		check("door: a player who takes too long is sent away (" + h.did + ")", h.done().contains("Eve kicked:You took too long to sign in.") && !door.held(eve) && h.logged("Eve took too long to sign in"));
		ann = h.join("Ann", false);
		String last = "";
		for (int i = 0; i < 5; i++) {
			h.ticks(25);
			h.done();
			door.typed(ann, false, "wrong-pass" + i);
			h.ticks(1);
			last = h.done();
		}
		check("door: five wrong passwords and the player is sent away (" + last + ")", last.contains("Ann kicked:Too many wrong passwords.") && !door.held(ann) && h.logged("Ann was sent away"));

		// The owner, at the console.
		same("door: the console resets a password nobody has", "No player called Nobody has a password here.", door.reset("Nobody"));
		bob = h.join("Bob", true);
		h.done();
		same("door: the console resets a player's password", "Bob will choose a new password when they next join.", door.reset("bob"));
		same("door: a player who is there is sent out to come again", "Bob kicked:Your password was reset. Join again and choose a new one.", h.done());
		bob = h.join("Bob", true);
		check("door: and is then asked to choose a new one (" + h.did + ")", h.done().startsWith("Bob screen:need,register"));
		h.leave(bob);

		// A server that shows no dialogs: chat, large words, and a line above the hotbar.
		h.dialogs = false;
		UUID flo = h.join("Flo", false);
		door.loaded(flo);
		h.ticks(1);
		same("door: a server that cannot show the dialog says what to type in large words", "Flo title:/register <password> <password>", h.done());
		check("door: and the log says why", h.warnings.toString().contains("shows no sign-in dialog"));
		h.ticks(20);
		check("door: chat says it as well (" + h.did + ")", h.done().contains("Flo chat GOLD:Welcome to "));
		h.ticks(100);
		check("door: and a line above the hotbar, every five seconds, with the time left (" + h.did + ")", h.done().contains("Flo bar:/register <password> <password>   ("));
		same("door: /register with one word", "Type the password twice, without spaces in it: /register <password> <password>", door.typed(flo, true, GOOD));
		same("door: /register with two that differ", "The two are not the same. Type it again.", door.typed(flo, true, GOOD + " " + GOOD + "x"));
		same("door: /register with the same twice", null, door.typed(flo, true, GOOD + " " + GOOD));
		h.ticks(1);
		String floIn = h.done();
		check("door: opens the gate, and no dialog is spoken of (" + floIn + ")", !door.held(flo) && !floIn.contains("dialog"));

		// The server stops with somebody at the door.
		UUID gus = h.join("Gus", false);
		door.stop();
		check("door: when the sign-in stops nobody stays held by it", !door.held(gus) && !h.heldBack.contains(gus) && !h.kept.contains(gus));

		// Passwords that cannot be read: nobody gets in, and nobody can take a name.
		Files.write(dir.resolve("passwords.txt"), new byte[] {'a', (byte) 0xC3, (byte) 0x28, '\n'});
		FakeHost broken = host(dir);
		check("door: passwords that cannot be read are said in the log", broken.warnings.toString().contains("nobody can sign in until that is put right"));
		UUID hal = broken.join("Hal", false);
		check("door: then a player is held", broken.door.held(hal));
		broken.ticks(1);
		same("door: and shown out, with the reason", "Hal kicked:The sign-in of this server is out of order. Please tell the owner.", broken.done());
		check("door: the console's list says it is out of order", broken.door.status().toString().contains("OUT OF ORDER"));
		Files.delete(dir.resolve("passwords.txt"));

		// A file with a line that cannot be read.
		Files.writeString(dir.resolve("passwords.txt"), file + "this is no line of the file\n");
		FakeHost damaged = host(dir);
		boolean copy;
		try (var list = Files.list(dir)) {
			copy = list.anyMatch(f -> f.getFileName().toString().endsWith(".damaged.txt"));
		}
		check("door: a file with a line that cannot be read is kept as it was, and the rest is used", copy && damaged.warnings.toString().contains("1 line(s)") && damaged.logged("1 player(s) known"));

		// Which commands a held player may type, and which lines of a log give a password away.
		for (String c : List.of("login x", "/login x", "register a a", "REGISTER a a", " login", "realmlogin:login x")) check("door: \"" + c + "\" is let through before the gate", Door.signsIn(c));
		for (String c : List.of("logout", "loginx", "say login x", "changepassword a b", "realmlogin reset Ann", "", "tp 0 0 0")) check("door: \"" + c + "\" is not", !Door.signsIn(c));
		for (String l : List.of("Ann issued server command: /login lava-bucket9", "Ann issued server command: /register a a", "[12:00:00 INFO]: Ann issued server command: /changepassword a b",
				"Ann issued server command: /realmlogin:login x", "Ann issued server command: /LOGIN x")) {
			check("door: the log line \"" + l + "\" gives a password away", Door.tellsPassword(l));
		}
		for (String l : List.of("Ann issued server command: /logout", "Ann issued server command: /login", "Ann issued server command: /say login now", "<Ann> /login x is how you sign in", "Ann signed in",
				"Ann issued server command: /loginfo x")) {
			check("door: the log line \"" + l + "\" does not", !Door.tellsPassword(l));
		}
	}

	public static void main(String[] args) throws Exception {
		accounts();
		settings();
		gate();
		wire();
		form();
		door();
		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}

package com.dynacrown.realmlogin.test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.dynacrown.realmlogin.core.Accounts;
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

	public static void main(String[] args) throws Exception {
		accounts();
		settings();
		gate();
		wire();
		form();
		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}

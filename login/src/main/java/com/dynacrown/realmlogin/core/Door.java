package com.dynacrown.realmlogin.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The sign-in as a server that is not the game itself runs it (a Paper server, through the
 * plugin Dyna's Core): who is held, what each player is shown and when, and what becomes of a
 * password. It knows nothing of any server: what it wants done it asks of a {@link Host}.
 *
 * <p>All of it is called on the server's own thread, but {@link #held}, {@link #loaded} and
 * {@link #nudged}, which may be called from anywhere.
 */
public final class Door {
	/** How a line of chat is to look. */
	public enum Tone {
		GOLD, RED, GREEN, GREY
	}

	/** What the sign-in asks of the server it runs on. */
	public interface Host {
		/** Whether the player is on the server. */
		boolean online(UUID player);

		/** Whether the player's game has this mod, and so its own screen. */
		boolean hasScreen(UUID player);

		/** One text for the mod's screen in the player's game. */
		void toScreen(UUID player, String text);

		/**
		 * Shows the game's own dialog to a player whose game does not have the mod. False when
		 * this server cannot: the player is then told in chat what to type.
		 */
		boolean dialog(UUID player, String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error);

		/** Takes the dialog off the player's screen, if it is there. */
		void closeDialog(UUID player);

		/** A line of chat. */
		void say(UUID player, String text, Tone tone);

		/** A line above the player's hotbar. */
		void bar(UUID player, String text);

		/** Large words in the middle of the screen. */
		void title(UUID player, String title, String below);

		void kick(UUID player, String why);

		/** The player is held from now: remember where they stand, and close what they have open. */
		void keep(UUID player);

		/** Put a held player back where they stood, should they be elsewhere. */
		void back(UUID player);

		/** The player is not held any more (or gone): forget where they stood. */
		void release(UUID player);

		/** Tell whoever runs the other mods that this player is held, or not: they are not to hear them. */
		void hold(UUID player, boolean held);

		/** Run this away from the server's own thread: it is slow. One after another. */
		void work(Runnable slow);

		/** Run this on the server's own thread, soon. */
		void soon(Runnable task);

		void log(String text);

		void warn(String text);
	}

	/** What is to be shown to a held player whose game does not have this mod. */
	private static final class Ask {
		/** The tick at which the dialog is to be shown; -1 when nothing is due. */
		int showAt = -1;
		/** The tick at which it was last shown; far back when never. */
		int shownAt = NEVER;
		/** The tick at which the player is told in chat what to type; -1 when that is done. */
		int tellAt = -1;
		/** The player's game has said that it is done loading the world. */
		volatile boolean loaded;
		/** The dialog was shown after that. */
		boolean sinceLoaded;
		/** The player's game tried something a game with the dialog open cannot do: the dialog is gone. */
		volatile boolean nudged;
		/** What was wrong with the last password, for the dialog's red line. */
		String error;
	}

	private static final int NEVER = -100000;

	private final Host host;
	private final LongSupplier clock;
	private volatile Gate gate;
	/** Why nobody can be let in: the passwords could not be read. Null when all is well. */
	private volatile String broken;
	/** The held players, and their names. */
	private final Map<UUID, String> names = new ConcurrentHashMap<>();
	/** The held players whose game has the screen; the others are shown the dialog, or told what to type. */
	private final Set<UUID> withScreen = ConcurrentHashMap.newKeySet();
	/** The held players whose game does not have it. */
	private final Map<UUID, Ask> asks = new ConcurrentHashMap<>();
	/** False once this server has refused the dialog: then chat tells what to type. */
	private volatile boolean dialogs = true;
	private int ticks;

	public Door(Host host, LongSupplier clock) {
		this.host = host;
		this.clock = clock;
	}

	/** The gate, or null before {@link #start}. */
	public Gate gate() {
		return gate;
	}

	/** True while this player has not signed in: nothing they do may count. */
	public boolean held(UUID id) {
		Gate g = gate;
		return g != null && g.held(id);
	}

	/** Whether a typed command is one of the two with which a player signs in by typing. */
	public static boolean signsIn(String command) {
		if (command == null) return false;
		String c = command.stripLeading().toLowerCase(Locale.ROOT);
		if (c.startsWith("/")) c = c.substring(1);
		if (c.startsWith("realmlogin:")) c = c.substring("realmlogin:".length());
		return c.equals("login") || c.startsWith("login ") || c.equals("register") || c.startsWith("register ");
	}

	/**
	 * Whether a line of a server's log gives a password away: a server that writes down what its
	 * players type as commands writes "/login my-password" too. Such a line is kept out of the log.
	 */
	public static boolean tellsPassword(String line) {
		if (line == null) return false;
		int at = line.indexOf("issued server command: ");
		if (at < 0) return false;
		String c = line.substring(at + "issued server command: ".length()).stripLeading().toLowerCase(Locale.ROOT);
		if (c.startsWith("/")) c = c.substring(1);
		if (c.startsWith("realmlogin:")) c = c.substring("realmlogin:".length());
		return c.startsWith("login ") || c.startsWith("register ") || c.startsWith("changepassword ");
	}

	// ------------------------------------------------------------------ the server starts

	/** Reads the settings and the passwords from {@code dir}; both files are made there when missing. */
	public void start(Path dir) {
		Settings settings = Settings.load(dir.resolve("settings.properties"));
		Path file = dir.resolve("passwords.txt");
		Accounts accounts = new Accounts();
		broken = null;
		try {
			int bad = accounts.load(file);
			if (bad > 0) {
				// The file is written anew with the next password; what could not be read would be gone. Keep it.
				Path copy = file.resolveSibling("passwords-" + clock.getAsLong() + ".damaged.txt");
				Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
				host.warn(bad + " line(s) of " + file + " could not be read. Those players will be asked to choose a password again. The file as it was is kept as " + copy.getFileName());
			}
		} catch (IOException | RuntimeException e) {
			// Going on with an empty list would let anybody choose a new password for any name. Nobody gets in.
			broken = e.toString();
			host.warn("The passwords in " + file + " could not be read: nobody can sign in until that is put right (" + e + ")");
		}
		gate = new Gate(accounts, settings);
		host.log(settings.serverName + " asks everybody for their password: " + accounts.size() + " player(s) known; " + settings.seconds + " seconds, " + settings.tries + " tries");
	}

	/** The server stops, or the mod is taken away: nobody is held by a sign-in that is not there. */
	public void stop() {
		for (UUID id : new ArrayList<>(names.keySet())) {
			if (asks.containsKey(id) && dialogs) host.closeDialog(id);
			host.release(id);
			host.hold(id, false);
		}
		names.clear();
		withScreen.clear();
		asks.clear();
		gate = null;
	}

	// ------------------------------------------------------------------ a player comes and goes

	public void joined(UUID id, String name) {
		Gate g = gate;
		if (g == null || id == null) return;
		g.hold(id);
		host.hold(id, true);
		if (broken != null) {
			names.put(id, name == null ? "" : name);
			host.soon(() -> host.kick(id, "The sign-in of this server is out of order. Please tell the owner."));
			return;
		}
		hold(g, id, name == null ? "" : name, true);
	}

	/**
	 * Puts a player before the gate where they stand, and tells them what is needed.
	 *
	 * @param joining true when the player's game is still loading the world
	 */
	private void hold(Gate g, UUID id, String name, boolean joining) {
		Gate.Need need = g.enter(id, name, clock.getAsLong());
		names.put(id, name);
		host.keep(id);
		if (host.hasScreen(id)) {
			withScreen.add(id);
			asks.remove(id);
			sendNeed(g, id, need);
			return;
		}
		withScreen.remove(id);
		// The dialog waits until the player's game has loaded the world (it says so), or five seconds:
		// a game still showing "Loading terrain" has no place for it yet. The line in chat waits a
		// second: a game that has the mod may say so a moment after it joined.
		Ask ask = new Ask();
		ask.loaded = !joining;
		ask.tellAt = ticks + (joining ? 20 : 1);
		ask.showAt = dialogs ? ticks + (joining ? 100 : 2) : -1;
		asks.put(id, ask);
	}

	/** The player's game has said that it has this mod: its own screen takes over from the dialog. */
	public void ready(UUID id) {
		Gate g = gate;
		if (g == null || !g.held(id) || withScreen.contains(id) || !names.containsKey(id) || broken != null) return;
		if (!host.hasScreen(id)) return;
		Ask ask = asks.remove(id);
		if (ask != null && ask.shownAt != NEVER && dialogs) host.closeDialog(id);
		Gate.Need need = g.need(id, clock.getAsLong());
		if (need == null) return;
		withScreen.add(id);
		sendNeed(g, id, need);
	}

	public void left(UUID id) {
		Gate g = gate;
		if (g != null) g.leave(id);
		names.remove(id);
		withScreen.remove(id);
		asks.remove(id);
		host.release(id);
	}

	/** {@code /logout}: back before the gate, as on joining. Why not, or null when done. */
	public String logout(UUID id, String name) {
		Gate g = gate;
		if (g == null || broken != null) return "Nobody is asked for a password here.";
		if (g.held(id)) return "You have not signed in yet.";
		g.hold(id);
		host.hold(id, true);
		hold(g, id, name == null ? "" : name, false);
		return null;
	}

	/** Called from anywhere: the player's game has loaded the world. */
	public void loaded(UUID id) {
		Ask ask = asks.get(id);
		if (ask != null) ask.loaded = true;
	}

	/** Called from anywhere: the player's game tried something it cannot do with the dialog open. */
	public void nudged(UUID id) {
		Ask ask = asks.get(id);
		if (ask != null) ask.nudged = true;
	}

	private static String whatToType(Gate.Need need) {
		return need.register() ? "/register <password> <password>" : "/login <password>";
	}

	private void sendNeed(Gate g, UUID id, Gate.Need need) {
		Settings s = g.settings();
		host.toScreen(id, Wire.join(Wire.NEED, need.register() ? Wire.REGISTER : Wire.LOGIN, s.serverName, names.getOrDefault(id, ""), need.secondsLeft(), need.triesLeft(), s.minLength, s.maxLength));
	}

	/** For a server that shows no dialog: the server's name and what to type, large, in the middle of the screen. */
	private void bigWords(UUID id, Settings s, Gate.Need need) {
		host.title(id, s.serverName, whatToType(need));
	}

	private void showDialog(Gate g, UUID id, Ask ask) {
		ask.showAt = -1;
		ask.shownAt = ticks;
		ask.nudged = false;
		if (ask.loaded) ask.sinceLoaded = true;
		Gate.Need need = g.need(id, clock.getAsLong());
		if (need == null || !dialogs) return;
		Settings s = g.settings();
		boolean shown;
		try {
			shown = host.dialog(id, s.serverName, names.getOrDefault(id, ""), need.register(), s.minLength, s.maxLength, need.secondsLeft(), ask.error);
		} catch (RuntimeException | LinkageError e) {
			host.warn("The sign-in dialog could not be shown: " + e);
			shown = false;
		}
		if (shown) return;
		dialogs = false;
		host.warn("This server shows no sign-in dialog: players without the mod are told to type /register or /login instead");
		bigWords(id, s, need);
	}

	// ------------------------------------------------------------------ a password is given

	/** What the mod's screen in a player's game sent. */
	public void fromScreen(UUID id, String text) {
		Gate g = gate;
		if (g == null || text == null || text.length() > Wire.MAX_CHARS || !g.held(id) || !names.containsKey(id)) return;
		String[] p = Wire.split(text);
		switch (p[0]) {
			case Wire.QUIT -> host.kick(id, "See you soon!");
			case Wire.REGISTER, Wire.LOGIN -> submit(g, id, Wire.REGISTER.equals(p[0]), p.length > 1 ? p[1] : "");
			default -> {
			}
		}
	}

	/** A button of the dialog was pressed: "submit" or "leave", with what the boxes held. */
	public void pressed(UUID id, String button, String password, String again) {
		Gate g = gate;
		if (g == null || !g.held(id) || !names.containsKey(id)) {
			// A dialog left over from before: away with it.
			if (dialogs && host.online(id)) host.closeDialog(id);
			return;
		}
		if ("leave".equals(button)) {
			host.kick(id, "See you soon!");
			return;
		}
		if (!"submit".equals(button)) return;
		Gate.Need need = g.need(id, clock.getAsLong());
		if (need == null) return;
		// The button has closed the dialog on the player's side. Until the answer is there, a click of
		// theirs is not to bring the old dialog back: the answer brings the new one, or lets them in.
		Ask ask = asks.get(id);
		if (ask != null) ask.shownAt = ticks;
		String first = password == null ? "" : password, second = again == null ? "" : again;
		if (need.register() && !first.equals(second)) {
			wrong(id, "The two are not the same. Type it again.");
			return;
		}
		submit(g, id, need.register(), first);
	}

	/** Tells a player without the mod what was wrong: in the dialog, shown anew, and in chat. */
	private void wrong(UUID id, String why) {
		host.say(id, why, Tone.RED);
		Ask ask = asks.get(id);
		if (ask == null) return;
		ask.error = why;
		if (dialogs) ask.showAt = ticks;
	}

	/**
	 * {@code /login} and {@code /register}, typed. What to tell the player at once, or null when
	 * the password is being looked at (the answer follows).
	 */
	public String typed(UUID id, boolean register, String words) {
		Gate g = gate;
		if (g == null) return "Nobody is asked for a password here.";
		if (!g.held(id) || !names.containsKey(id)) return "You are signed in already.";
		String password = words == null ? "" : words.trim();
		if (register) {
			String[] two = password.split("\\s+");
			if (two.length != 2) return "Type the password twice, without spaces in it: /register <password> <password>";
			if (!two[0].equals(two[1])) return "The two are not the same. Type it again.";
			password = two[0];
		} else if (password.isEmpty()) {
			return "Type: /login <password>";
		}
		submit(g, id, register, password);
		return null;
	}

	private void submit(Gate g, UUID id, boolean register, String password) {
		host.work(() -> {
			Gate.Outcome outcome;
			try {
				outcome = g.submit(id, register, password, clock.getAsLong());
			} catch (RuntimeException e) {
				host.warn("A password could not be looked at: " + e);
				return;
			}
			host.soon(() -> answer(g, id, outcome));
		});
	}

	private void answer(Gate g, UUID id, Gate.Outcome outcome) {
		if (g != gate || !host.online(id)) return;
		String name = names.getOrDefault(id, "?");
		switch (outcome.kind()) {
			case REGISTERED, SIGNED_IN -> {
				boolean fresh = outcome.kind() == Gate.Kind.REGISTERED;
				// Their own game may have let them fall or drift meanwhile: back to where the server kept them.
				host.back(id);
				host.release(id);
				boolean plain = !withScreen.remove(id);
				if (!plain) host.toScreen(id, Wire.join(Wire.OK, fresh ? Wire.REGISTER : Wire.LOGIN));
				// A game without the mod may have the dialog up (signing in by /login leaves it there): away with it.
				asks.remove(id);
				names.remove(id);
				if (plain && dialogs) host.closeDialog(id);
				host.hold(id, false);
				String realm = g.settings().serverName;
				host.bar(id, fresh ? "Your password is kept. Welcome to " + realm + "!" : "Welcome back to " + realm + "!");
				if (fresh) host.say(id, "You will be asked for your password each time you join. /changepassword <old> <new> changes it.", Tone.GREY);
				host.log(name + (fresh ? " chose a password and is in" : " signed in"));
			}
			case ERROR -> {
				if (withScreen.contains(id)) host.toScreen(id, Wire.join(Wire.ERROR, outcome.text(), outcome.triesLeft()));
				else wrong(id, outcome.text());
			}
			case KICK -> {
				host.log(name + " was sent away: " + outcome.text());
				host.kick(id, outcome.text());
			}
			case NONE -> {
			}
		}
	}

	/** {@code /changepassword <old> <new>}. What to tell the player at once, or null when it is being done. */
	public String change(UUID id, String name, String words) {
		Gate g = gate;
		if (g == null) return "There is no password to change here.";
		if (g.held(id)) return "Sign in first.";
		String[] two = (words == null ? "" : words.trim()).split("\\s+");
		if (two.length != 2) return "Type: /changepassword <old> <new>";
		host.work(() -> {
			String why;
			try {
				why = g.change(id, name, two[0], two[1], clock.getAsLong());
			} catch (RuntimeException e) {
				why = "The server could not do that. Try again.";
			}
			String said = why;
			host.soon(() -> {
				if (!host.online(id)) return;
				if (said == null) {
					host.say(id, "Your password is changed.", Tone.GREEN);
					host.log(name + " changed their password");
				} else {
					host.say(id, said, Tone.RED);
				}
			});
		});
		return null;
	}

	// ------------------------------------------------------------------ for the owner, at the console

	/** A player who forgot their password chooses a new one. What to tell the console. */
	public String reset(String who) {
		Gate g = gate;
		if (g == null) return "The sign-in is not running.";
		Accounts.Entry entry = who == null ? null : g.accounts().byName(who);
		if (entry == null) return "No player called " + who + " has a password here.";
		g.accounts().remove(entry.id());
		if (g.accounts().problem() != null) return "The passwords could not be written down: " + g.accounts().problem();
		if (host.online(entry.id())) host.kick(entry.id(), "Your password was reset. Join again and choose a new one.");
		return entry.name() + " will choose a new password when they next join.";
	}

	public String list() {
		Gate g = gate;
		if (g == null) return "The sign-in is not running.";
		StringBuilder all = new StringBuilder();
		for (Accounts.Entry e : g.accounts().all()) all.append(all.length() == 0 ? "" : ", ").append(e.name());
		return g.accounts().size() + " player(s) have a password: " + all;
	}

	/** Who stands at the door right now, and how each is asked. */
	public List<String> status() {
		List<String> out = new ArrayList<>();
		Gate g = gate;
		if (g == null) {
			out.add("The sign-in is not running.");
			return out;
		}
		out.add(g.settings().serverName + " sign-in: " + g.accounts().size() + " player(s) have a password; " + names.size() + " at the door; "
				+ (broken != null ? "OUT OF ORDER, the passwords could not be read" : dialogs ? "dialogs work" : "no dialogs on this server"));
		long now = clock.getAsLong();
		for (Map.Entry<UUID, String> e : names.entrySet()) {
			UUID id = e.getKey();
			Gate.Need need = g.need(id, now);
			if (need == null) continue;
			Ask ask = asks.get(id);
			String how = withScreen.contains(id) ? "the mod's screen" : ask == null ? "nothing yet" : !dialogs ? "chat" : ask.shownAt == NEVER ? "the dialog, not shown yet" : "the dialog";
			out.add("  " + e.getValue() + ": asked by " + how + " to " + (need.register() ? "choose a password" : "give their password") + ", " + need.secondsLeft() + " s left"
					+ (ask != null && ask.error != null ? "; told: " + ask.error : ""));
		}
		return out;
	}

	// ------------------------------------------------------------------ every tick

	public void tick() {
		ticks++;
		Gate g = gate;
		if (g == null || names.isEmpty()) return;
		long now = clock.getAsLong();
		for (Map.Entry<UUID, Ask> e : asks.entrySet()) {
			UUID id = e.getKey();
			Ask ask = e.getValue();
			if (!host.online(id) || !g.held(id)) {
				asks.remove(id);
				continue;
			}
			if (ask.tellAt >= 0 && ticks >= ask.tellAt) {
				ask.tellAt = -1;
				Gate.Need need = g.need(id, now);
				Settings s = g.settings();
				if (need != null) {
					// In chat as well: it is there to read should the dialog be closed, or not be shown at all.
					host.say(id, need.register()
							? "Welcome to " + s.serverName + "! You are new here. Choose a password (" + s.minLength + " to " + s.maxLength + " characters): type /register <password> <password>"
							: "Welcome back to " + s.serverName + "! Type /login <password>", Tone.GOLD);
					if (!dialogs) bigWords(id, s, need);
				}
			}
			if (!dialogs) continue;
			// Due; or the game has only now loaded the world; or the dialog is gone from the player's
			// screen (they could click or type in chat). Not twice within two seconds: a click made
			// just before the dialog arrived is still on its way.
			boolean settled = ticks - ask.shownAt >= 40;
			if (!settled) ask.nudged = false;
			boolean due = ask.showAt >= 0 && (ticks >= ask.showAt || ask.loaded);
			boolean lost = settled && ask.shownAt != NEVER && (ask.nudged || (ask.loaded && !ask.sinceLoaded));
			if (due || lost) showDialog(g, id, ask);
		}
		if (ticks % 20 != 0) return;
		for (UUID id : g.late(now)) {
			if (!host.online(id)) {
				// Nobody of that name is here any more.
				g.leave(id);
				names.remove(id);
				continue;
			}
			host.log(names.getOrDefault(id, "A player") + " took too long to sign in");
			host.kick(id, "You took too long to sign in. Join again when you are ready.");
		}
		boolean remind = ticks % 100 == 0;
		for (UUID id : new ArrayList<>(names.keySet())) {
			if (!g.held(id) || !host.online(id)) continue;
			// The server does not move them; should the world have (water, a piston, a cart), back they go.
			host.back(id);
			if (!remind) continue;
			Gate.Need need = g.need(id, now);
			if (need == null) continue;
			// Said again every few seconds: a screen that got lost comes back, and the time left stays true.
			if (withScreen.contains(id)) sendNeed(g, id, need);
			else if (!dialogs) host.bar(id, whatToType(need) + "   (" + need.secondsLeft() + " s)");
		}
	}
}

package com.dynacrown.realmlogin.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The gate of the server: everybody who comes in stands before it until they have given their
 * password. Somebody new chooses one; somebody known gives theirs. This class knows nothing of
 * the game, so that it can be tried without it.
 *
 * <p>{@link #held} is asked from the network's threads for every packet, so it never waits.
 * {@link #submit} stirs a password, which is slow on purpose: call it away from the game's thread.
 */
public final class Gate {
	public enum Kind {
		/** A new player's password is kept; they are in. */
		REGISTERED,
		/** The password was right; they are in. */
		SIGNED_IN,
		/** Not in; {@code text} says why and they may try again. */
		ERROR,
		/** Not in, and sent away with {@code text}. */
		KICK,
		/** Nothing to say: the player is not at the gate. */
		NONE
	}

	public record Outcome(Kind kind, String text, int triesLeft) {
		public boolean in() {
			return kind == Kind.REGISTERED || kind == Kind.SIGNED_IN;
		}
	}

	/** What a player at the gate has to do. */
	public record Need(boolean register, int secondsLeft, int triesLeft) {
	}

	private static final class Waiting {
		String name = "";
		int triesLeft;
		long deadline = Long.MAX_VALUE;
		long lastTry = Long.MIN_VALUE / 2;
		boolean busy;
	}

	/** A wrong password costs a second: nobody can try a thousand a minute. */
	public static final long PAUSE_MS = 1000;
	private static final Set<String> TOO_EASY = Set.of("123456", "1234567", "12345678", "123456789", "111111", "000000", "password", "qwerty", "abc123", "minecraft", "iloveyou", "letmein");

	private final Accounts accounts;
	private final Settings settings;
	private final Map<UUID, Waiting> waiting = new ConcurrentHashMap<>();

	public Gate(Accounts accounts, Settings settings) {
		this.accounts = accounts;
		this.settings = settings;
	}

	public Settings settings() {
		return settings;
	}

	public Accounts accounts() {
		return accounts;
	}

	/** True while this player stands before the gate: nothing they do may count. */
	public boolean held(UUID id) {
		return id != null && waiting.containsKey(id);
	}

	public int waiting() {
		return waiting.size();
	}

	/** The moment a connection is made, before the player is in the world: held from the first packet on. */
	public void hold(UUID id) {
		waiting.computeIfAbsent(id, k -> {
			Waiting w = new Waiting();
			w.triesLeft = settings.tries;
			return w;
		});
	}

	/** The player is in the world: from now the time runs. Says what they have to do. */
	public Need enter(UUID id, String name, long now) {
		hold(id);
		Waiting w = waiting.get(id);
		if (w == null) return null;
		synchronized (w) {
			w.name = name == null ? "" : name;
			w.deadline = now + settings.seconds * 1000L;
		}
		return need(id, now);
	}

	/** What this player has to do now, or null when they are not at the gate. */
	public Need need(UUID id, long now) {
		Waiting w = waiting.get(id);
		if (w == null) return null;
		synchronized (w) {
			long left = w.deadline == Long.MAX_VALUE ? settings.seconds : Math.max(0, (w.deadline - now + 999) / 1000);
			return new Need(!accounts.has(id), (int) left, w.triesLeft);
		}
	}

	public void leave(UUID id) {
		waiting.remove(id);
	}

	/** The players whose time is up. They are still held; send them away and call {@link #leave}. */
	public List<UUID> late(long now) {
		List<UUID> late = new ArrayList<>();
		for (Map.Entry<UUID, Waiting> e : waiting.entrySet()) {
			Waiting w = e.getValue();
			synchronized (w) {
				if (!w.busy && now >= w.deadline) late.add(e.getKey());
			}
		}
		return late;
	}

	/** Why a password cannot be chosen, or null when it can. */
	public String refuse(String password, String name) {
		if (password == null || password.isEmpty()) return "Type a password.";
		if (password.length() < settings.minLength) return "Too short: at least " + settings.minLength + " characters.";
		if (password.length() > settings.maxLength) return "Too long: at most " + settings.maxLength + " characters.";
		for (int i = 0; i < password.length(); i++) {
			char c = password.charAt(i);
			if (c <= ' ' || c == 0x7F) return "No spaces in a password.";
		}
		if (name != null && !name.isEmpty() && password.equalsIgnoreCase(name)) return "Not your own name.";
		if (TOO_EASY.contains(password.toLowerCase(Locale.ROOT))) return "Too easy to guess. Choose another.";
		return null;
	}

	/**
	 * A player at the gate gives a password: to keep ({@code register}) or to be checked.
	 * Slow on purpose; never call it on the game's own thread.
	 */
	public Outcome submit(UUID id, boolean register, String password, long now) {
		Waiting w = waiting.get(id);
		if (w == null) return new Outcome(Kind.NONE, "", 0);
		String name;
		synchronized (w) {
			if (w.busy) return new Outcome(Kind.ERROR, "One moment...", w.triesLeft);
			if (now - w.lastTry < PAUSE_MS) return new Outcome(Kind.ERROR, "Not so fast. Try again in a second.", w.triesLeft);
			w.busy = true;
			w.lastTry = now;
			name = w.name;
		}
		try {
			boolean known = accounts.has(id);
			if (register) {
				if (known) return done(w, new Outcome(Kind.ERROR, "You have a password already. Sign in with it.", tries(w)));
				String why = refuse(password, name);
				if (why != null) return done(w, new Outcome(Kind.ERROR, why, tries(w)));
				byte[] salt = accounts.salt();
				byte[] key = Accounts.stir(password, salt, Accounts.ROUNDS);
				if (!accounts.put(id, name, salt, key, now, false)) return done(w, new Outcome(Kind.ERROR, "You have a password already. Sign in with it.", tries(w)));
				if (accounts.problem() != null) {
					// Not written down: it would be gone after a restart. Better to say so now.
					accounts.remove(id);
					return done(w, new Outcome(Kind.ERROR, "The server could not keep your password. Tell the owner.", tries(w)));
				}
				waiting.remove(id);
				return done(w, new Outcome(Kind.REGISTERED, "", 0));
			}
			if (!known) return done(w, new Outcome(Kind.ERROR, "You are new here. Choose a password first.", tries(w)));
			if (password != null && !password.isEmpty() && password.length() <= 256 && Accounts.matches(accounts.get(id), password)) {
				waiting.remove(id);
				return done(w, new Outcome(Kind.SIGNED_IN, "", 0));
			}
			int left;
			synchronized (w) {
				left = --w.triesLeft;
			}
			if (left <= 0) return done(w, new Outcome(Kind.KICK, "Too many wrong passwords.", 0));
			return done(w, new Outcome(Kind.ERROR, "Wrong password. " + left + (left == 1 ? " try left." : " tries left."), left));
		} catch (RuntimeException e) {
			return done(w, new Outcome(Kind.ERROR, "The server could not check that. Try again.", tries(w)));
		}
	}

	private static int tries(Waiting w) {
		synchronized (w) {
			return w.triesLeft;
		}
	}

	private static Outcome done(Waiting w, Outcome o) {
		synchronized (w) {
			w.busy = false;
		}
		return o;
	}

	/** A player who is in changes their password. Slow, like {@link #submit}. Null when done, else why not. */
	public String change(UUID id, String name, String old, String fresh, long now) {
		if (held(id)) return "Sign in first.";
		Accounts.Entry e = accounts.get(id);
		if (e == null) return "You have no password here yet.";
		if (old == null || !Accounts.matches(e, old)) return "The old password is wrong.";
		String why = refuse(fresh, name);
		if (why != null) return why;
		if (fresh.equals(old)) return "That is the password you have.";
		byte[] salt = accounts.salt();
		accounts.put(id, name, salt, Accounts.stir(fresh, salt, Accounts.ROUNDS), now, true);
		return accounts.problem() == null ? null : "The server could not keep the new password. Tell the owner.";
	}
}

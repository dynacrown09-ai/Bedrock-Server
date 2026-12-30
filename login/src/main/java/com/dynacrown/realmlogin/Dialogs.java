package com.dynacrown.realmlogin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The sign-in for a player whose game does not have this mod: the game's own dialog, which every
 * game from 1.21.6 on can show when a server asks it to. It has the server's name, a word of
 * welcome, the box (or two) for the password, and two buttons. What the player types comes back
 * to the server as the dialog's own answer, not as chat: it is in no chat history.
 *
 * <p>The dialog is handed to the game as the command {@code /dialog show} would hand it, written
 * out as text. That text has stayed the same from version to version, where the classes behind it
 * have not, so one jar serves them all.
 */
final class Dialogs {
	/** What the two buttons send back. */
	static final String SUBMIT = "submit", LEAVE = "leave";
	/** The names of the two boxes in what comes back. */
	static final String PASSWORD = "password", AGAIN = "again";

	/** 0: with the pickaxe beside the welcome; 1: words only, should a version not take the first. */
	private static int plainer;

	private Dialogs() {
	}

	/** A text as the game reads it inside a command: quoted, nothing in it that could end the quote. */
	static String quote(String s) {
		StringBuilder b = new StringBuilder("\"");
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '"' || c == '\\') b.append('\\').append(c);
			else if (c >= ' ') b.append(c);
			else b.append(' ');
		}
		return b.append('"').toString();
	}

	private static String text(String s, String colour) {
		return "{text:" + quote(s) + (colour == null ? "" : ",color:" + quote(colour)) + "}";
	}

	private static String line(String s, String colour) {
		return "{type:\"minecraft:plain_message\",contents:" + text(s, colour) + ",width:310}";
	}

	private static String box(String key, String label, int longest) {
		return "{type:\"minecraft:text\",key:" + quote(key) + ",label:" + text(label, null) + ",width:200,max_length:" + Math.max(1, longest) + "}";
	}

	private static String button(String label, String colour, String what, int width) {
		return "{label:" + text(label, colour) + ",width:" + width + ",action:{type:\"minecraft:dynamic/custom\",id:" + quote(RealmLogin.MOD_ID + ":" + what) + "}}";
	}

	/** The dialog, as the text the game reads. */
	static String dialog(String realm, String player, boolean register, int shortest, int longest, int secondsLeft, String error, boolean withItem) {
		// Short lines: the whole dialog is to fit a small window without a bar to scroll it.
		String welcome = register ? "Welcome, " + player + "! You are new here." : "Welcome back, " + player + "!";
		String ask = register
			? "Choose a password: " + shortest + " to " + longest + " characters, no spaces."
			: "Type your password to enter the realm.";
		StringBuilder body = new StringBuilder();
		if (withItem) {
			body.append("{type:\"minecraft:item\",item:{id:\"minecraft:diamond_pickaxe\",count:1},description:{contents:").append(text(welcome, "white"))
				.append(",width:200},show_decorations:false,show_tooltip:false}");
		} else {
			body.append(line(welcome, "white"));
		}
		body.append(',').append(line(ask, "white"));
		if (error != null && !error.isEmpty()) body.append(',').append(line(error, "red"));
		else body.append(',').append(line("You have " + time(secondsLeft) + ".   by Dynacrown\uD83D\uDC51", "yellow"));

		StringBuilder inputs = new StringBuilder(box(PASSWORD, "Password", longest));
		if (register) inputs.append(',').append(box(AGAIN, "The same again", longest));

		return "{type:\"minecraft:multi_action\""
			+ ",title:{text:" + quote(realm) + ",color:\"gold\",bold:true}"
			+ ",body:[" + body + "]"
			+ ",inputs:[" + inputs + "]"
			// A button closes the dialog. (The game's "waiting for the server" would be the other choice, but
			// the server cannot take that screen away again: only a new dialog replaces it.) The player is
			// held all the same; a wrong password brings the dialog back with the reason in red.
			+ ",can_close_with_escape:false,pause:false,after_action:\"close\",columns:2"
			+ ",actions:[" + button(register ? "Create my password" : "Enter the realm", "gold", SUBMIT, 130) + "," + button("Leave", null, LEAVE, 70) + "]}";
	}

	private static String time(int seconds) {
		if (seconds >= 120) return "about " + Math.round(seconds / 60f) + " minutes";
		return Math.max(1, seconds) + " seconds";
	}

	/**
	 * The start of a command about one player. A plain name is given as it is. A name with other
	 * signs in it (some servers let in players of other editions under such names) could not be
	 * written into a command safely, so the command is run "as" that player and names them "@s".
	 * (The player's number alone will not do: the game takes that for "any creature" and refuses.)
	 */
	private static String about(ServerPlayer player, String command, String rest) {
		String name = player.getGameProfile().name();
		if (plain(name)) return "dialog " + command + " " + name + rest;
		return "execute as " + player.getUUID() + " run dialog " + command + " @s" + rest;
	}

	private static boolean plain(String name) {
		return name != null && name.matches("[A-Za-z0-9_]{1,16}");
	}

	/**
	 * Shows the dialog to one player. False when this version of the game would not take it; the
	 * caller then tells the player what to type in chat instead.
	 */
	static boolean show(MinecraftServer server, ServerPlayer player, String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error) {
		while (plainer < 2) {
			String command = about(player, "show", " " + dialog(realm, name, register, shortest, longest, secondsLeft, error, plainer == 0));
			if (run(server, command, true)) return true;
			// Run "as" a player, a command does not always say how it went: no news is not bad news there.
			if (!plain(player.getGameProfile().name())) return true;
			// Once more, aloud: the reason goes to the server's log, where the owner can read it.
			RealmLogin.LOGGER.warn("This version of the game did not take the sign-in dialog ({}). What it said:", plainer == 0 ? "with the pickaxe" : "words only");
			run(server, command, false);
			plainer++;
		}
		return false;
	}

	/** Takes the dialog off the player's screen, if it is there. */
	static void clear(MinecraftServer server, ServerPlayer player) {
		run(server, about(player, "clear", ""), true);
	}

	private static boolean run(MinecraftServer server, String command, boolean quietly) {
		boolean[] done = {false};
		try {
			CommandSourceStack source = server.createCommandSourceStack();
			if (quietly) source = source.withSuppressedOutput();
			source = source.withCallback((success, result) -> {
				if (success) done[0] = true;
			});
			server.getCommands().performPrefixedCommand(source, command);
		} catch (RuntimeException e) {
			RealmLogin.LOGGER.warn("The command for the sign-in dialog failed", e);
		}
		return done[0];
	}
}

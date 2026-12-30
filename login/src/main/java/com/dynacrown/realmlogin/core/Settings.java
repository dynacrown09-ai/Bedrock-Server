package com.dynacrown.realmlogin.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** What the owner of the server may change: {@code config/dynarealm-login/settings.properties}. */
public final class Settings {
	/** The crown is two Java characters: U+1F451. */
	public static final String REALM = "Dyna\uD83D\uDC51Realm";

	public String serverName = REALM;
	/** The shortest and the longest password. */
	public int minLength = 6, maxLength = 32;
	/** Seconds a player has to sign in before they are sent away. */
	public int seconds = 120;
	/** Wrong passwords before a player is sent away. */
	public int tries = 5;
	/** Whether a world of one's own (single player, or opened to the network) asks as well. A server always does. */
	public boolean ownWorlds;

	public static Settings load(Path file) {
		Settings s = new Settings();
		Properties p = new Properties();
		if (Files.isRegularFile(file)) {
			try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				p.load(in);
			} catch (IOException | IllegalArgumentException e) {
				// The settings as they come.
			}
		}
		String name = p.getProperty("server-name", "").trim();
		if (!name.isEmpty() && name.length() <= 40) s.serverName = name;
		s.minLength = number(p, "shortest-password", s.minLength, 4, 32);
		s.maxLength = number(p, "longest-password", s.maxLength, Math.max(s.minLength, 8), 64);
		s.seconds = number(p, "seconds-to-sign-in", s.seconds, 20, 3600);
		s.tries = number(p, "wrong-passwords-allowed", s.tries, 1, 50);
		s.ownWorlds = "true".equalsIgnoreCase(p.getProperty("ask-in-own-worlds", "false").trim());
		if (!Files.isRegularFile(file)) s.save(file);
		return s;
	}

	private static int number(Properties p, String key, int otherwise, int min, int max) {
		try {
			return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key, "").trim())));
		} catch (NumberFormatException e) {
			return otherwise;
		}
	}

	private void save(Path file) {
		Properties p = new Properties();
		p.setProperty("server-name", serverName);
		p.setProperty("shortest-password", String.valueOf(minLength));
		p.setProperty("longest-password", String.valueOf(maxLength));
		p.setProperty("seconds-to-sign-in", String.valueOf(seconds));
		p.setProperty("wrong-passwords-allowed", String.valueOf(tries));
		p.setProperty("ask-in-own-worlds", String.valueOf(ownWorlds));
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				p.store(out, "Dyna Realm sign-in. Change a value and restart the server.");
			}
		} catch (IOException e) {
			// The server runs with the settings as they come.
		}
	}
}

package com.dynacrown.dynacore.core;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** What the owner of the server can set, in {@code dynacore/config.properties}. Written with its explanations when it is missing. */
public final class Settings {
	public static final String FILE = "config.properties";

	/** Whether players whose game lacks a mod are asked to download the mods' textures. */
	public boolean offer = true;
	/** Whether a player who says no is sent away. */
	public boolean required = false;
	/** The port the textures are handed out on; 0 hands out nothing. */
	public int port = 8127;
	/** The address players reach this server by, when it is not the one they typed to join; empty to use that one. */
	public String address = "";
	/** A full address of the pack somewhere else (the file is in dynacore/pack); empty when Dyna's Core hands it out itself. */
	public String url = "";
	/** How much one player may send on relayed channels in a second. */
	public int relayBytes = 400_000;
	/** Seconds between two looks into dyna_mod for a new jar; 0 looks only when the server starts. */
	public int scanSeconds = 5;

	private static final String TEXT = """
			# Dyna's Core, by Dynacrown
			# Change a line, save, and restart the server (or type "dynacore reload" in the console).

			# --- Textures for players who do not have a mod ---
			# Ask those players to download the mods' textures, so that the mods' things look right to them.
			textures.offer=%s
			# true: a player who says no cannot stay on the server.
			textures.required=%s
			# The port the textures are handed out on. It has to be open to the players, like the game's own port.
			# 0: hand out nothing.
			textures.port=%d
			# The address players reach this server by. Leave empty: the address each player typed to join is used.
			textures.address=%s
			# If that port cannot be opened on your host: put the file from dynacore/pack somewhere on the web
			# and write its full address here (https://...). Then the port above is not used.
			textures.url=%s

			# --- Passing packets between players (for mods that ask for a relay) ---
			# The most one player may send in a second, in bytes. More is dropped.
			relay.bytes-per-second=%d

			# --- The folder dyna_mod ---
			# Seconds between two looks for a newly added jar. 0: only when the server starts.
			mods.scan-seconds=%d
			""";

	public static Settings load(Path folder, java.util.function.Consumer<String> warn) {
		Settings s = new Settings();
		Path file = folder.resolve(FILE);
		if (Files.isRegularFile(file)) {
			Properties p = new Properties();
			try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				p.load(in);
			} catch (IOException | IllegalArgumentException e) {
				warn.accept(FILE + " could not be read (" + e.getMessage() + "): the usual settings are used");
			}
			s.offer = bool(p, "textures.offer", s.offer);
			s.required = bool(p, "textures.required", s.required);
			s.port = number(p, "textures.port", s.port, 0, 65535, warn);
			s.address = p.getProperty("textures.address", "").trim();
			s.url = p.getProperty("textures.url", "").trim();
			s.relayBytes = number(p, "relay.bytes-per-second", s.relayBytes, 1000, 50_000_000, warn);
			s.scanSeconds = number(p, "mods.scan-seconds", s.scanSeconds, 0, 3600, warn);
			if (!s.url.isEmpty() && !s.url.matches("https?://[^\\s\"<>]{3,400}")) {
				warn.accept("textures.url in " + FILE + " is not a web address: it is not used");
				s.url = "";
			}
			if (!s.address.isEmpty() && !s.address.matches("[A-Za-z0-9.\\-\\[\\]:]{1,255}")) {
				warn.accept("textures.address in " + FILE + " is not the name of a server: it is not used");
				s.address = "";
			}
		} else {
			try {
				Files.createDirectories(folder);
				Files.writeString(file, String.format(java.util.Locale.ROOT, TEXT, s.offer, s.required, s.port, s.address, s.url, s.relayBytes, s.scanSeconds), StandardCharsets.UTF_8);
			} catch (IOException e) {
				warn.accept(FILE + " could not be written: " + e.getMessage());
			}
		}
		return s;
	}

	private static boolean bool(Properties p, String key, boolean otherwise) {
		String v = p.getProperty(key);
		return v == null ? otherwise : v.trim().equalsIgnoreCase("true") || v.trim().equalsIgnoreCase("yes");
	}

	private static int number(Properties p, String key, int otherwise, int least, int most, java.util.function.Consumer<String> warn) {
		String v = p.getProperty(key);
		if (v == null) return otherwise;
		try {
			int n = Integer.parseInt(v.trim());
			if (n >= least && n <= most) return n;
		} catch (NumberFormatException e) {
			// Said below.
		}
		warn.accept(key + " in " + FILE + " must be a number from " + least + " to " + most + ": " + otherwise + " is used");
		return otherwise;
	}
}

package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.List;

/**
 * How the laptop's screen and the server talk: one line of text each way, its parts divided by
 * tabs. A part may hold anything (tabs and new lines are written as two signs each).
 */
public final class Wire {
	/** The longest text either side takes. */
	/** The longest name of a file, the longest file, the most files on one desk. */
	public static final int NAME = 24, BODY = 6000, FILES = 48;
	/** Mail: the longest subject and letter, and the most letters kept. */
	public static final int SUBJECT = 40, LETTER = 1500, MAILS = 60;
	/**
	 * The longest line a screen may send, and the longest the server sends. A line can be twice as
	 * long as what it carries (a new line travels as two signs); the longest one up saves a file,
	 * the longest one down is a letter with a file.
	 */
	public static final int MAX_CHARS = 2 * BODY + 200, MAX_DOWN = 2 * (BODY + LETTER) + 400;

	// From the server to the screen.
	public static final String OPEN = "open", FILE = "file", GONE = "gone", MAIL = "mail", UNMAIL = "unmail", APPS = "apps", LOOK = "look", SAY = "say";
	// From the screen to the server.
	/** The router: the networks in reach, the one this laptop is on, its game, its chat and its board. */
	public static final String NETS = "nets", LINK = "link", ARENA = "arena", GRID = "grid", CHAT = "chat", BOARD = "board", DOT = "dot", CLOUD = "cloud", PAGE = "page";
	public static final String NET = "net", JOIN = "join", LEAVE = "leave", RNAME = "rname", RPASS = "rpass", KICK = "kick", SEAT = "seat", STAND = "stand", GO = "go", TURN = "turn", BOT = "bot", GAME = "game", WIPE = "wipe", WEB = "web";
	/** The longest password of a router, line of chat and address; the side of a router's board in dots. */
	public static final int PASS = 32, SAY_CHARS = 120, URL = 80, BOARD_SIDE = 32;
	/**
	 * The things around a router and the newer apps. Both ways: the screen asks with the word, the
	 * server answers with the same word and what it knows.
	 */
	public static final String GEAR = "gear", SW = "sw", GNAME = "gname", PRINT = "print", USB = "usb", TUNE = "tune", STOCK = "stock", GLOW = "glow", SKY = "sky", BANK = "bank", NEWS = "news",
			LOCK = "lock", UNLOCK = "unlock", WID = "wid", PIN = "pin", PING = "ping";
	/** The files a USB drive holds, the notes pinned to a desktop, the rows a search of the chests shows. */
	public static final int USB_FILES = 8, PINS = 3, STOCK_ROWS = 14;
	public static final String SAVE = "save", DELETE = "delete", RENAME = "rename", INSTALL = "install", REMOVE = "remove", SEND = "send", READ = "read", SET = "set", CLOSE = "close", LID = "lid";

	private Wire() {
	}

	public static String join(String... parts) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			if (i > 0) b.append('\t');
			String p = parts[i] == null ? "" : parts[i];
			for (int k = 0; k < p.length(); k++) {
				char c = p.charAt(k);
				if (c == '\\') b.append("\\\\");
				else if (c == '\t') b.append("\\t");
				else if (c == '\n') b.append("\\n");
				else if (c == '\r') continue;
				else b.append(c);
			}
		}
		return b.toString();
	}

	public static String[] split(String text) {
		List<String> out = new ArrayList<>();
		StringBuilder b = new StringBuilder();
		String t = text == null ? "" : text;
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c == '\t') {
				out.add(b.toString());
				b.setLength(0);
			} else if (c == '\\' && i + 1 < t.length()) {
				char n = t.charAt(++i);
				b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
			} else {
				b.append(c);
			}
		}
		out.add(b.toString());
		return out.toArray(new String[0]);
	}

	/** The part at that place, or "" when the line is shorter. */
	public static String at(String[] parts, int i) {
		return i < parts.length ? parts[i] : "";
	}

	public static int number(String s, int otherwise) {
		try {
			return Integer.parseInt(s.trim());
		} catch (RuntimeException e) {
			return otherwise;
		}
	}
}

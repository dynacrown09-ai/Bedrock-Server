package com.dynacrown.realmlogin.core;

/**
 * What the server and the sign-in screen say to each other: short texts, their parts divided by
 * tabs. A password cannot hold a tab, so nothing needs wrapping.
 *
 * <p>Server to screen: {@code need}, register|login, server name, player name, seconds left,
 * tries left, shortest, longest; {@code error}, text, tries left; {@code ok}, register|login.
 * Screen to server: {@code register}, password; {@code login}, password; {@code quit}.
 */
public final class Wire {
	public static final String NEED = "need", ERROR = "error", OK = "ok";
	public static final String REGISTER = "register", LOGIN = "login", QUIT = "quit";
	/** Longer than any of these texts gets. */
	public static final int MAX_CHARS = 600;

	private Wire() {
	}

	public static String join(Object... parts) {
		StringBuilder b = new StringBuilder();
		for (Object p : parts) {
			if (b.length() > 0) b.append('\t');
			b.append(String.valueOf(p).replace('\t', ' ').replace('\n', ' '));
		}
		return b.toString();
	}

	public static String[] split(String text) {
		return text == null ? new String[] {""} : text.split("\t", -1);
	}

	public static int number(String[] parts, int at, int otherwise) {
		try {
			return Integer.parseInt(parts[at].trim());
		} catch (RuntimeException e) {
			return otherwise;
		}
	}
}

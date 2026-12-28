package com.dynacrown.pocketphone.core;

/** Names and limits shared by the client and the server side of the phone's network messages. */
public final class Protocol {
	public static final int VERSION = 1;

	// client -> server
	public static final String HELLO = "hello";
	public static final String SEND = "send";
	public static final String READ = "read";

	// server -> client
	public static final String SYNC = "sync";
	public static final String PLAYERS = "players";
	public static final String MSG = "msg";
	public static final String ERROR = "error";

	/** Longest text message, in characters. */
	public static final int MAX_TEXT = 240;
	/** Messages kept per conversation on the server. */
	public static final int HISTORY_KEPT = 200;
	/** Messages per conversation sent to a client when it joins. */
	public static final int HISTORY_SYNCED = 40;
	/** Largest packet the server accepts from a client, in characters. */
	public static final int MAX_C2S_CHARS = 2048;
	/** Largest packet the server sends, in characters. */
	public static final int MAX_S2C_CHARS = 600_000;

	/** Text messages that start with this prefix carry a shared location: {@code @loc:x,y,z,dim,name}. */
	public static final String LOCATION_PREFIX = "@loc:";

	private Protocol() {
	}
}

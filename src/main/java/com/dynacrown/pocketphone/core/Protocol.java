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
	/** Largest packet the server accepts from a client, in characters (a post with a photo fits). */
	public static final int MAX_C2S_CHARS = 16_000;
	/** Largest chat packet the server accepts, in characters. */
	public static final int MAX_CHAT_PACKET_CHARS = 2048;
	/** Largest packet the server sends, in characters. */
	public static final int MAX_S2C_CHARS = 600_000;

	/** Text messages that start with this prefix carry a shared location: {@code @loc:x,y,z,dim,name}. */
	public static final String LOCATION_PREFIX = "@loc:";

	// ---------------------------------------------------------------- DynaBook

	/** All DynaBook packet types start with this. */
	public static final String DB = "db.";
	// client -> server
	public static final String DB_SYNC = "db.sync";
	public static final String DB_POST = "db.post";
	public static final String DB_LIKE = "db.like";
	public static final String DB_COMMENT = "db.comment";
	public static final String DB_OPEN = "db.open";
	public static final String DB_DELETE = "db.del";
	public static final String DB_FRIEND = "db.friend";
	// server -> client
	public static final String DB_STATE = "db.state";
	public static final String DB_NEW = "db.new";
	public static final String DB_UPDATE = "db.upd";
	public static final String DB_COMMENTED = "db.cmt";
	public static final String DB_DETAIL = "db.detail";
	public static final String DB_GONE = "db.gone";
	public static final String DB_RELATIONS = "db.rel";
	public static final String DB_NOTE = "db.note";

	public static final int MAX_POST_TEXT = 280;
	public static final int MAX_COMMENT_TEXT = 160;
	public static final int MAX_COMMENTS = 50;
	/** Posts kept on the server; the oldest are dropped. */
	public static final int POSTS_KEPT = 200;
	/** Newest posts sent to a client when it opens DynaBook. */
	public static final int POSTS_SYNCED = 30;
	/** Photo attached to a post: pixel size and the longest allowed encoded form. */
	public static final int IMG_W = 54;
	public static final int IMG_H = 30;
	public static final int IMG_MAX_CHARS = 12_000;
	/** Shortest time between two posts by the same player, in milliseconds. */
	public static final long POST_COOLDOWN_MS = 5000;

	private Protocol() {
	}
}

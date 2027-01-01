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

	// ---------------------------------------------------------------- Dyna Cloud
	// The account a phone signs in to before the server does anything else for it.

	/** Every Dyna Cloud packet type starts with this. */
	public static final String CLOUD = "cloud.";
	// client -> server
	/** "Here I am", with the key the phone kept from its last sign-in, if it has one. */
	public static final String CLOUD_HELLO = "cloud.hello";
	/** Makes the account: {@code pass}. The name is the player's, from the connection. */
	public static final String CLOUD_NEW = "cloud.new";
	/** Signs in to the account: {@code pass}. */
	public static final String CLOUD_IN = "cloud.in";
	public static final String CLOUD_OUT = "cloud.out";
	/** The player's face: {@code d}, 8 by 8 pixels, three bytes each, base64. */
	public static final String CLOUD_FACE = "cloud.face";
	/** Asks for the faces of other players: {@code ids}. */
	public static final String CLOUD_FACES = "cloud.faces";
	// server -> client
	/** {@code account} (there is one), {@code in} (signed in), {@code name}, {@code wait} (ms before the next try). */
	public static final String CLOUD_STATE = "cloud.state";
	/** Signed in: {@code token}, the key for the next hello. */
	public static final String CLOUD_OK = "cloud.ok";
	/** Refused: {@code text}, {@code wait}. */
	public static final String CLOUD_ERR = "cloud.err";
	/** Faces: {@code faces}, a list of {@code id} and {@code d}; an empty {@code d} means the player has none. */
	public static final String CLOUD_GOT = "cloud.got";

	public static final int PASS_MIN = 6;
	public static final int PASS_MAX = 32;
	/** Wrong passwords in a row before the account makes everyone wait. */
	public static final int PASS_TRIES = 5;
	public static final int FACE_SIZE = 8;
	public static final int FACE_BYTES = FACE_SIZE * FACE_SIZE * 3;
	/** Faces asked for in one packet. */
	public static final int FACES_PER_ASK = 40;

	/** Longest text message, in characters. */
	public static final int MAX_TEXT = 240;
	/** Messages kept per conversation on the server. */
	public static final int HISTORY_KEPT = 200;
	/** Messages per conversation sent to a client when it joins. */
	public static final int HISTORY_SYNCED = 40;
	/** Largest packet the server accepts from a client, in characters (a post with a photo fits). */
	public static final int MAX_C2S_CHARS = 20_000;
	/** Largest chat packet the server accepts, in characters. */
	public static final int MAX_CHAT_PACKET_CHARS = 2048;
	/** Largest packet the server sends, in characters. */
	public static final int MAX_S2C_CHARS = 600_000;

	/** Text messages that start with this prefix carry a shared location: {@code @loc:x,y,z,dim,name}. */
	public static final String LOCATION_PREFIX = "@loc:";

	// ---------------------------------------------------------------- Dyna Drive
	// The files of the player's laptop (the Dyna Laptop mod), where that mod is on the server
	// and the player has signed in to Dyna Cloud on a laptop.

	/** All Dyna Drive packet types start with this. */
	public static final String DRIVE = "drive.";
	// client -> server
	/** Asks for the files. */
	public static final String DRIVE_LIST = "drive.list";
	/** Writes a file: {@code kind} ("note" or "picture"), {@code name}, {@code body}. */
	public static final String DRIVE_SAVE = "drive.save";
	/** Deletes the file {@code name}. */
	public static final String DRIVE_DEL = "drive.del";
	// server -> client
	/**
	 * The drive as it is: {@code state} ("none": no laptop mod here, "off": not signed in on a
	 * laptop, "on"), {@code files} (each {@code kind}, {@code name}, {@code body}), and
	 * {@code err} when the last thing asked could not be done.
	 */
	public static final String DRIVE_FILES = "drive.files";
	/** Longest note the phone writes to the drive; the laptop holds no longer one. */
	public static final int DRIVE_BODY = 6000;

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
	/**
	 * Since 0.5.0 a post's photo is a JPEG, four times as wide and as high, within the same limit.
	 * The server never looked into a photo, so it takes both kinds; a phone from before shows such
	 * a post without its photo.
	 */
	public static final int IMG_HD_W = 216;
	public static final int IMG_HD_H = 120;
	/** Shortest time between two posts by the same player, in milliseconds. */
	public static final long POST_COOLDOWN_MS = 5000;

	private Protocol() {
	}

	// ---------------------------------------------------------------- DynaBank and the Shop
	// Money is of two kinds. Dollars are emeralds paid in, coins are gold nuggets paid in; the one
	// is never turned into the other. Both can be taken out again as the items they were.

	/** Every DynaBank packet type starts with this. */
	// ---- the torch
	/**
	 * Client to server, {@code on}: the phone's torch was switched on or off. While it is on the
	 * server keeps an unseen light where the player's head is, and takes it away again afterwards.
	 */
	public static final String LAMP = "lamp.";
	public static final String LAMP_SET = "lamp.set";
	/** As bright as a lantern: it reaches well past the blocks next to the player. */
	public static final int LAMP_LEVEL = 15;

	public static final String BANK = "bank.";
	// client -> server
	public static final String BANK_SYNC = "bank.sync";
	/** Pays in from the inventory: {@code d} emeralds and {@code c} gold nuggets. */
	public static final String BANK_PUT = "bank.put";
	/** Takes out, as emeralds and gold nuggets: {@code d}, {@code c}. */
	public static final String BANK_TAKE = "bank.take";
	/** Sends money to another player's account: {@code to}, {@code d}, {@code c}. */
	public static final String BANK_PAY = "bank.pay";
	// server -> client
	/** {@code d}, {@code c}: the account; {@code pd}, {@code pc}: emeralds and nuggets carried; {@code log}: the newest lines first. */
	public static final String BANK_STATE = "bank.state";
	/** What came of a request, or news: {@code kind} ("ok", "err", "sold", "got"), {@code text}. */
	public static final String BANK_NOTE = "bank.note";

	/** Every Shop packet type starts with this. */
	public static final String SHOP = "shop.";
	// client -> server
	public static final String SHOP_SYNC = "shop.sync";
	/** Asks what the player carries that could be sold. */
	public static final String SHOP_POCKETS = "shop.inv";
	/** Puts things on sale: {@code slot} and {@code item} (what the phone saw there), {@code n} of them, for {@code d} and {@code c}. */
	public static final String SHOP_SELL = "shop.sell";
	public static final String SHOP_BUY = "shop.buy";
	/** The seller takes an offer back. */
	public static final String SHOP_DELETE = "shop.del";
	// server -> client
	public static final String SHOP_STATE = "shop.state";
	public static final String SHOP_NEW = "shop.new";
	public static final String SHOP_GONE = "shop.gone";
	/** The answer to {@link #SHOP_POCKETS}: {@code slots}. */
	public static final String SHOP_CARRIED = "shop.has";

	public static final String ITEM_DOLLAR = "minecraft:emerald";
	public static final String ITEM_COIN = "minecraft:gold_nugget";
	/** The most of one kind of money an account holds, and the most a thing can cost. */
	public static final long BANK_MAX = 1_000_000_000L;
	public static final long PRICE_MAX = 1_000_000L;
	/** Emeralds or nuggets moved in one go: 36 full slots. */
	public static final int BANK_MOVE_MAX = 36 * 64;
	/** Lines of history kept for an account. */
	public static final int BANK_LOG = 40;
	/** Offers one player may have in the shop, and all offers together. */
	public static final int SHOP_PER_PLAYER = 20;
	public static final int SHOP_KEPT = 400;
	/** Longest description of an item the shop takes in; a full shulker box of plain things fits. */
	public static final int SHOP_ITEM_CHARS = 60_000;

	// --- Bluetooth: packets between two phones that are close to each other. The server only passes
	// them on, and only while the two players are within reach.
	// ---- Calls, from the Phone app. The server only passes them on; nothing of a call is kept.
	public static final String CALL = "call.";
	/** C2S: {to, video}. Rings the other player. */
	public static final String CALL_START = "call.start";
	/** C2S: the player who is being rung picks up, or does not. */
	public static final String CALL_ACCEPT = "call.ok";
	public static final String CALL_DECLINE = "call.no";
	/** C2S: hang up, or stop ringing. S2C: {why}: the call is over. */
	public static final String CALL_END = "call.end";
	/** Both ways: {d, k, n, b, c}: one strip of one picture of a video call. See {@code Calls} for how it is packed. */
	public static final String CALL_FRAME = "call.f";
	/** C2S: {cam, mute}; passed on to the other side as {@link #CALL_PEER}. */
	public static final String CALL_SET = "call.set";
	public static final String CALL_PEER = "call.peer";
	/**
	 * Both ways: {d, n}: 40 ms of what one side says, passed on to the other while the call is on
	 * and the speaker is not muted. {@code d} is base64 of 3 + {@link #VOICE_FRAME} / 2 bytes:
	 * where the decoding starts (value, 2 bytes; step, 1 byte), then four bits a sample (IMA ADPCM).
	 */
	public static final String CALL_VOICE = "call.v";
	/** Samples a second of the sound of a call; one channel. */
	public static final int VOICE_RATE = 16_000;
	/** Samples in one packet of sound: 40 ms. */
	public static final int VOICE_FRAME = 640;
	/** Longest {@code d} of {@link #CALL_VOICE}. */
	public static final int VOICE_CHARS = 432;
	/** Packets of sound a second that are passed on; a phone sends 25, a few more after a hiccup. */
	public static final int VOICE_PACKETS = 40;
	/** S2C: {from, name, video}: somebody is calling. */
	public static final String CALL_RING = "call.ring";
	/** S2C: {to, name, video}: it is ringing at the other side. */
	public static final String CALL_OUT = "call.out";
	/** S2C: {peer, name, video}: both are in the call now. */
	public static final String CALL_ON = "call.on";
	/**
	 * A video call's pictures: upright like the phone, and twice as wide and twice as high as its
	 * screen counts, so four times the pixels of the pictures before 0.5.0. A picture is a JPEG and
	 * travels in base64, cut into at most {@link #CALL_BANDS} packets.
	 */
	public static final int CALL_W = 252;
	public static final int CALL_H = 448;
	public static final int CALL_BANDS = 4;
	public static final int CALL_FPS = 20;
	/** Longest part of a picture in one packet, in characters; it has to fit in {@link #MAX_C2S_CHARS} with the rest. */
	public static final int CALL_FRAME_CHARS = 19_200;
	/** Most characters of pictures a phone sends in a second; beyond it, it films less often. */
	public static final int CALL_BUDGET_CHARS = 400_000;
	/** How long a call rings before it counts as not answered. */
	public static final long CALL_RING_MS = 30_000;

	// ---- DynaStream: one player films and talks, and whoever opens the stream watches. The server
	// passes pictures and sound on to the viewers; nothing of a stream is kept.
	public static final String LIVE = "live.";
	// client -> server
	/** Asks who is live. */
	public static final String LIVE_SYNC = "live.sync";
	/** Goes live: {@code title}. */
	public static final String LIVE_START = "live.start";
	public static final String LIVE_STOP = "live.stop";
	/** Starts watching the stream of player {@code id}. */
	public static final String LIVE_WATCH = "live.watch";
	public static final String LIVE_LEAVE = "live.leave";
	/** A line under the stream one is in, as its maker or as a viewer: {@code text}. */
	public static final String LIVE_SAY = "live.say";
	// both ways
	/** One strip of one picture, packed as the pictures of a video call are; from the maker, passed on to the viewers. */
	public static final String LIVE_FRAME = "live.f";
	/** 40 ms of the maker's voice, packed as the sound of a call is. */
	public static final String LIVE_VOICE = "live.v";
	/** A heart from a viewer; everybody in the stream is told how many there are: {@code n}. */
	public static final String LIVE_HEART = "live.heart";
	// server -> client
	/** {@code lives}: everybody who is live, each with {@code id}, {@code name}, {@code title}, {@code ago} (ms) and {@code viewers}. */
	public static final String LIVE_STATE = "live.state";
	/** To the maker: the stream is on. */
	public static final String LIVE_ON = "live.on";
	/** To everybody else: {@code id}, {@code name}, {@code title} has gone live. */
	public static final String LIVE_NEW = "live.new";
	/** A stream is over: {@code id}, {@code why}. */
	public static final String LIVE_END = "live.end";
	/** To a viewer: you are in: {@code id}, {@code name}, {@code title}, {@code viewers}, {@code hearts}. */
	public static final String LIVE_IN = "live.in";
	/** To the maker: somebody new is watching, so the next picture has to go whole. */
	public static final String LIVE_KEY = "live.key";
	/** How many watch stream {@code id}: {@code viewers}. */
	public static final String LIVE_COUNT = "live.count";
	/** A line written in the stream: {@code from}, {@code name}, {@code text}. */
	public static final String LIVE_SAID = "live.said";
	/** Refused: {@code text}. */
	public static final String LIVE_ERR = "live.err";
	public static final int LIVE_TITLE = 40;
	public static final int LIVE_TEXT = 80;
	/** Streams at the same time on one server, and viewers of one stream. */
	public static final int LIVE_MAX = 6;
	public static final int LIVE_VIEWERS = 24;
	/** Pictures a second: every second tick of the game. Half of what a call films, since they go to many. */
	public static final int LIVE_FPS = 10;
	/** Most characters of pictures a stream sends in a second. */
	public static final int LIVE_BUDGET_CHARS = 220_000;

	// ---- DynaLock: a door, a chest or the like that opens only from its owner's phone.
	public static final String LOCK = "lock.";
	// client -> server
	/** {@code on}: this phone has the app (or has it no more). Answered with {@link #LOCK_STATE}. */
	public static final String LOCK_SYNC = "lock.sync";
	/** Opens lock {@code id} for {@code secs} seconds, for everybody ({@code who} empty) or for one player. */
	public static final String LOCK_OPEN = "lock.open";
	/** Locks {@code id} again at once. */
	public static final String LOCK_SHUT = "lock.shut";
	/** Takes the lock {@code id} off. */
	public static final String LOCK_DELETE = "lock.del";
	/** Gives lock {@code id} a {@code name} of the owner's own. */
	public static final String LOCK_RENAME = "lock.name";
	// server -> client
	/** {@code locks}: all locks of this player. */
	public static final String LOCK_STATE = "lock.state";
	/** {@code lock}: just put on, by crouching and right clicking with the phone. */
	public static final String LOCK_NEW = "lock.new";
	/** {@code lock}: something about it changed. */
	public static final String LOCK_UPDATE = "lock.upd";
	/** {@code id}: the owner crouched and right clicked their own lock: show it. */
	public static final String LOCK_SHOW = "lock.show";
	/** {@code id}, {@code why} ("removed", or "lost": the block is not there any more), {@code name}. */
	public static final String LOCK_GONE = "lock.gone";
	/** {@code kind} ("ok", "err", "knock"), {@code text}, {@code id}. */
	public static final String LOCK_NOTE = "lock.note";
	/** Locks one player may have. */
	public static final int LOCK_PER_PLAYER = 40;
	public static final int LOCK_NAME_MAX = 24;
	/** The longest a lock stays open: an hour. */
	public static final int LOCK_MAX_SECS = 3600;

	public static final String BT = "bt.";
	/** "May I connect?", and the two answers. */
	public static final String BT_PAIR = "bt.pair";
	public static final String BT_OK = "bt.ok";
	public static final String BT_NO = "bt.no";
	/** A file is announced, sent in parts, and confirmed (or refused) by the receiver. */
	public static final String BT_FILE = "bt.file";
	public static final String BT_PART = "bt.part";
	public static final String BT_DONE = "bt.done";
	/** A move, an invitation or a goodbye in a game for two. */
	public static final String BT_GAME = "bt.game";
	/** From the server: the other phone is not in reach (any more). */
	public static final String BT_GONE = "bt.gone";
	/** How far Bluetooth carries, in blocks. */
	public static final int BT_REACH = 10;
	/** Base64 characters in one part: 6000 bytes. */
	public static final int BT_PART_CHARS = 8000;
	/** Largest file that can be sent: the largest video the camera films, with its sound ({@link #TOK_MAX_BYTES}). */
	public static final int BT_MAX_BYTES = 23_000_000;
	/** Packets one player may send in a second; a transfer sends 40. */
	public static final int BT_PACKETS_PER_SECOND = 80;

	// --- DynaTok: short videos that every player on the server can watch, like and comment on.
	public static final String TOK = "tok.";
	// client -> server
	public static final String TOK_SYNC = "tok.sync";
	/** A video is announced ({@code size}, {@code parts}, {@code text}) and then sent in chunks. */
	public static final String TOK_UP = "tok.up";
	public static final String TOK_CHUNK = "tok.chunk";
	public static final String TOK_LIKE = "tok.like";
	public static final String TOK_COMMENT = "tok.comment";
	/** Asks for one video's facts and comments; this is what opening a link does. */
	public static final String TOK_OPEN = "tok.open";
	/** Asks for one part of a video's pictures. */
	public static final String TOK_GET = "tok.get";
	public static final String TOK_DELETE = "tok.del";
	/** "I watched this one." Counted once for each player. */
	public static final String TOK_VIEW = "tok.view";
	// server -> client
	public static final String TOK_STATE = "tok.state";
	public static final String TOK_NEW = "tok.new";
	public static final String TOK_UPDATE = "tok.upd";
	public static final String TOK_COMMENTED = "tok.cmt";
	public static final String TOK_DETAIL = "tok.detail";
	public static final String TOK_PART = "tok.part";
	public static final String TOK_GONE = "tok.gone";
	/** The end of an upload: {@code ok} and the new {@code id}, or {@code text} saying what went wrong. */
	public static final String TOK_DONE = "tok.done";
	public static final String TOK_NOTE = "tok.note";
	public static final String TOK_ERROR = "tok.err";

	/** What a link to a video looks like in a message: this, followed by the video's number. */
	public static final String TOK_LINK = "dynatok://v/";
	/** A video file: these four letters, then picture size, pictures a second and their number. */
	public static final String CLIP_MAGIC = "PPV1";
	/** The size of a video's pictures. Videos filmed before it was raised are half as wide and high. */
	public static final int CLIP_W = 216;
	public static final int CLIP_H = 120;
	/**
	 * What the camera films since videos fill the phone's screen: upright, one pixel of the video
	 * for one of the display. The lying shape above is what it filmed before; such videos still play.
	 */
	public static final int CLIP_TALL_W = 126;
	public static final int CLIP_TALL_H = 224;
	/**
	 * What the camera films since 0.5.0: twice as wide and twice as high again, each picture a JPEG.
	 * Such a file begins with {@link #CLIP_MAGIC_HD}; after the same head as before, every picture
	 * follows as its length (4 bytes) and its bytes. A picture may be one to four times the size
	 * the screen counts, in the screen's shape.
	 */
	public static final String CLIP_MAGIC_HD = "PPV2";
	public static final int CLIP_HD_W = 252;
	public static final int CLIP_HD_H = 448;
	/** The largest picture of such a video, in bytes: twenty seconds of them still fit in {@link #TOK_MAX_BYTES}. */
	public static final int CLIP_FRAME_BYTES = 56_000;
	/** Pictures a second: one for every tick of the game. Older videos have half as many and still play. */
	public static final int CLIP_FPS = 20;
	public static final int CLIP_FPS_OLD = 10;
	/** Twenty seconds. */
	public static final int CLIP_MAX_FRAMES = 400;
	/** A minute: what an admin of the server (an operator, or the owner of a single player world) may film. */
	public static final int CLIP_ADMIN_FRAMES = 1200;
	/** What all pictures of one video take together at most, however long it is: a minute is filmed rougher than twenty seconds. */
	public static final int CLIP_PICTURE_BYTES = CLIP_MAX_FRAMES * CLIP_FRAME_BYTES;
	/**
	 * A video with sound has, after its last picture, {@link #CLIP_SOUND_MAGIC}, the number of
	 * packets (4 bytes), and the packets: each {@link #CLIP_SOUND_PACKET} bytes for
	 * {@link #VOICE_FRAME} samples, squeezed as the sound of a call is. A video without sound
	 * ends with its last picture, as all did before 0.8.0.
	 */
	public static final String CLIP_SOUND_MAGIC = "PPS1";
	public static final int CLIP_SOUND_PACKET = 3 + 640 / 2;
	/** Server to one phone: whether its player is an admin, {@code {on}}. Told when the phone says hello and when it changes. */
	public static final String ADMIN = "admin";
	/** No video is larger than this, with its sound: {@link #CLIP_PICTURE_BYTES}, a minute of sound, and the lengths between. */
	public static final int TOK_MAX_BYTES = 23_000_000;
	/** All videos on the server together; beyond it the oldest are dropped, as beyond {@link #TOK_KEPT}. */
	public static final long TOK_TOTAL_BYTES = 160_000_000L;
	/** Bytes in one chunk of an upload (18 400 characters; a multiple of 3, so that base64 fills it exactly), and in one part of a download (200 000). */
	public static final int TOK_CHUNK_BYTES = 13_800;
	public static final int TOK_PART_BYTES = 150_000;
	public static final int TOK_MAX_TEXT = 80;
	/** Videos kept on the server; the oldest are dropped. And how many one player may have up. */
	public static final int TOK_KEPT = 60;
	public static final int TOK_PER_PLAYER = 10;
	/** Newest videos sent to a client when it opens the app. */
	public static final int TOK_SYNCED = 30;
	/** Shortest time between two videos by the same player, in milliseconds. */
	public static final long TOK_COOLDOWN_MS = 10_000;
}

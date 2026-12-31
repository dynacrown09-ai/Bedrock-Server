package com.dynacrown.pocketphone.phone;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.dynacrown.pocketphone.core.ClipBook;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * The phone's side of DynaTok: the list of videos, their pictures as they are fetched, and the
 * video that is being put up.
 *
 * <p>What comes from the server is treated as what it is: something a stranger filmed. Pictures are
 * fetched part by part, never more than a video can hold, and are only shown or saved after they
 * read as a video of the phone's camera.
 */
public final class Tok {
	public record Comment(String author, String text, long time) {
	}

	public static final class Video {
		public long id;
		public String author;
		/** The author's name as the server knows it; the phone prefers the name it knows itself. */
		public String name = "";
		public String text = "";
		public long time;
		public int likes;
		public boolean liked;
		public int commentCount;
		public int views;
		public int frames;
		/** Pictures a second; videos from before the camera got faster have 10. */
		public int fps = Protocol.CLIP_FPS_OLD;
		public int size;
		/** Comments, once the video's details have arrived. */
		public List<Comment> comments;
		/** Wrapped caption, cached by the screen that draws it. */
		public List<String> lines;
		/** The width {@link #lines} were broken for. */
		public int linesFor;
		/** True when the pictures could not be fetched or are no video. {@link Tok#retry} clears it. */
		public boolean failed;
		/** The name under which the video was saved to this phone, once it was. */
		public String savedAs;

		private byte[] data;
		private Clip clip;
		private ByteArrayOutputStream buf;
		private int next;
		private int parts = -1;
		private long askedAt = Long.MIN_VALUE / 2;
		private int tries;
		private boolean detailAsked;
		private boolean viewed;

		/** True once all pictures are here. */
		public boolean loaded() {
			return data != null;
		}

		/** How much of the pictures has arrived, 0 to 1. */
		public float progress() {
			return data != null ? 1 : parts <= 0 ? 0 : (float) next / parts;
		}

		public int millis() {
			return frames * 1000 / fps;
		}
	}

	/** Something to tell the player: "like" or "comment" (from a player), "posted", "failed" or "error" (with a text). */
	public record Note(String kind, String from, long id) {
	}

	public enum Up { NONE, SENDING, DONE, FAILED }

	/** Videos whose pictures are kept in memory; the one watched longest ago makes room. */
	private static final int KEPT_LOADED = 6;
	private static final int KEPT_DECODED = 3;
	private static final int ASK_AGAIN_TICKS = 100;
	private static final int MAX_PARTS = (Protocol.TOK_MAX_BYTES + Protocol.TOK_PART_BYTES - 1) / Protocol.TOK_PART_BYTES;

	private final Host host;
	private final List<Video> videos = new ArrayList<>();
	private final List<Video> loaded = new ArrayList<>();
	private final Set<Long> gone = new HashSet<>();
	private final Set<Long> opened = new HashSet<>();
	private boolean synced;
	private long tick;

	private Up up = Up.NONE;
	private byte[] upData;
	private int upNext;
	private int upParts;
	private long upQuietSince;
	private String upNote = "";
	private long upId;

	/** Whether the server has said our player is an admin; Phone keeps this up to date. */
	boolean admin;

	Tok(Host host) {
		this.host = host;
	}

	public void reset() {
		videos.clear();
		loaded.clear();
		gone.clear();
		opened.clear();
		synced = false;
		up = Up.NONE;
		upData = null;
	}

	public boolean synced() {
		return synced;
	}

	/** Newest first. */
	public List<Video> videos() {
		return videos;
	}

	public Video find(long id) {
		for (Video v : videos) {
			if (v.id == id) return v;
		}
		return null;
	}

	/** True when the server said that this video does not exist (any more). */
	public boolean gone(long id) {
		return gone.contains(id);
	}

	// ---------------------------------------------------------------- links

	public static String link(long id) {
		return Protocol.TOK_LINK + id;
	}

	/** The number of the video a text links to, or -1 when there is no link in it. */
	public static long linkIn(String text) {
		if (text == null) return -1;
		int at = text.indexOf(Protocol.TOK_LINK);
		if (at < 0) return -1;
		int from = at + Protocol.TOK_LINK.length(), to = from;
		while (to < text.length() && to - from < 12 && text.charAt(to) >= '0' && text.charAt(to) <= '9') to++;
		if (to == from) return -1;
		long id = Long.parseLong(text.substring(from, to));
		return id > 0 ? id : -1;
	}

	// ---------------------------------------------------------------- outgoing

	public void sync() {
		host.send(Json.write(Json.map("t", Protocol.TOK_SYNC)));
	}

	public void like(long id) {
		host.send(Json.write(Json.map("t", Protocol.TOK_LIKE, "id", id)));
	}

	public void comment(long id, String text) {
		host.send(Json.write(Json.map("t", Protocol.TOK_COMMENT, "id", id, "text", text)));
	}

	public void delete(long id) {
		host.send(Json.write(Json.map("t", Protocol.TOK_DELETE, "id", id)));
	}

	/** Asks for a video that is not in the list, as when a link to it was tapped. Once per video. */
	public void open(long id) {
		if (id <= 0 || gone.contains(id) || !opened.add(id)) return;
		host.send(Json.write(Json.map("t", Protocol.TOK_OPEN, "id", id)));
	}

	/** Tells the server that this video is being watched; it counts each player once. */
	public void watched(Video v) {
		if (v.viewed) return;
		v.viewed = true;
		host.send(Json.write(Json.map("t", Protocol.TOK_VIEW, "id", v.id)));
	}

	/** Asks for a video's comments, once. */
	public void wantComments(Video v) {
		if (v.comments != null || v.detailAsked) return;
		v.detailAsked = true;
		host.send(Json.write(Json.map("t", Protocol.TOK_OPEN, "id", v.id)));
	}

	/**
	 * Fetches the video's pictures, one part after the other. Call it for as long as the video is
	 * wanted; it asks again when an answer does not come, and gives up after three tries.
	 */
	public void want(Video v) {
		if (v.data != null || v.failed) return;
		if (tick - v.askedAt < ASK_AGAIN_TICKS) return;
		if (v.tries >= 3) {
			v.failed = true;
			v.buf = null;
			return;
		}
		v.tries++;
		v.askedAt = tick;
		host.send(Json.write(Json.map("t", Protocol.TOK_GET, "id", v.id, "i", v.next)));
	}

	public void retry(Video v) {
		v.failed = false;
		v.tries = 0;
		v.next = 0;
		v.parts = -1;
		v.buf = null;
		v.askedAt = Long.MIN_VALUE / 2;
	}

	/** The pictures of a video that is {@link Video#loaded()}, or null. */
	public Clip clip(Video v) {
		if (v.data == null) return null;
		loaded.remove(v);
		loaded.add(v);
		if (v.clip == null) {
			v.clip = Clip.read(v.data);
			if (v.clip == null) {
				drop(v);
				v.failed = true;
				return null;
			}
		}
		int decoded = 0;
		for (int i = loaded.size() - 1; i >= 0; i--) {
			Video o = loaded.get(i);
			if (o.clip != null && ++decoded > KEPT_DECODED) o.clip = null;
		}
		while (loaded.size() > KEPT_LOADED) drop(loaded.get(0));
		return v.clip;
	}

	private void drop(Video v) {
		loaded.remove(v);
		v.data = null;
		v.clip = null;
		v.buf = null;
		v.next = 0;
		v.parts = -1;
		v.tries = 0;
		v.askedAt = Long.MIN_VALUE / 2;
	}

	/** Puts a copy of a loaded video among this phone's own videos. The problem, or null when it worked. */
	public String save(Video v) {
		if (v.savedAs != null) return "Already saved";
		if (v.data == null) return "Wait until it has loaded";
		String name = Clip.keep(Clip.dir(host), host.nowMillis(), v.data);
		if (name == null) return "Could not save the video";
		v.savedAs = name;
		return null;
	}

	// ---------------------------------------------------------------- putting a video up

	public Up uploading() {
		return up;
	}

	/** 0 to 1 while a video is being sent. */
	public float uploadProgress() {
		return upParts <= 0 ? 0 : (float) upNext / upParts;
	}

	/** Why the last upload failed. */
	public String uploadNote() {
		return upNote;
	}

	/** The number of the video that was just put up; asking forgets it. 0 when there is none. */
	public long takePosted() {
		if (up != Up.DONE) return 0;
		up = Up.NONE;
		return upId;
	}

	/** Starts sending one of this phone's videos. Returns what is wrong, or null when it started. */
	public String upload(String name, String text) {
		if (!host.serverHasMod()) return "No signal";
		if (up == Up.SENDING) return "Wait for the other video";
		Path dir = Clip.dir(host);
		// Only a file that the phone itself lists as a video: never a path made up elsewhere.
		if (name == null || !Clip.list(dir).contains(name)) return "That video cannot be read";
		byte[] data;
		try {
			if (Files.size(dir.resolve(name)) > Protocol.TOK_MAX_BYTES) return "That video is too big";
			data = Files.readAllBytes(dir.resolve(name));
		} catch (IOException e) {
			return "That video cannot be read";
		}
		int frames = ClipBook.frames(data);
		if (frames < 0) return "That video cannot be read";
		// The server would send it back after all of it had gone up: say it here, before a single piece is sent.
		if (!admin && frames * Protocol.CLIP_FPS / Math.max(1, ClipBook.fps(data)) > Protocol.CLIP_MAX_FRAMES)
			return "Only admins can post more than 20 seconds";
		upData = data;
		upNext = 0;
		upParts = (data.length + Protocol.TOK_CHUNK_BYTES - 1) / Protocol.TOK_CHUNK_BYTES;
		upQuietSince = tick;
		upNote = "";
		up = Up.SENDING;
		host.send(Json.write(Json.map("t", Protocol.TOK_UP, "size", data.length, "parts", upParts, "text", text == null ? "" : text)));
		return null;
	}

	/** Once a game tick: sends the next piece of the video that is being put up. */
	void tick() {
		tick++;
		if (up != Up.SENDING) return;
		if (upNext < upParts) {
			int from = upNext * Protocol.TOK_CHUNK_BYTES, to = Math.min(upData.length, from + Protocol.TOK_CHUNK_BYTES);
			host.send(Json.write(Json.map("t", Protocol.TOK_CHUNK, "i", upNext,
					"d", Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(upData, from, to)))));
			upNext++;
			upQuietSince = tick;
		} else if (tick - upQuietSince > 200) {
			up = Up.FAILED;
			upNote = "The server did not answer";
			upData = null;
		}
	}

	// ---------------------------------------------------------------- incoming

	/** Applies a server packet. Returns a note when the packet is something to tell the player about. */
	public Note apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.TOK_STATE -> {
				List<Video> fresh = new ArrayList<>();
				for (Object o : Json.list(p.get("videos"))) {
					Map<String, Object> m = Json.obj(o);
					Video v = find(Json.num(m.get("id"), 0));
					if (v == null) v = new Video();
					if (readMeta(v, m) && fresh.size() < Protocol.TOK_KEPT) fresh.add(v);
				}
				// Videos opened from a link that are older than what the server lists stay in the list.
				for (Video v : videos) {
					if (opened.contains(v.id) && !fresh.contains(v) && fresh.size() < Protocol.TOK_KEPT) fresh.add(v);
				}
				fresh.sort((a, b) -> Long.compare(b.id, a.id));
				videos.clear();
				videos.addAll(fresh);
				loaded.retainAll(videos);
				synced = true;
			}
			case Protocol.TOK_NEW -> {
				long id = Json.num(p.get("id"), 0);
				Video v = new Video();
				if (find(id) == null && readMeta(v, p)) insert(v);
			}
			case Protocol.TOK_DETAIL -> {
				long id = Json.num(p.get("id"), 0);
				Video v = find(id);
				boolean known = v != null;
				if (!known) v = new Video();
				if (!readMeta(v, p)) return null;
				if (!known) insert(v);
				List<Comment> cs = new ArrayList<>();
				for (Object o : Json.list(p.get("comments"))) {
					Map<String, Object> m = Json.obj(o);
					if (cs.size() < Protocol.MAX_COMMENTS) cs.add(new Comment(Json.str(m.get("a"), ""), plain(Json.str(m.get("x"), ""), Protocol.MAX_COMMENT_TEXT), Json.num(m.get("ts"), 0)));
				}
				v.comments = cs;
				v.commentCount = cs.size();
			}
			case Protocol.TOK_UPDATE -> {
				Video v = find(Json.num(p.get("id"), 0));
				if (v != null) {
					v.likes = count(p.get("likes"), v.likes);
					v.commentCount = count(p.get("nc"), v.commentCount);
					v.views = count(p.get("views"), v.views);
					if (host.playerId().equals(Json.str(p.get("by"), ""))) v.liked = Json.bool(p.get("on"), v.liked);
				}
			}
			case Protocol.TOK_COMMENTED -> {
				Video v = find(Json.num(p.get("id"), 0));
				if (v != null) {
					v.commentCount = count(p.get("nc"), v.commentCount + 1);
					if (v.comments != null && v.comments.size() < Protocol.MAX_COMMENTS) {
						v.comments.add(new Comment(Json.str(p.get("a"), ""), plain(Json.str(p.get("x"), ""), Protocol.MAX_COMMENT_TEXT), Json.num(p.get("ts"), 0)));
					}
				}
			}
			case Protocol.TOK_PART -> part(p);
			case Protocol.TOK_GONE -> {
				long id = Json.num(p.get("id"), 0);
				gone.add(id);
				Video v = find(id);
				if (v != null) {
					videos.remove(v);
					loaded.remove(v);
				}
			}
			case Protocol.TOK_DONE -> {
				if (up != Up.SENDING) return null;
				upData = null;
				if (Json.bool(p.get("ok"), false)) {
					up = Up.DONE;
					upId = Json.num(p.get("id"), 0);
					return new Note("posted", "", upId);
				}
				up = Up.FAILED;
				upNote = plain(Json.str(p.get("text"), "The video could not be posted"), 60);
				return new Note("failed", upNote, 0);
			}
			case Protocol.TOK_NOTE -> {
				return new Note(Json.str(p.get("kind"), ""), Json.str(p.get("from"), ""), Json.num(p.get("id"), 0));
			}
			case Protocol.TOK_ERROR -> {
				return new Note("error", plain(Json.str(p.get("text"), "Something went wrong"), 60), 0);
			}
			default -> {
				// newer servers may send types this version does not know
			}
		}
		return null;
	}

	/** Keeps the list newest first. */
	private void insert(Video v) {
		int at = 0;
		while (at < videos.size() && videos.get(at).id > v.id) at++;
		videos.add(at, v);
		gone.remove(v.id);
		while (videos.size() > Protocol.TOK_KEPT) {
			Video last = videos.remove(videos.size() - 1);
			loaded.remove(last);
		}
	}

	private static int count(Object o, int def) {
		return (int) Math.max(0, Math.min(1_000_000, Json.num(o, def)));
	}

	/** Text from outside, cut to a length and without anything that is not a plain character. */
	private static String plain(String s, int max) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length() && b.length() < max; i++) {
			char c = s.charAt(i);
			if (c >= 32 && c != 127 && c != 0xA7) b.append(c);
		}
		return b.toString().trim();
	}

	private static boolean readMeta(Video v, Map<String, Object> m) {
		long id = Json.num(m.get("id"), 0);
		String author = Json.str(m.get("a"), "");
		int frames = (int) Json.num(m.get("frames"), 0), size = (int) Json.num(m.get("size"), 0);
		if (id <= 0 || author.isEmpty() || frames < 1 || frames > Protocol.CLIP_ADMIN_FRAMES || size < 1 || size > Protocol.TOK_MAX_BYTES) return false;
		v.id = id;
		v.author = author;
		v.name = plain(Json.str(m.get("name"), ""), 24);
		String text = plain(Json.str(m.get("x"), ""), Protocol.TOK_MAX_TEXT);
		if (!text.equals(v.text)) v.lines = null;
		v.text = text;
		v.time = Json.num(m.get("ts"), 0);
		v.likes = count(m.get("likes"), 0);
		v.liked = Json.bool(m.get("liked"), false);
		v.commentCount = count(m.get("nc"), 0);
		v.views = count(m.get("views"), 0);
		v.frames = frames;
		v.fps = Json.num(m.get("fps"), Protocol.CLIP_FPS_OLD) == Protocol.CLIP_FPS ? Protocol.CLIP_FPS : Protocol.CLIP_FPS_OLD;
		v.size = size;
		return true;
	}

	private void part(Map<String, Object> p) {
		Video v = find(Json.num(p.get("id"), 0));
		if (v == null || v.data != null || v.failed) return;
		// Only the part that was asked for; anything else is ignored and asked for again later.
		if (Json.num(p.get("i"), -1) != v.next) return;
		long n = Json.num(p.get("n"), 0);
		String d = Json.str(p.get("d"), "");
		byte[] bytes = null;
		if (n >= 1 && n <= MAX_PARTS && (v.parts < 0 || v.parts == n) && !d.isEmpty() && d.length() <= Protocol.TOK_PART_BYTES / 3 * 4) {
			try {
				bytes = Base64.getDecoder().decode(d);
			} catch (IllegalArgumentException e) {
				bytes = null;
			}
		}
		if (v.buf == null) v.buf = new ByteArrayOutputStream();
		if (bytes == null || v.buf.size() + bytes.length > v.size) {
			v.failed = true;
			v.buf = null;
			return;
		}
		v.buf.write(bytes, 0, bytes.length);
		v.parts = (int) n;
		v.next++;
		v.tries = 0;
		v.askedAt = Long.MIN_VALUE / 2;
		if (v.next < v.parts) {
			want(v);
			return;
		}
		byte[] data = v.buf.toByteArray();
		v.buf = null;
		// Shown only when it is exactly a video of the phone's camera, with the length it was listed with.
		if (data.length != v.size || ClipBook.frames(data) != v.frames) {
			v.failed = true;
			return;
		}
		v.data = data;
		loaded.remove(v);
		loaded.add(v);
		while (loaded.size() > KEPT_LOADED) drop(loaded.get(0));
	}
}

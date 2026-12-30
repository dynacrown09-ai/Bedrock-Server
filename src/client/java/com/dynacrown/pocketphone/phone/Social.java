package com.dynacrown.pocketphone.phone;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/** Client-side copy of DynaBook: the feed, friendships, and opened posts. */
public final class Social {
	public record Comment(String author, String text, long time) {
	}

	public static final class Post {
		public long id;
		public String author;
		public String text;
		public long time;
		public int likes;
		public boolean liked;
		public int commentCount;
		public boolean hasImage;
		/** Decoded photo, once the post's details have arrived. */
		public int[] image;
		/** Comments, once the post's details have arrived. */
		public List<Comment> comments;
		/** Wrapped text, cached by the screen that draws it. */
		public List<String> lines;
		boolean asked;
	}

	/** What a notification from the server is about. */
	public record Note(String kind, String from, long postId) {
	}

	private final Host host;
	private final List<Post> posts = new ArrayList<>();
	public final Set<String> friends = new LinkedHashSet<>();
	public final Set<String> incoming = new LinkedHashSet<>();
	public final Set<String> outgoing = new LinkedHashSet<>();
	private boolean synced;
	private long lastAsk = -100;

	Social(Host host) {
		this.host = host;
	}

	public boolean synced() {
		return synced;
	}

	public void reset() {
		posts.clear();
		friends.clear();
		incoming.clear();
		outgoing.clear();
		synced = false;
	}

	/** Newest first. */
	public List<Post> posts() {
		return posts;
	}

	public Post find(long id) {
		for (Post p : posts) {
			if (p.id == id) return p;
		}
		return null;
	}

	// ---------------------------------------------------------------- outgoing

	public void sync() {
		host.send(Json.write(Json.map("t", Protocol.DB_SYNC)));
	}

	public void post(String text, int[] pixels) {
		host.send(Json.write(Json.map("t", Protocol.DB_POST, "text", text, "img", pixels == null ? "" : pack(pixels))));
	}

	public void like(long id) {
		host.send(Json.write(Json.map("t", Protocol.DB_LIKE, "id", id)));
	}

	public void comment(long id, String text) {
		host.send(Json.write(Json.map("t", Protocol.DB_COMMENT, "id", id, "text", text)));
	}

	public void delete(long id) {
		host.send(Json.write(Json.map("t", Protocol.DB_DELETE, "id", id)));
	}

	/** {@code op} is "add", "accept" or "remove". */
	public void friend(String player, String op) {
		host.send(Json.write(Json.map("t", Protocol.DB_FRIEND, "to", player, "op", op)));
	}

	/**
	 * Asks the server for a post's photo and comments, once per post and at most a few times a
	 * second overall ({@code tick} is the phone's tick counter).
	 */
	public void want(Post p, long tick) {
		if (p.asked || tick - lastAsk < 6) return;
		lastAsk = tick;
		p.asked = true;
		host.send(Json.write(Json.map("t", Protocol.DB_OPEN, "id", p.id)));
	}

	// ---------------------------------------------------------------- incoming

	/** Applies a server packet. Returns a note when the packet is something to tell the player about. */
	public Note apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.DB_STATE -> {
				posts.clear();
				for (Object o : Json.list(p.get("posts"))) {
					Post post = readMeta(Json.obj(o));
					if (post != null) posts.add(post);
				}
				readRelations(p);
				synced = true;
			}
			case Protocol.DB_RELATIONS -> readRelations(p);
			case Protocol.DB_NEW -> {
				Post post = readMeta(p);
				if (post != null && find(post.id) == null) {
					posts.add(0, post);
					while (posts.size() > Protocol.POSTS_KEPT) posts.remove(posts.size() - 1);
				}
			}
			case Protocol.DB_UPDATE -> {
				Post post = find(Json.num(p.get("id"), 0));
				if (post != null) {
					post.likes = (int) Json.num(p.get("likes"), post.likes);
					post.commentCount = (int) Json.num(p.get("nc"), post.commentCount);
					if (host.playerId().equals(Json.str(p.get("by"), ""))) post.liked = Json.bool(p.get("on"), post.liked);
				}
			}
			case Protocol.DB_COMMENTED -> {
				Post post = find(Json.num(p.get("id"), 0));
				if (post != null) {
					post.commentCount = (int) Json.num(p.get("nc"), post.commentCount + 1);
					if (post.comments != null) {
						post.comments.add(new Comment(Json.str(p.get("a"), ""), Json.str(p.get("x"), ""), Json.num(p.get("ts"), 0)));
					}
				}
			}
			case Protocol.DB_DETAIL -> {
				Post post = find(Json.num(p.get("id"), 0));
				if (post != null) {
					List<Comment> cs = new ArrayList<>();
					for (Object o : Json.list(p.get("comments"))) {
						Map<String, Object> m = Json.obj(o);
						cs.add(new Comment(Json.str(m.get("a"), ""), Json.str(m.get("x"), ""), Json.num(m.get("ts"), 0)));
					}
					post.comments = cs;
					post.commentCount = cs.size();
					post.image = decode(Json.str(p.get("img"), ""));
					if (post.image == null) post.hasImage = false;
				}
			}
			case Protocol.DB_GONE -> {
				long id = Json.num(p.get("id"), 0);
				posts.removeIf(x -> x.id == id);
			}
			case Protocol.DB_NOTE -> {
				return new Note(Json.str(p.get("kind"), ""), Json.str(p.get("from"), ""), Json.num(p.get("id"), 0));
			}
			default -> {
				// newer servers may send types this version does not know
			}
		}
		return null;
	}

	private static Post readMeta(Map<String, Object> m) {
		Post p = new Post();
		p.id = Json.num(m.get("id"), 0);
		p.author = Json.str(m.get("a"), "");
		if (p.id <= 0 || p.author.isEmpty()) return null;
		p.text = Json.str(m.get("x"), "");
		p.time = Json.num(m.get("ts"), 0);
		p.likes = (int) Json.num(m.get("likes"), 0);
		p.liked = Json.bool(m.get("liked"), false);
		p.commentCount = (int) Json.num(m.get("nc"), 0);
		p.hasImage = Json.bool(m.get("img"), false);
		return p;
	}

	private void readRelations(Map<String, Object> p) {
		fill(friends, p.get("friends"));
		fill(incoming, p.get("in"));
		fill(outgoing, p.get("out"));
	}

	private static void fill(Set<String> set, Object list) {
		set.clear();
		for (Object o : Json.list(list)) {
			String s = Json.str(o, "");
			if (!s.isEmpty()) set.add(s);
		}
	}

	// ---------------------------------------------------------------- photos

	/**
	 * Packs {@link Protocol#IMG_W} x {@link Protocol#IMG_H} pixels for sending: 16 levels per colour
	 * channel, compressed, as Base64. Always shorter than {@link Protocol#IMG_MAX_CHARS}.
	 */
	public static String encode(int[] px) {
		int n = Protocol.IMG_W * Protocol.IMG_H;
		byte[] raw = new byte[n * 3];
		for (int i = 0; i < n && i < px.length; i++) {
			raw[i * 3] = (byte) (px[i] >> 16 & 0xF0);
			raw[i * 3 + 1] = (byte) (px[i] >> 8 & 0xF0);
			raw[i * 3 + 2] = (byte) (px[i] & 0xF0);
		}
		Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
		d.setInput(raw);
		d.finish();
		ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length);
		byte[] buf = new byte[4096];
		while (!d.finished()) out.write(buf, 0, d.deflate(buf));
		d.end();
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	/**
	 * A photo for a post, as fine as it can be sent. {@link Protocol#IMG_HD_W} by
	 * {@link Protocol#IMG_HD_H} pixels become a JPEG, squeezed harder until it fits the limit;
	 * {@link Protocol#IMG_W} by {@link Protocol#IMG_H} pixels, or a Java that writes no JPEG, give
	 * the small kind of before.
	 */
	public static String pack(int[] px) {
		int w = Protocol.IMG_HD_W, h = Protocol.IMG_HD_H;
		if (px.length != w * h) return encode(px);
		for (float q = 0.85f; q > 0.04f; q -= q > 0.3f ? 0.15f : 0.1f) {
			byte[] jpg = com.dynacrown.pocketphone.core.Jpg.encode(px, w, h, q);
			if (jpg == null) break;
			// A little under the limit: thirty posts travel in one packet.
			if (jpg.length <= 6600) return Base64.getEncoder().encodeToString(jpg);
		}
		return encode(Clip.shrink(px, w, h, Protocol.IMG_W, Protocol.IMG_H));
	}

	/** How wide a photo from {@link #decode} is; its height follows from its length. */
	public static int width(int[] px) {
		return px != null && px.length == Protocol.IMG_HD_W * Protocol.IMG_HD_H ? Protocol.IMG_HD_W : Protocol.IMG_W;
	}

	/** Reverse of {@link #pack} and {@link #encode}. Returns null for anything that is not exactly one photo of one of the two sizes. */
	public static int[] decode(String b64) {
		if (b64.isEmpty() || b64.length() > Protocol.IMG_MAX_CHARS) return null;
		// A JPEG begins with FF D8 FF, which is "/9j/" in Base64.
		if (b64.startsWith("/9j/")) {
			try {
				com.dynacrown.pocketphone.core.Jpg.Pic pic = com.dynacrown.pocketphone.core.Jpg.decode(Base64.getDecoder().decode(b64), Protocol.IMG_HD_W, Protocol.IMG_HD_H);
				return pic != null && pic.w() == Protocol.IMG_HD_W && pic.h() == Protocol.IMG_HD_H ? pic.px() : null;
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		int n = Protocol.IMG_W * Protocol.IMG_H;
		byte[] raw = new byte[n * 3];
		Inflater inf = new Inflater();
		try {
			inf.setInput(Base64.getDecoder().decode(b64));
			int got = 0;
			while (got < raw.length) {
				int r = inf.inflate(raw, got, raw.length - got);
				if (r == 0) break;
				got += r;
			}
			// Exactly the expected amount: a short or over-long stream is rejected.
			if (got != raw.length || !inf.finished() && inf.inflate(new byte[1]) != 0) return null;
		} catch (IllegalArgumentException | DataFormatException e) {
			return null;
		} finally {
			inf.end();
		}
		int[] px = new int[n];
		for (int i = 0; i < n; i++) {
			int r = raw[i * 3] & 0xF0, g = raw[i * 3 + 1] & 0xF0, b = raw[i * 3 + 2] & 0xF0;
			// Spread 16 levels back over the full range so white stays white.
			px[i] = 0xFF000000 | (r | r >> 4) << 16 | (g | g >> 4) << 8 | (b | b >> 4);
		}
		return px;
	}
}

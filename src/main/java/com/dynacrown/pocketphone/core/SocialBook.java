package com.dynacrown.pocketphone.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Server side of DynaBook: posts with optional photo, likes, comments and friendships.
 *
 * <p>Like {@link MessageBook} it has no Minecraft dependencies and trusts nothing a client sends:
 * the author always comes from the connection, texts are cleaned and cut, photos are size-checked,
 * and every player is rate-limited.
 */
public final class SocialBook {
	private record Comment(String author, String text, long time) {
	}

	private static final class Post {
		long id;
		String author;
		String text;
		long time;
		String img = "";
		final Set<String> likes = new LinkedHashSet<>();
		final List<Comment> comments = new ArrayList<>();
	}

	private static final int RATE_COUNT = 12;
	private static final int OPEN_COUNT = 40;
	private static final long RATE_WINDOW_MS = 4000;

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Map<String, String> names = new LinkedHashMap<>();
	private final Set<String> online = new LinkedHashSet<>();
	private final List<Post> posts = new ArrayList<>();
	private final Map<String, Set<String>> friends = new HashMap<>();
	/** Friend requests waiting for an answer: recipient -> senders. */
	private final Map<String, Set<String>> requests = new HashMap<>();
	private final Map<String, Deque<Long>> recent = new HashMap<>();
	private final Map<String, Deque<Long>> opens = new HashMap<>();
	private final Map<String, Long> lastPost = new HashMap<>();
	private long nextId = 1;
	private boolean dirty;

	public SocialBook(MessageBook.Out out, LongSupplier clock) {
		this.out = out;
		this.clock = clock;
	}

	public void join(String id, String name) {
		if (!name.equals(names.put(id, name))) dirty = true;
		online.add(id);
	}

	public void leave(String id) {
		online.remove(id);
		recent.remove(id);
		opens.remove(id);
	}

	public boolean dirty() {
		return dirty;
	}

	// ---------------------------------------------------------------- packets

	/** Handles one parsed packet. {@code id} must come from the connection, never from the packet. */
	public void handle(String id, Map<String, Object> p) {
		if (!names.containsKey(id)) return;
		String type = Json.str(p.get("t"), "");
		if (type.equals(Protocol.DB_SYNC)) {
			out.send(id, Json.write(state(id)));
			return;
		}
		if (type.equals(Protocol.DB_OPEN)) {
			// Reading is allowed more often than writing; beyond that it is silently dropped.
			if (tooFast(opens, id, OPEN_COUNT)) return;
			Post post = find(Json.num(p.get("id"), 0));
			if (post != null) out.send(id, Json.write(detail(post)));
			else out.send(id, Json.write(Json.map("t", Protocol.DB_GONE, "id", Json.num(p.get("id"), 0))));
			return;
		}
		if (tooFast(recent, id, RATE_COUNT)) {
			error(id, "Slow down a little");
			return;
		}
		switch (type) {
			case Protocol.DB_POST -> post(id, p);
			case Protocol.DB_LIKE -> like(id, Json.num(p.get("id"), 0));
			case Protocol.DB_COMMENT -> comment(id, Json.num(p.get("id"), 0), Json.str(p.get("text"), ""));
			case Protocol.DB_DELETE -> delete(id, Json.num(p.get("id"), 0));
			case Protocol.DB_FRIEND -> friend(id, Json.str(p.get("to"), ""), Json.str(p.get("op"), ""));
			default -> {
				// ignore unknown packets
			}
		}
	}

	private boolean tooFast(Map<String, Deque<Long>> log, String id, int limit) {
		long now = clock.getAsLong();
		Deque<Long> times = log.computeIfAbsent(id, k -> new ArrayDeque<>());
		while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
		if (times.size() >= limit) return true;
		times.addLast(now);
		return false;
	}

	private void error(String id, String text) {
		out.send(id, Json.write(Json.map("t", Protocol.ERROR, "text", text)));
	}

	private Post find(long id) {
		for (Post p : posts) {
			if (p.id == id) return p;
		}
		return null;
	}

	/** True when the string looks like a photo this mod would send: bounded and plain Base64. */
	static boolean validImage(String img) {
		if (img.isEmpty() || img.length() > Protocol.IMG_MAX_CHARS) return false;
		for (int i = 0; i < img.length(); i++) {
			char c = img.charAt(i);
			boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '+' || c == '/' || c == '=';
			if (!ok) return false;
		}
		return true;
	}

	private void post(String author, Map<String, Object> p) {
		String text = MessageBook.clean(Json.str(p.get("text"), ""), Protocol.MAX_POST_TEXT, true);
		String img = Json.str(p.get("img"), "");
		if (!img.isEmpty() && !validImage(img)) {
			error(author, "That photo could not be posted");
			return;
		}
		if (text.isEmpty() && img.isEmpty()) return;
		long now = clock.getAsLong();
		Long last = lastPost.get(author);
		if (last != null && now - last < Protocol.POST_COOLDOWN_MS) {
			error(author, "Wait a moment before posting again");
			return;
		}
		lastPost.put(author, now);
		Post post = new Post();
		post.id = nextId++;
		post.author = author;
		post.text = text;
		post.time = now;
		post.img = img;
		posts.add(post);
		while (posts.size() > Protocol.POSTS_KEPT) posts.remove(0);
		dirty = true;
		for (String to : online) {
			Map<String, Object> m = meta(post, to);
			m.put("t", Protocol.DB_NEW);
			out.send(to, Json.write(m));
		}
	}

	private void like(String id, long postId) {
		Post post = find(postId);
		if (post == null) return;
		boolean on = post.likes.add(id);
		if (!on) post.likes.remove(id);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.DB_UPDATE, "id", post.id, "likes", post.likes.size(), "nc", post.comments.size(), "by", id, "on", on));
		for (String to : online) out.send(to, json);
		if (on && !post.author.equals(id)) note(post.author, "like", id, post.id);
	}

	private void comment(String id, long postId, String raw) {
		Post post = find(postId);
		if (post == null) return;
		String text = MessageBook.clean(raw, Protocol.MAX_COMMENT_TEXT, false);
		if (text.isEmpty()) return;
		if (post.comments.size() >= Protocol.MAX_COMMENTS) {
			error(id, "This post has too many comments");
			return;
		}
		Comment c = new Comment(id, text, clock.getAsLong());
		post.comments.add(c);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.DB_COMMENTED, "id", post.id, "nc", post.comments.size(), "a", id, "x", text, "ts", c.time));
		for (String to : online) out.send(to, json);
		if (!post.author.equals(id)) note(post.author, "comment", id, post.id);
	}

	private void delete(String id, long postId) {
		Post post = find(postId);
		if (post == null) return;
		if (!post.author.equals(id)) {
			error(id, "You can only delete your own posts");
			return;
		}
		posts.remove(post);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.DB_GONE, "id", postId));
		for (String to : online) out.send(to, json);
	}

	private void friend(String me, String other, String op) {
		if (other.equals(me) || !names.containsKey(other)) {
			error(me, "That player is not known on this server");
			return;
		}
		Set<String> mine = friends.computeIfAbsent(me, k -> new LinkedHashSet<>());
		Set<String> theirs = friends.computeIfAbsent(other, k -> new LinkedHashSet<>());
		Set<String> toMe = requests.computeIfAbsent(me, k -> new LinkedHashSet<>());
		Set<String> toThem = requests.computeIfAbsent(other, k -> new LinkedHashSet<>());
		switch (op) {
			case "add", "accept" -> {
				if (mine.contains(other)) return;
				if (toMe.remove(other)) {
					// They had already asked: this answers yes.
					mine.add(other);
					theirs.add(me);
					note(other, "accept", me, 0);
				} else if (op.equals("add") && toThem.add(me)) {
					note(other, "request", me, 0);
				}
			}
			case "remove" -> {
				mine.remove(other);
				theirs.remove(me);
				toMe.remove(other);
				toThem.remove(me);
			}
			default -> {
				return;
			}
		}
		dirty = true;
		relations(me);
		relations(other);
	}

	private void note(String to, String kind, String from, long postId) {
		if (online.contains(to)) out.send(to, Json.write(Json.map("t", Protocol.DB_NOTE, "kind", kind, "from", from, "id", postId)));
	}

	private void relations(String id) {
		if (!online.contains(id)) return;
		Map<String, Object> m = relationMap(id);
		m.put("t", Protocol.DB_RELATIONS);
		out.send(id, Json.write(m));
	}

	private Map<String, Object> relationMap(String id) {
		List<Object> outgoing = new ArrayList<>();
		for (Map.Entry<String, Set<String>> e : requests.entrySet()) {
			if (e.getValue().contains(id)) outgoing.add(e.getKey());
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("friends", new ArrayList<Object>(friends.getOrDefault(id, Set.of())));
		m.put("in", new ArrayList<Object>(requests.getOrDefault(id, Set.of())));
		m.put("out", outgoing);
		return m;
	}

	private Map<String, Object> meta(Post p, String viewer) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", p.id);
		m.put("a", p.author);
		m.put("x", p.text);
		m.put("ts", p.time);
		m.put("likes", p.likes.size());
		m.put("liked", p.likes.contains(viewer));
		m.put("nc", p.comments.size());
		m.put("img", !p.img.isEmpty());
		return m;
	}

	private Map<String, Object> state(String id) {
		List<Object> list = new ArrayList<>();
		for (int i = posts.size() - 1; i >= Math.max(0, posts.size() - Protocol.POSTS_SYNCED); i--) {
			list.add(meta(posts.get(i), id));
		}
		Map<String, Object> m = relationMap(id);
		m.put("t", Protocol.DB_STATE);
		m.put("posts", list);
		return m;
	}

	private Map<String, Object> detail(Post p) {
		List<Object> cs = new ArrayList<>();
		for (Comment c : p.comments) cs.add(Json.map("a", c.author, "x", c.text, "ts", c.time));
		return Json.map("t", Protocol.DB_DETAIL, "id", p.id, "img", p.img, "comments", cs);
	}

	// ---------------------------------------------------------------- persistence

	public String toJson() {
		List<Object> pl = new ArrayList<>();
		for (Post p : posts) {
			List<Object> cs = new ArrayList<>();
			for (Comment c : p.comments) cs.add(List.of(c.author, c.text, c.time));
			pl.add(Json.map("id", p.id, "a", p.author, "x", p.text, "ts", p.time, "img", p.img,
					"likes", new ArrayList<Object>(p.likes), "comments", cs));
		}
		Map<String, Object> fr = new LinkedHashMap<>();
		for (Map.Entry<String, Set<String>> e : friends.entrySet()) {
			if (!e.getValue().isEmpty()) fr.put(e.getKey(), new ArrayList<Object>(e.getValue()));
		}
		Map<String, Object> rq = new LinkedHashMap<>();
		for (Map.Entry<String, Set<String>> e : requests.entrySet()) {
			if (!e.getValue().isEmpty()) rq.put(e.getKey(), new ArrayList<Object>(e.getValue()));
		}
		return Json.write(Json.map("version", 1, "nextId", nextId, "names", names, "posts", pl, "friends", fr, "requests", rq));
	}

	public void fromJson(String json) {
		Map<String, Object> root = Json.obj(Json.read(json));
		names.clear();
		posts.clear();
		friends.clear();
		requests.clear();
		for (Map.Entry<String, Object> e : Json.obj(root.get("names")).entrySet()) {
			names.put(e.getKey(), Json.str(e.getValue(), "?"));
		}
		long maxId = 0;
		for (Object o : Json.list(root.get("posts"))) {
			Map<String, Object> m = Json.obj(o);
			Post p = new Post();
			p.id = Json.num(m.get("id"), 0);
			p.author = Json.str(m.get("a"), "");
			p.text = Json.str(m.get("x"), "");
			p.time = Json.num(m.get("ts"), 0);
			String img = Json.str(m.get("img"), "");
			p.img = validImage(img) ? img : "";
			for (Object l : Json.list(m.get("likes"))) p.likes.add(Json.str(l, ""));
			for (Object c : Json.list(m.get("comments"))) {
				List<Object> t = Json.list(c);
				if (t.size() >= 3) p.comments.add(new Comment(Json.str(t.get(0), ""), Json.str(t.get(1), ""), Json.num(t.get(2), 0)));
			}
			if (p.id <= 0 || p.author.isEmpty()) continue;
			posts.add(p);
			maxId = Math.max(maxId, p.id);
		}
		while (posts.size() > Protocol.POSTS_KEPT) posts.remove(0);
		nextId = Math.max(Json.num(root.get("nextId"), 1), maxId + 1);
		readSets(root.get("friends"), friends);
		readSets(root.get("requests"), requests);
		dirty = false;
	}

	private static void readSets(Object src, Map<String, Set<String>> into) {
		for (Map.Entry<String, Object> e : Json.obj(src).entrySet()) {
			Set<String> set = new LinkedHashSet<>();
			for (Object o : Json.list(e.getValue())) set.add(Json.str(o, ""));
			set.remove("");
			if (!set.isEmpty()) into.put(e.getKey(), set);
		}
	}

	void saved() {
		dirty = false;
	}
}
